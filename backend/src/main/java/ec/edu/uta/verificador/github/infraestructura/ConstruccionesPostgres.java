package ec.edu.uta.verificador.github.infraestructura;

import ec.edu.uta.verificador.github.aplicacion.RepositorioConstrucciones;
import ec.edu.uta.verificador.github.dominio.Construccion;
import ec.edu.uta.verificador.verificacion.dominio.RegistroConstruccion;
import ec.edu.uta.verificador.github.dominio.ProyectoGithub;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
class ConstruccionesPostgres implements RepositorioConstrucciones {
    private static final RowMapper<Construccion> FILA = (r, i) -> fila(r, null, r.getString("bitacora") != null, null);
    private static final RowMapper<Construccion> ACTIVIDAD = (r, i) ->
        fila(r, r.getString("decision"), r.getBoolean("bitacora_disponible"), null);
    private static final RowMapper<Construccion> DETALLE = (r, i) ->
        fila(r, r.getString("decision"), r.getBoolean("bitacora_disponible"),
            new Construccion.Progreso(r.getString("etapa"), instante(r, "etapa_desde"), instante(r, "iniciada_en"),
                instante(r, "recibida_en"), instante(r, "contacto"), r.getInt("delante")));
    private static final String CAMPOS_ACTIVIDAD = "SELECT c.id,c.proyecto,c.revision,c.referencia,c.pr,c.comando,c.salidas," +
        "c.estado,c.reclamo,c.creada_en,c.entrega,c.mensaje,c.check_id," +
        "coalesce(length(c.bitacora)>0,false) AS bitacora_disponible,v.informe->>'decision' AS decision,";
    private static final String ENTREGA = " FROM github_construccion c LEFT JOIN verificacion_entrega v ON v.id=c.entrega";

    private static Instant instante(ResultSet r, String campo) throws SQLException {
        Timestamp valor = r.getTimestamp(campo);
        return valor == null ? null : valor.toInstant();
    }

    private static Construccion fila(ResultSet r, String decision, boolean bitacoraDisponible,
                                     Construccion.Progreso progreso) throws SQLException {
        return new Construccion(r.getObject("id", UUID.class),
        r.getObject("proyecto", UUID.class), r.getString("revision"), r.getString("referencia"), r.getObject("pr", Integer.class),
        r.getString("comando"), r.getString("salidas"), Construccion.Estado.valueOf(r.getString("estado")),
        r.getObject("reclamo", UUID.class), r.getTimestamp("creada_en").toInstant(), r.getObject("entrega", UUID.class),
            r.getString("bitacora"), r.getString("mensaje"), r.getObject("check_id", Long.class), decision, bitacoraDisponible, progreso);
    }

    private final JdbcTemplate jdbc;

