package ec.edu.uta.verificador.verificacion.aplicacion;

import com.fasterxml.jackson.databind.JsonNode;
import ec.edu.uta.verificador.verificacion.dominio.Estado;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

public final class VistaRevision {
    public static final class Progreso {
        public final String actual;
        public final int evaluados;
        public final int total;

        public Progreso(String actual, int evaluados, int total) {
            this.actual = actual;
            this.evaluados = evaluados;
            this.total = total;
        }
    }

    public final Progreso progreso;
    public final UUID id;
    public final String archivo;
    public final long bytes;
    public final Estado estado;
    public final Instant creadaEn;
    public final Instant actualizadaEn;
    public final Object informe;
    public final String error;
    public final List<String> controlesDetallados;
    private final JsonNode evaluaciones;

    public VistaRevision(UUID id, String archivo, long bytes, Estado estado, Instant creadaEn,
                         Instant actualizadaEn, Object informe, String error) {
        this(id, archivo, bytes, estado, creadaEn, actualizadaEn, informe, error, null);
    }

    public VistaRevision(UUID id, String archivo, long bytes, Estado estado, Instant creadaEn,
                         Instant actualizadaEn, Object informe, String error, JsonNode evaluaciones) {
        this(id, archivo, bytes, estado, creadaEn, actualizadaEn, informe, error, evaluaciones, null);
    }

    public VistaRevision(UUID id, String archivo, long bytes, Estado estado, Instant creadaEn,
                         Instant actualizadaEn, Object informe, String error, JsonNode evaluaciones, Progreso progreso) {
        this.progreso = progreso;
        this.id = id;
        this.archivo = archivo;
        this.bytes = bytes;
        this.estado = estado;
        this.creadaEn = creadaEn;
        this.actualizadaEn = actualizadaEn;
        this.informe = informe;
        this.error = error;
        this.evaluaciones = evaluaciones;
        List<String> ids = new ArrayList<>();
        if (evaluaciones != null) evaluaciones.forEach(evaluacion -> ids.add(evaluacion.path("id").asText()));
        this.controlesDetallados = Collections.unmodifiableList(ids);
    }

    public JsonNode evaluacion(String control) {
        if (evaluaciones != null) {
            for (JsonNode evaluacion : evaluaciones) {
                if (control.equals(evaluacion.path("id").asText())) return evaluacion;
            }
        }
        return null;
    }
}
