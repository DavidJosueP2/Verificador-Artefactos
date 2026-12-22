package ec.edu.uta.verificador.github.infraestructura;

import ec.edu.uta.verificador.github.aplicacion.RepositorioGithub;
import ec.edu.uta.verificador.github.dominio.EjecucionGithub;
import ec.edu.uta.verificador.github.dominio.ProyectoGithub;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
class GithubPostgres implements RepositorioGithub {
    static final RowMapper<ProyectoGithub> PROYECTO = (r, n) -> new ProyectoGithub(
        r.getObject("id", UUID.class), r.getLong("usuario_github"), r.getLong("instalacion"),
        r.getLong("repositorio"), r.getString("nombre_repositorio"), r.getString("nombre_proyecto"),
        r.getLong("workflow"), r.getString("patron_artefacto"), r.getBoolean("activo"),
        r.getString("comando"), r.getString("salidas"), r.getString("ruta_icono"));
    private static final RowMapper<EjecucionGithub> EJECUCION = (r, n) -> new EjecucionGithub(
        r.getObject("id", UUID.class), r.getObject("proyecto", UUID.class), r.getLong("run_id"),
        r.getInt("intento"), r.getLong("workflow"), r.getString("artefacto"),
        EjecucionGithub.Estado.valueOf(r.getString("estado")), r.getObject("entrega", UUID.class),
        r.getString("commit_sha"), r.getObject("check_id", Long.class), r.getString("conclusion"),
        r.getString("resumen"), r.getInt("errores"), r.getTimestamp("creada_en").toInstant(),
        r.getString("rama_fuente"), r.getString("revision_fuente"));

    private final JdbcTemplate jdbc;

