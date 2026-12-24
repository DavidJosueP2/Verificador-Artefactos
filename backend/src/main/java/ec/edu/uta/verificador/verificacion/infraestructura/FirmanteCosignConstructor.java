package ec.edu.uta.verificador.verificacion.infraestructura;

import com.fasterxml.jackson.databind.JsonNode;
import ec.edu.uta.verificador.autorizaciones.PoliticasFirma;
import ec.edu.uta.verificador.verificacion.dominio.RegistroConstruccion;
import org.springframework.transaction.annotation.Transactional;
import ec.edu.uta.verificador.github.aplicacion.ConstruirEnServidor;
import ec.edu.uta.verificador.github.aplicacion.FirmaDeConstruccion;
import ec.edu.uta.verificador.github.dominio.Construccion;
import ec.edu.uta.verificador.github.dominio.ProyectoGithub;
import ec.edu.uta.verificador.verificacion.dominio.ContextoConfianza;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.GeneralSecurityException;
import java.security.PublicKey;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.stream.Stream;

@Component
class FirmanteCosignConstructor implements FirmaDeConstruccion {
    private final ProcesosVerificacion procesos;
    private final String cosign;
    private final Path privada;
    private final Path publica;
    private final String password;
    private final String huella;
    private final PoliticasFirma politicas;

    FirmanteCosignConstructor(ProcesosVerificacion procesos, PoliticasFirma politicas,
                             @Value("${verificador.herramientas.cosign:cosign}") String cosign,
                             @Value("${verificador.constructor.firma.privada:}") String privada,
                             @Value("${verificador.constructor.firma.publica:}") String publica,
                             @Value("${verificador.constructor.firma.password:}") String password,
                             @Value("${verificador.constructor.firma.huella:}") String huella) {
        this.politicas = politicas;
        this.procesos = procesos;
        this.cosign = cosign;
        this.privada = privada.trim().isEmpty() ? null : Paths.get(privada).toAbsolutePath();
        this.publica = publica.trim().isEmpty() ? null : Paths.get(publica).toAbsolutePath();
        this.password = password;
        this.huella = huella;
        if (this.privada != null && (this.publica == null || password.trim().isEmpty() || !huella.matches("[0-9a-f]{64}"))) {
            throw new IllegalArgumentException("El perfil de firma interna del constructor está incompleto.");
        }
    }

    @Override
    public ContextoConfianza confianza(Construccion c, ProyectoGithub p, RegistroConstruccion.Recibo recibo) {
        if (privada == null || recibo == null || !c.id.equals(recibo.trabajo)) return ContextoConfianza.preliminar();
        JsonNode regla;
        try {
            regla = politicas.aplicar(c, false);
        } catch (IOException | RuntimeException error) {
            org.slf4j.LoggerFactory.getLogger(getClass()).warn("No se pudo validar la autorización de {}", c.id, error);
            return ContextoConfianza.preliminar();
        }
        if (regla == null || !regla.get("imagen").asText().equals(recibo.imagen)
                || !regla.get("huella").asText().equals(recibo.autorizacion)
                || !regla.get("nombre").asText().equals(p.nombreRepositorio)) return ContextoConfianza.preliminar();
        Map<String, String> parametros = new LinkedHashMap<>();
        parametros.put("repository", p.nombreRepositorio);
        parametros.put("revision", c.revision);
        parametros.put("ref", c.referencia);
        parametros.put("command", c.comando);
        parametros.put("outputs", c.salidas);
        parametros.put("authorizationSha256", recibo.autorizacion);
        parametros.put("image", recibo.imagen);
        return new ContextoConfianza("", "", ConstruirEnServidor.BUILDER_ID, ConstruirEnServidor.BUILD_TYPE,
            parametros, huella, "spring-angular".equals(regla.get("perfil").asText()));
    }

    @Override
    @Transactional(rollbackFor=Exception.class)
    public Map<String, byte[]> firmar(Construccion c, byte[] procedencia, ContextoConfianza confianza) throws IOException {
        JsonNode actual = politicas.aplicar(c, false);
        String autorizacion = confianza.parametros.get("authorizationSha256");
        if (actual == null || !actual.get("huella").asText().equals(autorizacion))
            throw new IOException("La autorización cambió antes de la firma.");
        Path temporal = Files.createTempDirectory("eeasa-firma-");
        try {
            byte[] pem = ClaveDeConstruccion.leer(publica);
            PublicKey clave = ClaveDeConstruccion.publica(pem);
            if (!huella.equals(ClaveDeConstruccion.huella(clave))) {
                throw new IOException("La clave pública no coincide con la huella autorizada.");
            }
            Path entrada = Files.write(temporal.resolve("procedencia.json"), procedencia);
            Path salida = temporal.resolve(FIRMA_INTERNA);
            int codigo = procesos.ejecutar(Arrays.asList(cosign, "sign-blob", "--yes", "--key", privada.toString(),
                    "--tlog-upload=false", "--output-signature", salida.toString(), entrada.toString()),
                temporal.resolve("cosign.salida"), temporal.resolve("cosign.log"), 45, Collections.singletonMap("COSIGN_PASSWORD", password));
            if (codigo != 0) throw new IOException("Cosign sign-blob terminó con código " + codigo + ".");
            byte[] firma = ClaveDeConstruccion.leer(salida);
            if (!ClaveDeConstruccion.verifica(clave, procedencia, firma)) {
                throw new IOException("La firma emitida no corresponde a la clave y declaración esperadas.");
            }
            Map<String, byte[]> evidencias = new LinkedHashMap<>();
            evidencias.put(FIRMA_INTERNA, firma);
            evidencias.put(CLAVE_PUBLICA, pem);
            evidencias.put(AUTORIZACION, politicas.evidencia(autorizacion));
            return evidencias;
        } catch (GeneralSecurityException error) {
            throw new IOException("No se pudo usar la clave pública del constructor.", error);
        } finally {
            try (Stream<Path> rutas = Files.list(temporal)) {
                Iterator<Path> archivos = rutas.iterator();
                while (archivos.hasNext()) Files.deleteIfExists(archivos.next());
            } finally {
                Files.deleteIfExists(temporal);
            }
        }
    }
}
