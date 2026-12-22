package ec.edu.uta.verificador.verificacion.aplicacion;

import ec.edu.uta.verificador.verificacion.dominio.Estado;
import java.time.Instant;
import java.util.UUID;

public final class VistaRevision {
    public final UUID id;
    public final String archivo;
    public final long bytes;
    public final Estado estado;
    public final Instant creadaEn;
    public final Instant actualizadaEn;
    public final Object informe;
    public final String error;

    public VistaRevision(UUID id, String archivo, long bytes, Estado estado, Instant creadaEn,
                         Instant actualizadaEn, Object informe, String error) {
        this.id = id;
        this.archivo = archivo;
        this.bytes = bytes;
        this.estado = estado;
        this.creadaEn = creadaEn;
        this.actualizadaEn = actualizadaEn;
        this.informe = informe;
        this.error = error;
    }
}
