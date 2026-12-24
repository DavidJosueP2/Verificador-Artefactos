package ec.edu.uta.verificador.verificacion.infraestructura;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import javax.annotation.PreDestroy;
import java.io.*;
import java.sql.Timestamp;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
class TrabajoInventario {
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final ObjectMapper json;
    private final DiscoEvidencias disco;
    private final MotorGrype motor;
    private final boolean automatico;
    private final AtomicBoolean indexando = new AtomicBoolean(), analizando = new AtomicBoolean();
    private final ExecutorService cola = Executors.newFixedThreadPool(2);
    private static final Logger LOG = LoggerFactory.getLogger(TrabajoInventario.class);

    TrabajoInventario(JdbcTemplate db, TransactionTemplate tx, ObjectMapper json, DiscoEvidencias disco,
                      MotorGrype motor, @Value("${verificador.sca.automatico:true}") boolean automatico) {
        this.db = db;
        this.tx = tx;
        this.json = json;
        this.disco = disco;
        this.motor = motor;
        this.automatico = automatico;
    }

    @Scheduled(fixedDelay = 5000, initialDelay = 3000)
    void turno() {
        if (!automatico) return;
        enviar(indexando, this::indexar);
        enviar(analizando, this::analizar);
    }

    private void enviar(AtomicBoolean bandera, Runnable trabajo) {
        if (bandera.compareAndSet(false, true)) cola.execute(() -> {
            try { trabajo.run(); }
            catch (RuntimeException e) { LOG.warn("Tarea de inventario interrumpida ({})", e.getClass().getSimpleName()); }
            finally { bandera.set(false); }
        });
    }

    @PreDestroy void cerrar() { cola.shutdownNow(); }

    void indexar() {
        List<Map<String,Object>> lote = db.queryForList(
            "SELECT e.id, a.archivo,e.informe->'evidencias'->>a.archivo sha FROM verificacion_entrega e " +
            "CROSS JOIN (VALUES ('sbom.cdx.json'),('sbom.workspace.cdx.json')) a(archivo) " +
            "LEFT JOIN inv_documento d ON d.entrega=e.id AND d.archivo=a.archivo " +
            "WHERE e.estado='COMPLETADA' AND e.informe->'evidencias'->>a.archivo IS NOT NULL " +
            "AND (d.id IS NULL OR (d.error IS NOT NULL AND (d.solicitado OR d.indexado<now()-interval '1 hour'))) " +
            "ORDER BY e.creada_en DESC LIMIT 12");
        for (Map<String,Object> item : lote) {
            UUID id = UUID.randomUUID(), entrega = (UUID)item.get("id");
            String archivo = (String)item.get("archivo"), sha = (String)item.get("sha");
            try {
                JsonNode bom = json.readTree(disco.leerConstancia(entrega, archivo, sha));
                ComponentesSbom componentes = new ComponentesSbom(bom, sha);
                tx.execute(status -> {
                    db.update("DELETE FROM inv_documento WHERE entrega=? AND archivo=? AND error IS NOT NULL", entrega, archivo);
                    if (db.update("INSERT INTO inv_documento(id,entrega,archivo,sha,metadata,grafo) " +
                        "VALUES (?,?,?,?,?::jsonb,?::jsonb) ON CONFLICT DO NOTHING", id,entrega,archivo,sha,
                        String.valueOf(bom.get("metadata")),String.valueOf(bom.get("dependencies"))) == 0) return null;
                    db.batchUpdate("INSERT INTO inv_componente VALUES(?,?,?,?,?,?,?,?,?,?,?::jsonb,?)",
                        componentes.filas, 256, (ps,f) -> {
                            ps.setObject(1,id);
                            ps.setInt(2,f.ordinal);
                            ps.setString(3,f.familia);
                            ps.setString(4,f.variante);
                            ps.setString(5,f.nombre);
                            ps.setString(6,f.version);
                            ps.setString(7,f.ecosistema);
                            ps.setString(8,f.purl);
                            ps.setArray(9,ps.getConnection().createArrayOf("text", f.licencias.toArray()));
                            ps.setString(10,f.relacion);
                            ps.setString(11,f.datos.toString());
                            ps.setBoolean(12,f.evaluable);
                        });
                    return null;
                });
            } catch (IOException | RuntimeException e) {
                LOG.warn("No se pudo indexar {} de {} ({})", archivo, entrega, e.getClass().getSimpleName());
                db.update("INSERT INTO inv_documento(id,entrega,archivo,sha,error) VALUES(?,?,?,?,'SBOM ausente, alterado o ilegible.') " +
                    "ON CONFLICT(entrega,archivo) DO UPDATE SET indexado=now(),solicitado=false WHERE inv_documento.error IS NOT NULL",
                    id,entrega,archivo,sha);
            }
        }
    }