    ConstruccionesPostgres(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override public List<Construccion> listar(UUID proyecto) {
        return jdbc.query(CAMPOS_ACTIVIDAD + "NULL::text AS bitacora" + ENTREGA +
            " WHERE c.proyecto=? ORDER BY c.creada_en DESC LIMIT 20", ACTIVIDAD, proyecto);
    }

    @Override public Optional<Construccion> buscar(UUID proyecto, UUID revision) {
        return jdbc.query(CAMPOS_ACTIVIDAD + "c.bitacora,c.etapa,c.etapa_desde,c.iniciada_en,c.recibida_en," +
            "CASE WHEN c.estado='EN_COLA' THEN (SELECT count(*) FROM github_construccion a JOIN github_proyecto p " +
            "ON p.id=a.proyecto WHERE a.estado='EN_COLA' AND p.activo AND (a.creada_en,a.id)<(c.creada_en,c.id)) " +
            "ELSE 0 END AS delante, CASE WHEN c.estado='EN_COLA' THEN greatest(" +
            "(SELECT consultado_en FROM constructor_contacto), (SELECT max(actividad_en) FROM github_construccion " +
            "WHERE estado='COMPILANDO')) ELSE c.actividad_en END AS contacto" + ENTREGA +
            " WHERE c.proyecto=? AND c.id=?", DETALLE, proyecto, revision)
            .stream().findFirst();
    }

    @Override public Optional<Long> propietario(UUID id) {
        return jdbc.query("SELECT p.usuario_github FROM github_construccion c JOIN github_proyecto p ON p.id=c.proyecto WHERE c.id=?",
            (r, n) -> r.getLong(1), id).stream().findFirst();
    }

    @Override public Optional<ProyectoGithub> proyectoServidor(long instalacion, long repositorio) {
        return jdbc.query("SELECT * FROM github_proyecto WHERE instalacion=? AND repositorio=? AND activo AND comando IS NOT NULL",
            GithubPostgres.PROYECTO, instalacion, repositorio).stream().findFirst();
    }

    @Override public void encolar(ProyectoGithub p, String clave, String revision, String referencia, Integer pull, String ramaDestino) {
        jdbc.update("INSERT INTO github_construccion(id,proyecto,clave,revision,referencia,pr,comando,salidas,rama_destino) " +
            "VALUES(?,?,?,?,?,?,?,?,?) ON CONFLICT(proyecto,clave) DO NOTHING", UUID.randomUUID(), p.id, clave,
            revision, referencia, pull, p.comando, p.salidas, ramaDestino);
    }

    @Override public Optional<Construccion> reclamar() {
        return jdbc.query("WITH contacto AS (UPDATE constructor_contacto SET consultado_en=now() " +
            "WHERE consultado_en IS NULL OR consultado_en < now()-interval '5 seconds') " +
            "UPDATE github_construccion SET estado='COMPILANDO', iniciada_en=now(), etapa='DESCARGA', " +
            "etapa_desde=now(), actividad_en=now(), reclamo=?, vence_en=now()+interval '25 minutes' " +
            "WHERE id=(SELECT c.id FROM github_construccion c JOIN github_proyecto p ON p.id=c.proyecto " +
            "WHERE c.estado='EN_COLA' AND p.activo ORDER BY c.creada_en,c.id LIMIT 1 FOR UPDATE OF c SKIP LOCKED) RETURNING *",
            FILA, UUID.randomUUID()).stream().findFirst();
    }

    @Override public Optional<Construccion> autorizar(UUID id, UUID reclamo) {
        return jdbc.query("SELECT c.* FROM github_construccion c JOIN github_proyecto p ON p.id=c.proyecto " +
            "WHERE c.id=? AND c.reclamo=? AND c.estado='COMPILANDO' AND c.vence_en>now() AND p.activo",
            FILA, id, reclamo).stream().findFirst();
    }

    @Override public boolean avanzar(UUID id, UUID reclamo, Construccion.Etapa etapa, String bitacora) {
        return jdbc.update("UPDATE github_construccion SET etapa_desde=CASE WHEN etapa IS DISTINCT FROM ? " +
            "THEN now() ELSE etapa_desde END, etapa=?, actividad_en=now(), bitacora=coalesce(?,bitacora) " +
            "WHERE id=? AND reclamo=? AND estado='COMPILANDO' AND vence_en>now()",
            etapa.name(), etapa.name(), bitacora, id, reclamo) == 1;
    }

    @Override public boolean guardarFuente(UUID id, UUID reclamo, long repositorio, String nombre, String commit, String sha256) {
        // Una repetición sólo puede servir los mismos bytes de la misma descarga.
        return jdbc.update("UPDATE github_construccion SET fuente_repositorio=?,fuente_nombre=?,fuente_commit=?,fuente_sha256=? " +
            "WHERE id=? AND reclamo=? AND estado='COMPILANDO' AND vence_en>now() AND " +
            "(fuente_sha256 IS NULL OR (fuente_sha256=? AND fuente_repositorio=? AND fuente_nombre=?))",
            repositorio, nombre, commit, sha256, id, reclamo, sha256, repositorio, nombre) == 1;
    }

    @Override public Optional<RegistroConstruccion> registro(UUID id, UUID reclamo) {
        return jdbc.query("SELECT * FROM github_construccion WHERE id=? AND reclamo=? AND estado='RECIBIENDO'",
            (fila, indice) -> {
                RegistroConstruccion registro = new RegistroConstruccion();
                registro.trabajo = fila.getObject("id", UUID.class);
                registro.proyecto = fila.getObject("proyecto", UUID.class);
                registro.revision = fila.getString("revision");
                registro.creadaEn = fila.getTimestamp("creada_en").toInstant().toString();
                if (fila.getTimestamp("iniciada_en") != null)
                    registro.iniciadaEn = fila.getTimestamp("iniciada_en").toInstant().toString();
                registro.recibidaEn = fila.getTimestamp("recibida_en").toInstant().toString();
                registro.idFuente = fila.getObject("fuente_repositorio", Long.class);
                registro.nombreFuente = fila.getString("fuente_nombre");
                registro.commitFuente = fila.getString("fuente_commit");
                registro.sha256Fuente = fila.getString("fuente_sha256");
                return registro;
            }, id, reclamo).stream().findFirst();
    }

    @Override public boolean recibir(UUID id, UUID reclamo) {
        return jdbc.update("UPDATE github_construccion SET estado='RECIBIENDO', recibida_en=clock_timestamp(), vence_en=now()+interval '5 minutes' " +
            "WHERE id=? AND reclamo=? AND vence_en>now() AND estado='COMPILANDO' " +
            "AND EXISTS(SELECT 1 FROM github_proyecto WHERE id=proyecto AND activo)", id, reclamo) == 1;
    }

    @Override public void guardarEntrega(UUID id, UUID entrega, String bitacora) {
        jdbc.update("UPDATE github_construccion SET estado='VERIFICANDO', entrega=?,bitacora=?,reclamo=NULL,vence_en=NULL " +
            "WHERE id=? AND estado='RECIBIENDO'", entrega, bitacora, id);
    }

    @Override public void fallar(UUID id, String mensaje, String bitacora) {
        jdbc.update("UPDATE github_construccion SET estado='FALLIDA',reclamo=NULL,vence_en=NULL,mensaje=?," +
            "bitacora=COALESCE(?,bitacora),avisar_en=now() WHERE id=? AND estado IN ('EN_COLA','COMPILANDO','RECIBIENDO','VERIFICANDO')",
            mensaje, bitacora, id);
    }

    @Override public void completar(UUID id) {
        jdbc.update("UPDATE github_construccion SET estado='COMPLETADA',avisar_en=now() WHERE id=? AND estado='VERIFICANDO'", id);
    }

    @Override public void caducar() {
        jdbc.update("UPDATE github_construccion SET estado='FALLIDA',reclamo=NULL,mensaje='Se interrumpió la compilación o expiró el plazo.'," +
            "avisar_en=now() WHERE estado IN ('COMPILANDO','RECIBIENDO') AND vence_en<=now()");
        jdbc.update("UPDATE github_construccion c SET estado='FALLIDA',mensaje='Proyecto pausado.',avisar_en=now() " +
            "FROM github_proyecto p WHERE c.proyecto=p.id AND NOT p.activo AND c.estado='EN_COLA'");
    }

    @Override public List<Construccion> revisar() {
        return jdbc.query("SELECT * FROM github_construccion WHERE estado='VERIFICANDO' ORDER BY creada_en LIMIT 30", FILA);
    }

    @Override public List<Construccion> notificar() {
        return jdbc.query("SELECT * FROM github_construccion WHERE pr IS NOT NULL AND NOT check_finalizado AND avisar_en<=now() " +
            "AND (check_id IS NULL OR estado IN ('COMPLETADA','FALLIDA')) ORDER BY avisar_en LIMIT 3", FILA);
    }

    @Override public void guardarCheck(UUID id, long check) {
        jdbc.update("UPDATE github_construccion SET check_id=? WHERE id=?", check, id);
    }

    @Override public void confirmarCheck(UUID id) {
        jdbc.update("WITH finalizada AS (UPDATE github_construccion SET check_finalizado=true WHERE id=? AND NOT check_finalizado " +
            "RETURNING proyecto,pr,id,revision AS sha,entrega,creada_en," +
            "CASE WHEN estado='FALLIDA' THEN 'failure' ELSE 'neutral' END AS conclusion)" + ComentariosPrPostgres.ENCOLAR, id);
    }

    @Override public void posponerCheck(UUID id) {
        jdbc.update("UPDATE github_construccion SET avisar_en=now()+interval '2 minutes' WHERE id=?", id);
    }
}
