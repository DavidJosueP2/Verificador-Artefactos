package ec.edu.uta.verificador.verificacion.infraestructura;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import ec.edu.uta.verificador.verificacion.dominio.Entrega;
import ec.edu.uta.verificador.verificacion.dominio.ContextoConfianza;
import ec.edu.uta.verificador.verificacion.dominio.EvaluacionControl;
import ec.edu.uta.verificador.verificacion.dominio.Informe;
import ec.edu.uta.verificador.verificacion.dominio.Resultado;
import ec.edu.uta.verificador.verificacion.dominio.VerificacionControl.Estado;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;
import java.util.Collections;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class EvaluadorSlsaDetalleTest {
    @TempDir Path temporal;
    private final ObjectMapper json = new ObjectMapper();
    private final ProcesosVerificacion procesos = mock(ProcesosVerificacion.class);

    @Test
    void cadaControlConservaSusPasosYElVeredictoDelInforme() throws Exception {
        PerfilVerificacion perfil = new PerfilVerificacion(json, "https://example.test/firmante", "https://example.test/oidc",
            "https://example.test/constructor", "https://example.test/tipo", "{\"canal\":\"principal\"}");
        Ejecucion ejecucion = nueva(perfil);
        generarDeclaracion(ejecucion, "https://slsa.dev/provenance/v1", "principal");
        Files.write(ejecucion.carpeta.resolve("firma.sigstore.json"), "{}".getBytes(StandardCharsets.UTF_8));
        when(procesos.ejecutar(anyList(), any(), any(), anyInt())).thenAnswer(inv -> {
            Path salida = inv.getArgument(1);
            if (salida.getFileName().toString().equals("sbom.cdx.json")) {
                json.writeValue(salida.toFile(), json.createObjectNode().put("bomFormat", "CycloneDX"));
            } else if (salida.getFileName().toString().equals("salida-opa.json")) {
                ObjectNode respuesta = json.createObjectNode();
                ObjectNode decision = respuesta.putArray("result").addObject().putArray("expressions")
                    .addObject().putObject("value");
                decision.put("pareja", "ACREDITADO").put("invocacion", "ACREDITADO").put("imprevistos", "ACREDITADO");
                decision.putObject("observaciones").put("tipo_coincide", true).put("parametros_coinciden", true)
                    .put("claves_imprevistas", 0);
                json.writeValue(salida.toFile(), respuesta);
            }
            return 0;
        });

        Informe informe = ejecucion.evaluar();
        assertEquals(Informe.Decision.SATISFACE_PERFIL, informe.decision);
        assertEquals(10, informe.evaluaciones().size());
        for (Resultado control : informe.controles) {
            EvaluacionControl auditoria = detalle(informe, control.id);
            assertEquals(control.estado, auditoria.estado, control.id);
            assertEquals(control.detalle, auditoria.detalle, control.id);
            try (InputStream entrada = new ClassPathResource("controles/" + control.id + "-" + auditoria.version + ".json").getInputStream()) {
                JsonNode ficha = json.readTree(entrada);
                assertEquals(auditoria.verificaciones.size(), ficha.path("verificaciones").size(), control.id);
                for (int i = 0; i < auditoria.verificaciones.size(); i++) {
                    assertEquals(auditoria.verificaciones.get(i).id, ficha.path("verificaciones").get(i).path("id").asText());
                }
            }
        }
        assertTrue(informe.evidencias.containsKey("evaluacion-opa.json"));
        assertTrue(informe.evidencias.containsKey("sbom.cdx.json"));
    }

    @Test
    void faltantesYRechazoDeFormatoBloqueanPasosDependientes() throws Exception {
        Ejecucion ejecucion = nueva(new PerfilVerificacion(json, "", "", "", "", ""));
        generarDeclaracion(ejecucion, "https://example.test/otro-predicado", "principal");
        when(procesos.ejecutar(anyList(), any(), any(), anyInt())).thenReturn(2);

        Informe informe = ejecucion.evaluar();
        assertEquals(Informe.Decision.NO_SATISFACE_PERFIL, informe.decision);
        assertEquals(Estado.ERROR, detalle(informe, "LOCAL-02").verificaciones.get(1).estado);
        assertEquals(Estado.NO_EJECUTADA, detalle(informe, "LOCAL-02").verificaciones.get(2).estado);
        assertEquals(Estado.REFUTADA, detalle(informe, "CV-B08.1").verificaciones.get(2).estado);
        assertEquals(Estado.NO_EJECUTADA, detalle(informe, "CV-B07.1").verificaciones.get(1).estado);
        assertEquals(Resultado.Estado.INDETERMINADO, detalle(informe, "CV-B14.2").estado);
        assertEquals(Estado.NO_EJECUTADA, detalle(informe, "CV-B17.1").verificaciones.get(4).estado);
        verify(procesos, times(1)).ejecutar(anyList(), any(), any(), anyInt());
    }

    @Test
    void unSbomAlteradoSeRefutaYUnaClaveSinAutorizarBloqueaOpa() throws Exception {
        Ejecucion ejecucion = nueva(new PerfilVerificacion(json, "", "", "", "", ""));
        generarDeclaracion(ejecucion, "https://slsa.dev/provenance/v1", "principal");
        Path rutaSbom = ejecucion.carpeta.resolve("sbom.workspace.cdx.json");
        ObjectNode bom = json.createObjectNode().put("bomFormat", "CycloneDX");
        bom.putArray("components").addObject().put("name", "dependencia-original");
        json.writeValue(rutaSbom.toFile(), bom);
        Path rutaDeclaracion = ejecucion.carpeta.resolve("procedencia.json");
        ObjectNode declaracion = (ObjectNode) json.readTree(rutaDeclaracion.toFile());
        ((ObjectNode) declaracion.path("predicate").path("runDetails")).putArray("byproducts").addObject()
            .put("name", "sbom.workspace.cdx.json").putObject("digest").put("sha256", DiscoEvidencias.sha256(rutaSbom));
        byte[] bytes = json.writeValueAsBytes(declaracion);
        Files.write(rutaDeclaracion, bytes);
        ((ObjectNode) bom.path("components").get(0)).put("name", "dependencia-modificada");
        json.writeValue(rutaSbom.toFile(), bom);

        KeyPairGenerator generador = KeyPairGenerator.getInstance("EC");
        generador.initialize(new ECGenParameterSpec("secp256r1"));
        KeyPair clave = generador.generateKeyPair();
        Signature firmante = Signature.getInstance("SHA256withECDSA");
        firmante.initSign(clave.getPrivate());
        firmante.update(bytes);
        Files.write(ejecucion.carpeta.resolve("firma.constructor.sig"), Base64.getEncoder().encode(firmante.sign()));
        String pem = "-----BEGIN PUBLIC KEY-----\n" + Base64.getEncoder().encodeToString(clave.getPublic().getEncoded())
            + "\n-----END PUBLIC KEY-----\n";
        Files.write(ejecucion.carpeta.resolve("clave-constructor.pem"), pem.getBytes(StandardCharsets.US_ASCII));
        String huellaDeOtraClave = ClaveDeConstruccion.huella(generador.generateKeyPair().getPublic());
        json.writeValue(ejecucion.carpeta.resolve("configuracion-ci.json").toFile(),
            new ContextoConfianza("", "", "https://example.test/constructor", "https://example.test/tipo",
                Collections.singletonMap("canal", "principal"), huellaDeOtraClave));
        when(procesos.ejecutar(anyList(), any(), any(), anyInt())).thenAnswer(inv -> {
            Path salida = inv.getArgument(1);
            json.writeValue(salida.toFile(), json.createObjectNode().put("bomFormat", "CycloneDX"));
            return 0;
        });

        Informe informe = ejecucion.evaluar();
        assertEquals(Informe.Decision.NO_SATISFACE_PERFIL, informe.decision);
        assertEquals(Estado.REFUTADA, detalle(informe, "LOCAL-02").verificaciones.get(5).estado);
        assertEquals(Estado.REFUTADA, detalle(informe, "CV-B14.2").verificaciones.get(1).estado);
        assertEquals(Resultado.Estado.INDETERMINADO, detalle(informe, "CV-B15.3").estado);
        assertFalse(informe.evidencias.containsKey("evaluacion-opa.json"));
        verify(procesos, times(1)).ejecutar(anyList(), any(), any(), anyInt());
    }

    private Ejecucion nueva(PerfilVerificacion perfil) throws Exception {
        DiscoEvidencias disco = new DiscoEvidencias(temporal.toString(), json);
        Entrega entrega = new Entrega(UUID.randomUUID(), "entrega.jar");
        Files.createDirectory(disco.carpeta(entrega.id));
        Path producto = disco.producto(entrega);
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(producto))) {
            zip.putNextEntry(new ZipEntry("archivo.txt"));
            zip.write(1);
            zip.closeEntry();
        }
        return new Ejecucion(new EvaluadorSlsa(disco, procesos, perfil, json, "syft", "cosign", "opa", null, null, null),
            entrega, disco.carpeta(entrega.id), DiscoEvidencias.sha256(producto));
    }

    private void generarDeclaracion(Ejecucion ejecucion, String predicado, String canal) throws Exception {
        ObjectNode declaracion = json.createObjectNode().put("_type", "https://in-toto.io/Statement/v1")
            .put("predicateType", predicado);
        declaracion.putArray("subject").addObject().put("name", ejecucion.entrega.nombre).putObject("digest")
            .put("sha256", ejecucion.digest);
        ObjectNode predicate = declaracion.putObject("predicate");
        predicate.putObject("buildDefinition").put("buildType", "https://example.test/tipo")
            .putObject("externalParameters").put("canal", canal);
        predicate.putObject("runDetails").putObject("builder").put("id", "https://example.test/constructor");
        json.writeValue(ejecucion.carpeta.resolve("procedencia.json").toFile(), declaracion);
    }

    private static EvaluacionControl detalle(Informe informe, String id) {
        return informe.evaluaciones().stream().filter(e -> id.equals(e.id)).findFirst().orElseThrow(AssertionError::new);
    }

    private static final class Ejecucion {
        final EvaluadorSlsa evaluador;
        final Entrega entrega;
        final Path carpeta;
        final String digest;

        Ejecucion(EvaluadorSlsa evaluador, Entrega entrega, Path carpeta, String digest) {
            this.evaluador = evaluador;
            this.entrega = entrega;
            this.carpeta = carpeta;
            this.digest = digest;
        }

        Informe evaluar() throws Exception { return evaluador.evaluar(entrega); }
    }
}
