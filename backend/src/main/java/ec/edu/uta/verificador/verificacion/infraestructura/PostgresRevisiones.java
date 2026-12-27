package ec.edu.uta.verificador.verificacion.infraestructura;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import ec.edu.uta.verificador.verificacion.aplicacion.RepositorioRevisiones;
import ec.edu.uta.verificador.verificacion.aplicacion.VistaRevision;
import ec.edu.uta.verificador.verificacion.dominio.Entrega;
import ec.edu.uta.verificador.verificacion.dominio.Estado;
import ec.edu.uta.verificador.verificacion.dominio.EvaluacionControl;
import ec.edu.uta.verificador.verificacion.dominio.Informe;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
class PostgresRevisiones implements RepositorioRevisiones {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    PostgresRevisiones(JdbcTemplate jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public void registrar(Entrega entrega, long bytes, Long cuenta) {
        jdbc.update("INSERT INTO verificacion_entrega (id, nombre, bytes, estado, cuenta) VALUES (?, ?, ?, 'EN_COLA', ?)",
            entrega.id, entrega.nombre, bytes, cuenta);
    }

    @Override
    public void registrarPublicacion(Entrega entrega, long bytes, String producto, String mensaje) {
        jdbc.update("INSERT INTO verificacion_entrega (id,nombre,bytes,estado,publicacion) " +
            "VALUES (?,?,?,'EN_COLA',jsonb_build_object('revision',?::uuid,'producto',?::text," +
            "'sha256Producto',?::text,'publicadaEn',clock_timestamp(),'modalidad','individual'," +
            "'archivos',jsonb_build_array(jsonb_build_object('nombre','procedencia.json'," +
            "'ruta',?::text,'sha256',?::text))))",
            entrega.id, entrega.nombre, bytes, entrega.id, entrega.nombre, producto,
            "/verificaciones/" + entrega.id + "/evidencias/procedencia.json", mensaje);
    }

    @Override
    public Optional<JsonNode> publicacion(UUID id) {
        return jdbc.query("SELECT publicacion FROM verificacion_entrega WHERE id=? AND publicacion IS NOT NULL",
            (fila, n) -> leer(fila.getString(1)), id).stream().findFirst();
    }

    @Override
    public Optional<Long> propietario(UUID id) {
        return jdbc.query("SELECT cuenta FROM verificacion_entrega WHERE id=? AND cuenta IS NOT NULL",
            (fila, n) -> fila.getLong(1), id).stream().findFirst();
    }

    @Override
    public Optional<Entrega> tomarPendiente() {
        return jdbc.query("UPDATE verificacion_entrega SET estado = 'EN_EJECUCION', actualizada_en = clock_timestamp() " +
            "WHERE id = (SELECT id FROM verificacion_entrega WHERE estado = 'EN_COLA' " +
            "ORDER BY creada_en, id LIMIT 1 FOR UPDATE SKIP LOCKED) RETURNING id, nombre",
            (fila, n) -> new Entrega(fila.getObject("id", UUID.class), fila.getString("nombre"))).stream().findFirst();
    }

    @Override
    public void recuperarInterrumpidas() {
        jdbc.update("UPDATE verificacion_entrega SET estado = 'FALLIDA', actualizada_en = clock_timestamp(), " +
            "error = 'El procesamiento superó la ventana de ejecución o el servicio se reinició.' " +
            "WHERE estado = 'EN_EJECUCION' AND actualizada_en < clock_timestamp() - interval '20 minutes'");
    }

    @Override
    public void informarProgreso(UUID id, String actual, int evaluados, int total) {
        jdbc.update("UPDATE verificacion_entrega SET control_actual=?, controles_evaluados=?, controles_total=? " +
            "WHERE id=? AND estado='EN_EJECUCION'", actual, evaluados, total, id);
    }

    @Override
    public void completar(UUID id, Informe informe) {
        jdbc.update("UPDATE verificacion_entrega SET informe = CAST(? AS jsonb), evaluaciones_controles = CAST(? AS jsonb), " +
            "estado = 'COMPLETADA', actualizada_en = clock_timestamp() WHERE id = ? AND estado = 'EN_EJECUCION'",
            escribir(informe), escribirEvaluaciones(informe.evaluaciones()), id);
    }

    @Override
    public void fallar(UUID id, String mensaje, List<EvaluacionControl> evaluaciones) {
        jdbc.update("UPDATE verificacion_entrega SET error = ?, evaluaciones_controles = CAST(? AS jsonb), " +
            "estado = 'FALLIDA', actualizada_en = clock_timestamp() WHERE id = ? AND estado = 'EN_EJECUCION'",
            mensaje, escribirEvaluaciones(evaluaciones), id);
    }

    @Override
    public Optional<VistaRevision> consultar(UUID id) {
        return jdbc.query("SELECT * FROM verificacion_entrega WHERE id = ?", (fila, n) -> new VistaRevision(
            id, fila.getString("nombre"), fila.getLong("bytes"), Estado.valueOf(fila.getString("estado")),
            fila.getTimestamp("creada_en").toInstant(), fila.getTimestamp("actualizada_en").toInstant(),
            leer(fila.getString("informe")), fila.getString("error"), leer(fila.getString("evaluaciones_controles")),
            fila.getInt("controles_total") > 0 && "EN_EJECUCION".equals(fila.getString("estado"))
                ? new VistaRevision.Progreso(fila.getString("control_actual"), fila.getInt("controles_evaluados"),
                    fila.getInt("controles_total")) : null),
            id).stream().findFirst();
    }

    private String escribirEvaluaciones(List<EvaluacionControl> evaluaciones) {
        return evaluaciones.isEmpty() ? null : escribir(evaluaciones);
    }

    private String escribir(Object informe) {
        try {
            return json.writeValueAsString(informe);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("No se pudo representar el informe.", e);
        }
    }

    private JsonNode leer(String valor) {
        if (valor == null) return null;
        try {
            return json.readTree(valor);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("No se pudo leer el informe.", e);
        }
    }
}
