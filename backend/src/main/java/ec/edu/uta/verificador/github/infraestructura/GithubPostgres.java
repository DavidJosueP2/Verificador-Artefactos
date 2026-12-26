package ec.edu.uta.verificador.github.infraestructura;

import ec.edu.uta.verificador.github.aplicacion.RepositorioGithub;
import ec.edu.uta.verificador.github.aplicacion.PaginaHistorial;
import ec.edu.uta.verificador.github.aplicacion.ResumenProyecto;
import ec.edu.uta.verificador.github.dominio.EjecucionGithub;
import ec.edu.uta.verificador.github.dominio.ProyectoGithub;
import ec.edu.uta.verificador.verificacion.aplicacion.NombreDescarga;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Repository
class GithubPostgres implements RepositorioGithub {
    private static final com.fasterxml.jackson.databind.ObjectMapper JSON = new com.fasterxml.jackson.databind.ObjectMapper();
    private static ProyectoGithub.Componente[] leerComponentes(String datos) {
        try { return datos==null ? null : JSON.readValue(datos, ProyectoGithub.Componente[].class); }
        catch (java.io.IOException e) { throw new IllegalStateException(e); }
    }
    static final RowMapper<ProyectoGithub> PROYECTO = (r, n) -> new ProyectoGithub(
        r.getObject("id", UUID.class), r.getLong("usuario_github"), r.getLong("instalacion"),
        r.getLong("repositorio"), r.getString("nombre_repositorio"), r.getString("nombre_proyecto"),
        r.getLong("workflow"), r.getString("patron_artefacto"), r.getBoolean("activo"),
        r.getString("comando"), r.getString("salidas"), r.getString("ruta_icono"), r.getString("entorno"),leerComponentes(r.getString("componentes")));
    private static final RowMapper<EjecucionGithub> EJECUCION = (r, n) -> new EjecucionGithub(
        r.getObject("id", UUID.class), r.getObject("proyecto", UUID.class), r.getLong("run_id"),
        r.getInt("intento"), r.getLong("workflow"), r.getString("artefacto"),
        EjecucionGithub.Estado.valueOf(r.getString("estado")), r.getObject("entrega", UUID.class),
        r.getString("commit_sha"), r.getObject("check_id", Long.class), r.getString("conclusion"),
        r.getString("resumen"), r.getInt("errores"), r.getTimestamp("creada_en").toInstant(),
        r.getString("rama_fuente"), r.getString("revision_fuente"), r.getObject("pr", Integer.class));
    private static final String HISTORIAL = "WITH revisiones AS (" +
        "SELECT id,'servidor' AS tipo,pr,NULL::bigint AS run_id,NULL::integer AS intento,revision AS commit," +
        "CASE WHEN referencia LIKE 'refs/heads/%' THEN substr(referencia,12) ELSE referencia END AS rama," +
        "rama_destino,false AS commit_de_check,creada_en,estado,entrega,NULL::text AS conclusion " +
        "FROM github_construccion WHERE proyecto=:proyecto UNION ALL " +
        "SELECT id,'actions',pr,run_id,intento,coalesce(revision_fuente,commit_sha),rama_fuente," +
        "rama_destino,revision_fuente IS NULL AND commit_sha IS NOT NULL,creada_en,estado,entrega,conclusion " +
        "FROM github_ejecucion WHERE proyecto=:proyecto), filtradas AS (SELECT * FROM revisiones WHERE true";
    private static final RowMapper<PaginaHistorial.Revision> REVISION_HISTORICA = (r, n) -> new PaginaHistorial.Revision(
        r.getObject("id", UUID.class), r.getString("tipo"), r.getObject("pr", Integer.class),
        r.getObject("run_id", Long.class), r.getObject("intento", Integer.class), r.getString("commit"),
        r.getString("rama"), r.getString("rama_destino"), r.getBoolean("commit_de_check"),
        r.getTimestamp("creada_en").toInstant(), r.getString("estado"), r.getString("decision"), r.getString("conclusion"));

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate consultas;