    void analizar() {
        motor.actualizar();
        db.update("UPDATE sca_analisis SET estado='FALLIDO',error='Ejecución interrumpida.' " +
            "WHERE estado='EN_ANALISIS' AND fecha<now()-interval '10 minutes'");
        List<Map<String,Object>> lote = db.queryForList(
            "SELECT c.* FROM inv_contexto c JOIN sca_estado s USING(documento) " +
            "LEFT JOIN sca_analisis ultimo ON ultimo.id=s.analisis WHERE c.error IS NULL AND " +
            "(s.estado='PENDIENTE' OR (? AND ((c.actual AND (s.estado='DESACTUALIZADO' OR " +
            "(s.resultado IS NOT NULL AND (ultimo.motor<>? OR ultimo.configuracion<>?)))) OR " +
            "(s.estado='FALLIDO' AND (s.base IS DISTINCT FROM ? OR s.fecha<now()-interval '6 hours'))))) " +
            "ORDER BY c.solicitado DESC,c.actual DESC,c.fecha DESC LIMIT 3", motor.vigente(),MotorGrype.VERSION,MotorGrype.CONFIG,motor.identidad);
        for (Map<String,Object> item : lote) procesar(item);
    }

    private void procesar(Map<String,Object> item) {
        UUID id = UUID.randomUUID(), documento = (UUID)item.get("documento");
        long inicio = System.nanoTime();
        String sha = (String)item.get("sha");
        String clave = ComponentesSbom.huella(sha + MotorGrype.VERSION + motor.identidad + MotorGrype.CONFIG);
        Boolean tomado = tx.execute(status -> {
            db.queryForObject("SELECT id FROM inv_documento WHERE id=? FOR UPDATE", UUID.class, documento);
            if (db.update("INSERT INTO sca_analisis(id,documento,motor,base,construida,configuracion,estado) " +
                "SELECT ?,?,?,?,?,?,'EN_ANALISIS' WHERE NOT EXISTS " +
                "(SELECT 1 FROM sca_analisis WHERE documento=? AND estado='EN_ANALISIS')",
                id, documento, MotorGrype.VERSION, motor.identidad,
                motor.construida == null ? null : Timestamp.from(motor.construida), MotorGrype.CONFIG, documento) == 0) return false;
            db.update("UPDATE inv_documento SET solicitado=false WHERE id=?",documento);
            return true;
        });
        if (!Boolean.TRUE.equals(tomado)) return;
        try {
            if (!motor.vigente()) throw new IOException();
            byte[] bom = disco.leerConstancia((UUID)item.get("entrega"),(String)item.get("archivo"),sha);
            if (!db.queryForObject("SELECT EXISTS(SELECT FROM sca_resultado WHERE clave=?)",Boolean.class,clave)) {
                byte[] bruto = motor.analizar(bom);
                ComponentesSbom componentes = new ComponentesSbom(json.readTree(bom), sha);
                AvisosGrype resultado = new AvisosGrype(json.readTree(bruto),componentes.filas);
                String hash = DiscoEvidencias.hex(DiscoEvidencias.digerir(new ByteArrayInputStream(bruto)));
                tx.execute(status -> {
                    if (db.update("INSERT INTO sca_resultado(clave,informe,sha,omitidos) VALUES(?,?,?,?) ON CONFLICT DO NOTHING",
                            clave,bruto,hash,resultado.omitidos) > 0)
                        db.batchUpdate("INSERT INTO sca_hallazgo VALUES(?,?,?,?,?,?::jsonb)",
                            resultado.hallazgos.values(),128,(ps,h) -> {
                                ps.setString(1,clave);
                                ps.setInt(2,h.ordinal);
                                ps.setString(3,h.aviso);
                                ps.setInt(4,h.nivel);
                                ps.setBoolean(5,h.corregible);
                                ps.setString(6,h.datos.toString());
                            });
                    return null;
                });
            }
            db.update("UPDATE sca_analisis SET duracion=?,resultado=?,estado=CASE " +
                "WHEN EXISTS(SELECT FROM sca_hallazgo WHERE resultado=?) THEN 'CON_HALLAZGOS' " +
                "WHEN (SELECT omitidos FROM sca_resultado WHERE clave=?)>0 OR " +
                "NOT EXISTS(SELECT FROM inv_componente WHERE documento=? AND evaluable) THEN 'INSUFICIENTE' " +
                "ELSE 'SIN_HALLAZGOS' END WHERE id=?", ms(inicio),clave,clave,clave,documento,id);
        } catch (IOException | RuntimeException e) {
            LOG.warn("Análisis informativo {} fallido ({})",id,e.getClass().getSimpleName());
            db.update("UPDATE sca_analisis SET duracion=?,estado='FALLIDO',error=? WHERE id=?",ms(inicio),
                motor.vigente() ? "No se pudo validar el SBOM o procesar el informe de Grype." : "Base de Grype no disponible o vencida.",id);
        }
    }

    private static long ms(long inicio) { return TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-inicio); }
}
