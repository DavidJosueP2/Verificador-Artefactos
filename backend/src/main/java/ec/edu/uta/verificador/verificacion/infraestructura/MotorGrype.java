package ec.edu.uta.verificador.verificacion.infraestructura;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import java.io.IOException;
import java.nio.file.*;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;

@Component
class MotorGrype {
    static final String VERSION = "0.124.0";
    static final String CONFIG = "CycloneDX · Grype offline · salida JSON · asociación PURL v1";
    private final ProcesosVerificacion procesos;
    private final ObjectMapper json;
    private final JdbcTemplate jdbc;
    private final String binario;
    private final Map<String,String> entorno = new HashMap<>();
    private final long horas;
    private Instant siguiente = Instant.EPOCH;
    String identidad;
    Instant construida;

    MotorGrype(ProcesosVerificacion procesos, ObjectMapper json, JdbcTemplate jdbc,
               @Value("${verificador.herramientas.grype:grype}") String binario,
               @Value("${verificador.sca.directorio:./data/grype}") String ubicacion,
               @Value("${verificador.sca.intervalo-horas:24}") long horas) {
        this.procesos = procesos;
        this.json = json;
        this.jdbc = jdbc;
        Path piloto = Paths.get("data/herramientas-piloto/grype.exe").toAbsolutePath();
        this.binario = "grype".equals(binario) && Files.isRegularFile(piloto) ? piloto.toString() : binario;
        this.horas = Math.max(1, horas);
        entorno.put("GRYPE_DB_CACHE_DIR", Paths.get(ubicacion).toAbsolutePath().normalize().toString());
        entorno.put("GRYPE_DB_AUTO_UPDATE", "false");
        entorno.put("GRYPE_DB_VALIDATE_AGE", "true");
        entorno.put("GRYPE_DB_MAX_ALLOWED_BUILT_AGE", "120h");
        entorno.put("GRYPE_CHECK_FOR_APP_UPDATE", "false");
        entorno.put("GRYPE_EXTERNAL_SOURCES_ENABLE", "false");
    }

    private byte[] ejecutar(byte[] bom, String... opciones) throws IOException {
        Path tmp = Files.createTempDirectory("consta-grype-");
        Path salida = tmp.resolve("salida"), error = tmp.resolve("error"), fuente = tmp.resolve("sbom.json");
        try {
            if (bom != null) Files.write(fuente, bom);
            List<String> argumentos = new ArrayList<>(Collections.singletonList(binario));
            Collections.addAll(argumentos, opciones);
            if (procesos.ejecutar(argumentos, salida, error, 300, entorno) != 0) throw new IOException();
            return Files.readAllBytes(salida);
        } finally {
            Files.deleteIfExists(fuente);
            Files.deleteIfExists(error);
            Files.deleteIfExists(salida);
            Files.deleteIfExists(tmp);
        }
    }

    byte[] analizar(byte[] bom) throws IOException {
        byte[] salida = ejecutar(bom, "sbom:sbom.json", "-o", "json");
        JsonNode descriptor = json.readTree(salida).path("descriptor");
        JsonNode base = descriptor.path("db").path("status");
        if (!VERSION.equals(descriptor.path("version").asText()) || !base.path("valid").asBoolean()
                || !identidad.equals(identificar(base))) throw new IOException("La base cambió durante el análisis.");
        return salida;
    }

    private static String identificar(JsonNode status) {
        return status.path("schemaVersion").asText() + ":" +
            ComponentesSbom.huella(status.path("built").asText() + status.path("from").asText());
    }

    boolean vigente() {
        return identidad != null && construida != null && construida.isAfter(Instant.now().minus(Duration.ofHours(120)));
    }

    void actualizar() {
        if (Instant.now().isBefore(siguiente)) return;
        boolean exito = false;
        String error = null;
        try {
            if (!VERSION.equals(json.readTree(ejecutar(null,"version","-o","json")).path("version").asText()))
                throw new IOException();
            boolean toca = jdbc.queryForObject("SELECT actualizada IS NULL OR actualizada < now() - ? * interval '1 hour' FROM sca_base",
                Boolean.class, horas);
            if (toca) {
                jdbc.update("UPDATE sca_base SET intento=now()");
                try {
                    ejecutar(null,"db","update");
                    exito = true;
                } catch (IOException fallo) {
                    error = "Falló la actualización. Se conservará la última base válida.";
                }
            }
            JsonNode status = json.readTree(ejecutar(null,"db","status","-o","json"));
            if (!status.path("valid").asBoolean()) throw new IOException();
            construida = Instant.parse(status.path("built").asText());
            identidad = identificar(status);
            if (!vigente() || construida.isAfter(Instant.now().plusSeconds(300))) throw new IOException();
        } catch (IOException | RuntimeException fallo) {
            identidad = null;
            construida = null;
            error = "Grype " + VERSION + " o su base local no están disponibles, son inválidos o superan 120 horas.";
        }
        jdbc.update("UPDATE sca_base SET identidad=?,construida=?,valida=?,error=?," +
            "actualizada=CASE WHEN ? THEN now() ELSE actualizada END", identidad,
            construida == null ? null : Timestamp.from(construida), vigente(), error, exito && vigente());
        siguiente = Instant.now().plusSeconds(error == null ? 3600 : 900);
    }
}
