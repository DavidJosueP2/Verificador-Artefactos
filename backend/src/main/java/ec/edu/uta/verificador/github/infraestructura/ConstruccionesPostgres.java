package ec.edu.uta.verificador.github.infraestructura;

import ec.edu.uta.verificador.github.aplicacion.RepositorioConstrucciones;
import ec.edu.uta.verificador.github.dominio.Construccion;
import ec.edu.uta.verificador.github.dominio.ProyectoGithub;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
class ConstruccionesPostgres implements RepositorioConstrucciones {
    private static final RowMapper<Construccion> FILA = (r, i) -> fila(r, null, r.getString("bitacora") != null);
    private static final RowMapper<Construccion> ACTIVIDAD = (r, i) ->
        fila(r, r.getString("decision"), r.getBoolean("bitacora_disponible"));
    private static final String CAMPOS_ACTIVIDAD = "SELECT c.id,c.proyecto,c.revision,c.referencia,c.pr,c.comando,c.salidas," +
        "c.estado,c.reclamo,c.creada_en,c.entrega,c.mensaje,c.check_id," +
        "coalesce(length(c.bitacora)>0,false) AS bitacora_disponible,v.informe->>'decision' AS decision,";
    private static final String ENTREGA = " FROM github_construccion c LEFT JOIN verificacion_entrega v ON v.id=c.entrega";

    private static Construccion fila(ResultSet r, String decision, boolean bitacoraDisponible) throws SQLException {
        return new Construccion(r.getObject("id", UUID.class),
        r.getObject("proyecto", UUID.class), r.getString("revision"), r.getString("referencia"), r.getObject("pr", Integer.class),
        r.getString("comando"), r.getString("salidas"), Construccion.Estado.valueOf(r.getString("estado")),
        r.getObject("reclamo", UUID.class), r.getTimestamp("creada_en").toInstant(), r.getObject("entrega", UUID.class),
            r.getString("bitacora"), r.getString("mensaje"), r.getObject("check_id", Long.class), decision, bitacoraDisponible);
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
        return jdbc.query(CAMPOS_ACTIVIDAD + "c.bitacora" + ENTREGA + " WHERE c.proyecto=? AND c.id=?", ACTIVIDAD, proyecto, revision)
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
        return jdbc.query("UPDATE github_construccion SET estado='COMPILANDO', reclamo=?, vence_en=now()+interval '25 minutes' " +
            "WHERE id=(SELECT c.id FROM github_construccion c JOIN github_proyecto p ON p.id=c.proyecto " +
            "WHERE c.estado='EN_COLA' AND p.activo ORDER BY c.creada_en LIMIT 1 FOR UPDATE OF c SKIP LOCKED) RETURNING *",
            FILA, UUID.randomUUID()).stream().findFirst();
    }

    @Override public Optional<Construccion> autorizar(UUID id, UUID reclamo) {
        return jdbc.query("SELECT c.* FROM github_construccion c JOIN github_proyecto p ON p.id=c.proyecto " +
            "WHERE c.id=? AND c.reclamo=? AND c.estado='COMPILANDO' AND c.vence_en>now() AND p.activo",
            FILA, id, reclamo).stream().findFirst();
    }

    @Override public boolean recibir(UUID id, UUID reclamo) {
        return jdbc.update("UPDATE github_construccion SET estado='RECIBIENDO', vence_en=now()+interval '5 minutes' " +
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
