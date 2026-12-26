package ec.edu.uta.verificador.github.dominio;

import java.time.Instant;
import java.util.UUID;

public final class EjecucionGithub {
    public enum Estado { PENDIENTE, ESPERA_REVISION, PUBLICAR, TERMINADA, FALLIDA }

    public final UUID id;
    public final UUID proyecto;
    public final long run;
    public final int intento;
    public final long workflow;
    public final String artefacto;
    public final Estado estado;
    public final UUID entrega;
    public final String commit;
    public final Long check;
    public final String conclusion;
    public final String resumen;
    public final int errores;
    public final Instant creadaEn;
    public final String ramaFuente;
    public final String revisionFuente;
    public final Integer pr;

    public EjecucionGithub(UUID id, UUID proyecto, long run, int intento, long workflow, String artefacto,
                           Estado estado, UUID entrega, String commit, Long check,
                           String conclusion, String resumen, int errores, Instant creadaEn,
                           String ramaFuente, String revisionFuente, Integer pr) {
        this.id = id;
        this.proyecto = proyecto;
        this.run = run;
        this.intento = intento;
        this.workflow = workflow;
        this.artefacto = artefacto;
        this.estado = estado;
        this.entrega = entrega;
        this.commit = commit;
        this.check = check;
        this.conclusion = conclusion;
        this.resumen = resumen;
        this.errores = errores;
        this.creadaEn = creadaEn;
        this.ramaFuente = ramaFuente;
        this.revisionFuente = revisionFuente;
        this.pr = pr;
    }
}
