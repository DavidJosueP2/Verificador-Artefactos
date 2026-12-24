package ec.edu.uta.verificador.github.infraestructura;

import ec.edu.uta.verificador.github.aplicacion.RepositorioComentariosPr;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
class ComentariosPrPostgres implements RepositorioComentariosPr {
    static final String ENCOLAR = " INSERT INTO github_comentario_pr(proyecto,pr,revision,sha,entrega,creada_en,conclusion) " +
        "SELECT proyecto,pr,id,sha,entrega,creada_en,conclusion FROM finalizada WHERE pr>0 AND sha IS NOT NULL " +
        "ON CONFLICT(proyecto,pr) DO UPDATE SET revision=excluded.revision,sha=excluded.sha,entrega=excluded.entrega," +
        "creada_en=excluded.creada_en,conclusion=excluded.conclusion,disponible_en=now(),intentos=0 " +
        "WHERE (excluded.creada_en,excluded.revision)>(github_comentario_pr.creada_en,github_comentario_pr.revision)";

    private final JdbcTemplate jdbc;

    ComentariosPrPostgres(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Publicacion> reclamar() {
        return jdbc.query("WITH siguiente AS (SELECT proyecto,pr FROM github_comentario_pr " +
            "WHERE disponible_en<=now() AND intentos<5 AND (reclamada_hasta IS NULL OR reclamada_hasta<=now()) " +
            "ORDER BY disponible_en,proyecto,pr LIMIT 1 FOR UPDATE SKIP LOCKED) " +
            "UPDATE github_comentario_pr c SET reclamo=?,reclamada_hasta=now()+interval '10 minutes',intentos=intentos+1 " +
            "FROM siguiente s WHERE c.proyecto=s.proyecto AND c.pr=s.pr RETURNING c.*",
            (r, n) -> new Publicacion(r.getObject("proyecto", UUID.class), r.getInt("pr"),
                r.getObject("revision", UUID.class), r.getString("sha"), r.getObject("entrega", UUID.class),
                r.getString("conclusion"), r.getObject("reclamo", UUID.class)), UUID.randomUUID()).stream().findFirst();
    }

    @Override
    public void finalizar(Publicacion publicacion, boolean reintentar) {
        jdbc.update("UPDATE github_comentario_pr SET reclamo=NULL,reclamada_hasta=NULL,disponible_en=CASE " +
            "WHEN revision<>? THEN disponible_en WHEN ? AND intentos<5 THEN now()+interval '2 minutes' ELSE NULL END " +
            "WHERE proyecto=? AND pr=? AND reclamo=?",
            publicacion.revision, reintentar, publicacion.proyecto, publicacion.pr, publicacion.reclamo);
    }
}
