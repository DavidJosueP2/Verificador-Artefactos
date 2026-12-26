package ec.edu.uta.verificador.github.aplicacion;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import ec.edu.uta.verificador.github.dominio.ProyectoGithub;

import java.time.Instant;
import java.util.UUID;

public final class ResumenProyecto {
    @JsonUnwrapped
    public final ProyectoGithub proyecto;
    public final UltimaRevision ultimaRevision;

    public ResumenProyecto(ProyectoGithub proyecto, UltimaRevision ultimaRevision) {
        this.proyecto = proyecto;
        this.ultimaRevision = ultimaRevision;
    }

    public static final class UltimaRevision {
        public final UUID id;
        public final String tipo;
        public final Integer pr;
        public final Long run;
        public final Instant fecha;
        public final String estado;
        public final String decision;
        public final String conclusion;

        public UltimaRevision(UUID id, String tipo, Integer pr, Long run, Instant fecha, String estado,
                              String decision, String conclusion) {
            this.id = id;
            this.tipo = tipo;
            this.pr = pr;
            this.run = run;
            this.fecha = fecha;
            this.estado = estado;
            this.decision = decision;
            this.conclusion = conclusion;
        }
    }
}
