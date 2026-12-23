package ec.edu.uta.verificador.github.aplicacion;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class PaginaHistorial {
    public final int pagina;
    public final int tamano;
    public final long total;
    public final List<Revision> registros;

    public PaginaHistorial(int pagina, int tamano, long total, List<Revision> registros) {
        this.pagina = pagina;
        this.tamano = tamano;
        this.total = total;
        this.registros = registros;
    }

    public static final class Revision {
        public final UUID id;
        public final String tipo;
        public final Integer pr;
        public final Long run;
        public final Integer intento;
        public final String commit;
        public final String rama;
        public final String ramaDestino;
        public final boolean commitDeCheck;
        public final Instant fecha;
        public final String estado;
        public final String decision;
        public final String conclusion;

        public Revision(UUID id, String tipo, Integer pr, Long run, Integer intento, String commit, String rama,
                        String ramaDestino, boolean commitDeCheck, Instant fecha, String estado, String decision,
                        String conclusion) {
            this.id = id;
            this.tipo = tipo;
            this.pr = pr;
            this.run = run;
            this.intento = intento;
            this.commit = commit;
            this.rama = rama;
            this.ramaDestino = ramaDestino;
            this.commitDeCheck = commitDeCheck;
            this.fecha = fecha;
            this.estado = estado;
            this.decision = decision;
            this.conclusion = conclusion;
        }
    }
}