    GithubPostgres(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        this.consultas = new NamedParameterJdbcTemplate(jdbc);
    }

    @Override
    public Optional<ProyectoGithub> proyecto(UUID id) {
        return jdbc.query("SELECT * FROM github_proyecto WHERE id=?", PROYECTO, id).stream().findFirst();
    }

    @Override
    public List<ResumenProyecto> proyectos(long usuario) {
        return jdbc.query("SELECT p.*,u.rev_id,u.tipo,u.pr,u.run_id,u.fecha,u.rev_estado,u.conclusion," +
            "v.informe->>'decision' AS decision FROM github_proyecto p LEFT JOIN LATERAL (" +
            "SELECT * FROM ((SELECT c.id AS rev_id,'servidor' AS tipo,c.pr,NULL::bigint AS run_id," +
            "c.creada_en AS fecha,c.estado AS rev_estado,c.entrega,NULL::text AS conclusion " +
            "FROM github_construccion c WHERE c.proyecto=p.id ORDER BY c.creada_en DESC,c.id DESC LIMIT 1) UNION ALL " +
            "(SELECT a.id,'actions',a.pr,a.run_id,a.creada_en,a.estado,a.entrega,a.conclusion " +
            "FROM github_ejecucion a WHERE a.proyecto=p.id ORDER BY a.creada_en DESC,a.id DESC LIMIT 1)) candidatas " +
            "ORDER BY fecha DESC,rev_id DESC LIMIT 1) u ON true " +
            "LEFT JOIN verificacion_entrega v ON v.id=u.entrega WHERE p.usuario_github=? ORDER BY p.nombre_proyecto,p.id",
            (r, n) -> {
                UUID id = r.getObject("rev_id", UUID.class);
                ResumenProyecto.UltimaRevision ultima = id == null ? null : new ResumenProyecto.UltimaRevision(id,
                    r.getString("tipo"), r.getObject("pr", Integer.class), r.getObject("run_id", Long.class),
                    r.getTimestamp("fecha").toInstant(), r.getString("rev_estado"), r.getString("decision"), r.getString("conclusion"));
                return new ResumenProyecto(PROYECTO.mapRow(r, n), ultima);
            }, usuario);
    }

