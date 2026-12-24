package ec.edu.uta.verificador.verificacion.dominio;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class EvaluacionControl {
    public final String id;
    public final String version;
    public final Resultado.Estado estado;
    public final String detalle;
    public final Instant fecha;
    public final long duracionMs;
    public final String tipoArtefacto;
    public final String sha256Artefacto;
    public final Integer archivosInventariados;
    public final List<VerificacionControl> verificaciones;

    public EvaluacionControl(String id, String version, Resultado.Estado estado, String detalle, Instant fecha,
                            long duracionMs, String tipoArtefacto, String sha256Artefacto, Integer archivosInventariados,
                            List<VerificacionControl> verificaciones) {
        this.id = id;
        this.version = version;
        this.estado = estado;
        this.detalle = detalle;
        this.fecha = fecha;
        this.duracionMs = duracionMs;
        this.tipoArtefacto = tipoArtefacto;
        this.sha256Artefacto = sha256Artefacto;
        this.archivosInventariados = archivosInventariados;
        this.verificaciones = Collections.unmodifiableList(new ArrayList<>(verificaciones));
    }
}
