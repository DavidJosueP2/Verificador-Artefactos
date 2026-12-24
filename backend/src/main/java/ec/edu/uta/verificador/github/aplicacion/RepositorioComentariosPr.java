package ec.edu.uta.verificador.github.aplicacion;

import java.util.Optional;
import java.util.UUID;

public interface RepositorioComentariosPr {
    Optional<Publicacion> reclamar();
    void finalizar(Publicacion publicacion, boolean reintentar);

    final class Publicacion {
        public final UUID proyecto;
        public final int pr;
        public final UUID revision;
        public final String sha;
        public final UUID entrega;
        public final String conclusion;
        public final UUID reclamo;

        public Publicacion(UUID proyecto, int pr, UUID revision, String sha, UUID entrega, String conclusion, UUID reclamo) {
            this.proyecto = proyecto;
            this.pr = pr;
            this.revision = revision;
            this.sha = sha;
            this.entrega = entrega;
            this.conclusion = conclusion;
            this.reclamo = reclamo;
        }
    }
}