    GithubPostgres(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<ProyectoGithub> proyecto(UUID id) {
        return jdbc.query("SELECT * FROM github_proyecto WHERE id=?", PROYECTO, id).stream().findFirst();
    }

    @Override
    public List<ProyectoGithub> proyectos(long usuario) {
        return jdbc.query("SELECT * FROM github_proyecto WHERE usuario_github=? ORDER BY nombre_proyecto", PROYECTO, usuario);
    }

    @Override
    public ProyectoGithub guardar(ProyectoGithub p) {
        List<ProyectoGithub> filas = jdbc.query(
            "INSERT INTO github_proyecto(id,usuario_github,instalacion,repositorio,nombre_repositorio,nombre_proyecto," +
            "workflow,patron_artefacto,comando,salidas,ruta_icono) VALUES(?,?,?,?,?,?,?,?,?,?,?) ON CONFLICT(instalacion,repositorio) DO UPDATE " +
            "SET nombre_repositorio=excluded.nombre_repositorio,nombre_proyecto=excluded.nombre_proyecto," +
            "workflow=excluded.workflow,patron_artefacto=excluded.patron_artefacto,comando=excluded.comando," +
            "salidas=excluded.salidas,ruta_icono=excluded.ruta_icono,activo=true " +
            "WHERE github_proyecto.usuario_github=excluded.usuario_github RETURNING *",
            PROYECTO, p.id, p.usuario, p.instalacion, p.repositorio, p.nombreRepositorio, p.nombre, p.workflow, p.patronArtefacto,
            p.comando, p.salidas, p.rutaIcono);
        return filas.stream().findFirst().orElseThrow(() ->
            new IllegalStateException("El repositorio está vinculado por otro usuario."));
    }

    @Override
    public boolean pausar(UUID id, long usuario) {
        return jdbc.update("UPDATE github_proyecto SET activo=false WHERE id=? AND usuario_github=?", id, usuario) == 1;
    }

    @Override
    public void desactivarInstalacion(long instalacion) {
        jdbc.update("UPDATE github_proyecto SET activo=false WHERE instalacion=?", instalacion);
    }

    @Override
    public void desactivarRepositorio(long instalacion, long repositorio) {
        jdbc.update("UPDATE github_proyecto SET activo=false WHERE instalacion=? AND repositorio=?", instalacion, repositorio);
    }

    @Override
    public void encolar(long instalacion, long repositorio, long workflow, long run, int intento) {
        jdbc.update("INSERT INTO github_ejecucion(id,proyecto,run_id,intento,workflow,artefacto) " +
            "SELECT ?,id,?,?,workflow,replace(patron_artefacto,'{intento}',CAST(? AS text)) FROM github_proyecto " +
            "WHERE instalacion=? AND repositorio=? AND workflow=? AND activo ON CONFLICT(proyecto,run_id,intento) DO NOTHING",
            UUID.randomUUID(), run, intento, intento, instalacion, repositorio, workflow);
    }

    @Override
    public List<EjecucionGithub> ejecuciones(UUID proyecto) {
        return jdbc.query("SELECT * FROM github_ejecucion WHERE proyecto=? ORDER BY creada_en DESC LIMIT 25", EJECUCION, proyecto);
    }

    @Override
    public Optional<EjecucionGithub> ejecucion(UUID proyecto, UUID revision) {
        return jdbc.query("SELECT * FROM github_ejecucion WHERE proyecto=? AND id=?", EJECUCION, proyecto, revision)
            .stream().findFirst();
    }

    @Override
    public Optional<Long> usuarioDeEntrega(UUID entrega) {
        return jdbc.query("SELECT p.usuario_github FROM github_proyecto p " +
            "JOIN github_ejecucion e ON e.proyecto=p.id WHERE e.id=?", (r, n) -> r.getLong(1), entrega)
            .stream().findFirst();
    }

    @Override
    public Optional<EjecucionGithub> reclamar() {
        return jdbc.query("UPDATE github_ejecucion SET reclamada_hasta=now()+interval '10 minutes' WHERE id=(" +
            "SELECT id FROM github_ejecucion WHERE estado IN ('PENDIENTE','ESPERA_REVISION','PUBLICAR') " +
            "AND disponible_en<=now() AND (reclamada_hasta IS NULL OR reclamada_hasta<=now()) " +
            "ORDER BY disponible_en,creada_en LIMIT 1 FOR UPDATE SKIP LOCKED) RETURNING *", EJECUCION)
            .stream().findFirst();
    }

    @Override
    public void registrarCheck(UUID id, String commit, long check) {
        jdbc.update("UPDATE github_ejecucion SET commit_sha=?,check_id=? WHERE id=?", commit, check, id);
    }

    @Override
    public void registrarOrigen(UUID id, String rama, String revision) {
        jdbc.update("UPDATE github_ejecucion SET rama_fuente=?,revision_fuente=? WHERE id=?", rama, revision, id);
    }

    @Override
    public void esperarRevision(UUID id, UUID entrega) {
        jdbc.update("UPDATE github_ejecucion SET estado='ESPERA_REVISION',entrega=?,errores=0," +
            "reclamada_hasta=NULL,disponible_en=now() WHERE id=?", entrega, id);
    }

    @Override
    public void esperar(UUID id) {
        jdbc.update("UPDATE github_ejecucion SET reclamada_hasta=NULL,disponible_en=now()+interval '4 seconds' WHERE id=?", id);
    }

    @Override
    public void prepararPublicacion(UUID id, String conclusion, String resumen) {
        jdbc.update("UPDATE github_ejecucion SET estado='PUBLICAR',conclusion=?,resumen=?,errores=0," +
            "reclamada_hasta=NULL,disponible_en=now() WHERE id=?", conclusion, resumen, id);
    }

    @Override
    public void terminar(UUID id) {
        jdbc.update("UPDATE github_ejecucion SET estado='TERMINADA',reclamada_hasta=NULL WHERE id=?", id);
    }

    @Override
    public void reintentar(UUID id, int errores) {
        jdbc.update("UPDATE github_ejecucion SET errores=?,reclamada_hasta=NULL," +
            "disponible_en=now()+(? * interval '1 second') WHERE id=?", errores, Math.min(60, errores * 8), id);
    }

    @Override
    public void fallar(UUID id, String resumen) {
        jdbc.update("UPDATE github_ejecucion SET estado='FALLIDA',resumen=?,reclamada_hasta=NULL WHERE id=?", resumen, id);
    }
}