    @Override
    @Transactional
    public ProyectoGithub guardar(ProyectoGithub p) {
        java.util.Set<String> ids = new java.util.TreeSet<>();
        if (p.entorno!=null) ids.add(p.entorno);
        if (p.componentes!=null) for (ProyectoGithub.Componente c:p.componentes) ids.add(c.entorno);
        for (String id:ids) if (jdbc.update("UPDATE entorno_compilacion SET activo=true," +
                "estado=CASE WHEN activo THEN estado ELSE 'PENDIENTE' END WHERE id=?",id)!=1)
            throw new IllegalArgumentException("El entorno no pertenece al catálogo.");
        List<ProyectoGithub> filas = jdbc.query(
            "INSERT INTO github_proyecto(id,usuario_github,instalacion,repositorio,nombre_repositorio,nombre_proyecto," +
            "workflow,patron_artefacto,comando,salidas,ruta_icono,entorno,componentes) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?::jsonb) ON CONFLICT(instalacion,repositorio) DO UPDATE " +
            "SET nombre_repositorio=excluded.nombre_repositorio,nombre_proyecto=excluded.nombre_proyecto," +
            "workflow=excluded.workflow,patron_artefacto=excluded.patron_artefacto,comando=excluded.comando," +
            "salidas=excluded.salidas,ruta_icono=excluded.ruta_icono,entorno=excluded.entorno,componentes=excluded.componentes,activo=true " +
            "WHERE github_proyecto.usuario_github=excluded.usuario_github RETURNING *",
            PROYECTO, p.id, p.usuario, p.instalacion, p.repositorio, p.nombreRepositorio, p.nombre, p.workflow, p.patronArtefacto,
            p.comando, p.salidas, p.rutaIcono, p.entorno, p.componentes==null ? null : JSON.valueToTree(p.componentes).toString());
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
    public List<Integer> pullsRegistrados(UUID proyecto, List<Integer> numeros) {
        if (numeros.isEmpty()) return java.util.Collections.emptyList();
        return consultas.queryForList(
            "SELECT pr FROM github_construccion WHERE proyecto=:proyecto AND pr IN (:numeros) UNION " +
            "SELECT pr FROM github_ejecucion WHERE proyecto=:proyecto AND pr IN (:numeros)",
            new MapSqlParameterSource("proyecto", proyecto).addValue("numeros", numeros), Integer.class);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PaginaHistorial historial(UUID proyecto, int pagina, int tamano, String commit, String rama,
                                     Instant desde, Instant antesDe) {
        MapSqlParameterSource parametros = new MapSqlParameterSource("proyecto", proyecto);
        StringBuilder filtradas = new StringBuilder(HISTORIAL);
        if (!commit.isEmpty()) {
            filtradas.append(" AND lower(commit) LIKE :commit");
            parametros.addValue("commit", commit.toLowerCase(Locale.ROOT) + "%");
        }
        if (!rama.isEmpty()) {
            filtradas.append(" AND (strpos(lower(rama),lower(:rama))>0 OR strpos(lower(rama_destino),lower(:rama))>0)");
            parametros.addValue("rama", rama);
        }
        if (desde != null) {
            filtradas.append(" AND creada_en>=:desde");
            parametros.addValue("desde", Timestamp.from(desde));
        }
        if (antesDe != null) {
            filtradas.append(" AND creada_en<:antesDe");
            parametros.addValue("antesDe", Timestamp.from(antesDe));
        }
        filtradas.append(") ");
        long total = consultas.queryForObject(filtradas + "SELECT count(*) FROM filtradas", parametros, Long.class);
        int actual = (int) Math.min(pagina, Math.max(1, (total + tamano - 1) / tamano));
        parametros.addValue("limite", tamano).addValue("desplazamiento", ((long) actual - 1) * tamano);
        List<PaginaHistorial.Revision> registros = consultas.query(filtradas +
            "SELECT f.*,v.informe->>'decision' AS decision FROM (SELECT * FROM filtradas " +
            "ORDER BY creada_en DESC,id DESC,tipo LIMIT :limite OFFSET :desplazamiento) f " +
            "LEFT JOIN verificacion_entrega v ON v.id=f.entrega ORDER BY f.creada_en DESC,f.id DESC,f.tipo",
            parametros, REVISION_HISTORICA);
        return new PaginaHistorial(actual, tamano, total, registros);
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
    public Optional<NombreDescarga> nombreDeEntrega(UUID entrega) {
        return jdbc.query("SELECT p.nombre_proyecto, r.commit_sha, r.id FROM (" +
            "SELECT proyecto,revision AS commit_sha,id FROM github_construccion WHERE entrega=? OR (entrega IS NULL AND id=?) " +
            "UNION ALL SELECT proyecto,coalesce(revision_fuente,commit_sha),id FROM github_ejecucion WHERE entrega=? OR (entrega IS NULL AND id=?)" +
            ") r JOIN github_proyecto p ON p.id=r.proyecto",
            (r,n) -> new NombreDescarga(r.getString(1), r.getString(2), r.getObject(3, UUID.class)),
            entrega, entrega, entrega, entrega).stream().findFirst();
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
    public void registrarOrigen(UUID id, String rama, String revision, Integer pr, String ramaDestino) {
        jdbc.update("UPDATE github_ejecucion SET rama_fuente=?,revision_fuente=?,pr=coalesce(pr,?)," +
            "rama_destino=coalesce(rama_destino,?) WHERE id=?", rama, revision, pr, ramaDestino, id);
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
        jdbc.update("WITH finalizada AS (UPDATE github_ejecucion SET estado='TERMINADA',reclamada_hasta=NULL WHERE id=? AND estado='PUBLICAR' " +
            "RETURNING proyecto,pr,id,commit_sha AS sha,entrega,creada_en,coalesce(conclusion,'neutral') AS conclusion)" +
            ComentariosPrPostgres.ENCOLAR, id);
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
