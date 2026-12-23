package ec.edu.uta.verificador.verificacion.infraestructura;

import com.fasterxml.jackson.databind.ObjectMapper;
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
final class FirmanteCosignConstructor implements FirmaDeConstruccion {
    private final ProcesosVerificacion procesos;
    private final String cosign;
    private final Path privada;
    private final Path publica;
    private final String password;
    private final String huella;
    private final long repositorio;
    private final String referencia;
    private final String comando;
    private final String salidas;
    private final Map<Long, AutorizacionConstructor> autorizaciones;

    FirmanteCosignConstructor(ProcesosVerificacion procesos, ObjectMapper json,
                             @Value("${verificador.herramientas.cosign:cosign}") String cosign,
                             @Value("${verificador.constructor.firma.privada:}") String privada,
                             @Value("${verificador.constructor.firma.publica:}") String publica,
                             @Value("${verificador.constructor.firma.password:}") String password,
                             @Value("${verificador.constructor.firma.huella:}") String huella,
                             @Value("${verificador.constructor.firma.repositorio:0}") long repositorio,
                             @Value("${verificador.constructor.firma.referencia:}") String referencia,
                             @Value("${verificador.constructor.firma.comando:}") String comando,
                             @Value("${verificador.constructor.firma.salidas:}") String salidas,
                             @Value("${verificador.constructor.firma.autorizaciones:}") String autorizaciones) throws IOException {
        this.procesos = procesos;
        this.cosign = cosign;
        this.privada = privada.trim().isEmpty() ? null : Paths.get(privada).toAbsolutePath();
        this.publica = publica.trim().isEmpty() ? null : Paths.get(publica).toAbsolutePath();
        this.password = password;
        this.huella = huella;
        this.repositorio = repositorio;
        this.referencia = referencia;
        this.comando = comando;
        this.salidas = salidas.replace("\\n", "\n");
        this.autorizaciones = AutorizacionConstructor.cargar(json, autorizaciones);
        boolean legado = repositorio > 0 && referencia.startsWith("refs/heads/")
            && !comando.trim().isEmpty() && !salidas.trim().isEmpty();
        if ((this.privada == null && !this.autorizaciones.isEmpty())
                || (this.privada != null && (this.publica == null || password.trim().isEmpty() || !huella.matches("[0-9a-f]{64}")
                    || (!legado && this.autorizaciones.isEmpty())))) {
            throw new IllegalArgumentException("El perfil de firma interna del constructor está incompleto.");
        }
    }

    @Override
    public ContextoConfianza confianza(Construccion c, ProyectoGithub p) {
        if (privada == null) return ContextoConfianza.preliminar();
        AutorizacionConstructor regla = autorizaciones.get(p.repositorio);
        boolean autorizado = regla != null ? regla.permite(c) : repositorio > 0 && p.repositorio == repositorio
            && referencia.equals(c.referencia) && comando.equals(c.comando) && salidas.equals(c.salidas);
        if (!autorizado) return ContextoConfianza.preliminar();
        Map<String, String> parametros = new LinkedHashMap<>();
        parametros.put("repository", p.nombreRepositorio);
        parametros.put("revision", c.revision);
        parametros.put("ref", c.referencia);
        parametros.put("command", regla == null ? comando : regla.comando);
        parametros.put("outputs", regla == null ? salidas : regla.salidasEsperadas());
        return new ContextoConfianza("", "", ConstruirEnServidor.BUILDER_ID, ConstruirEnServidor.BUILD_TYPE,
            parametros, huella, regla != null && regla.springAngular());
    }

    @Override
    public Map<String, byte[]> firmar(byte[] procedencia) throws IOException {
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
