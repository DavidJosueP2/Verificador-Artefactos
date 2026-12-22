package ec.edu.uta.verificador.verificacion.infraestructura;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import ec.edu.uta.verificador.verificacion.aplicacion.RepositorioRevisiones;
import ec.edu.uta.verificador.verificacion.aplicacion.VistaRevision;
import ec.edu.uta.verificador.verificacion.dominio.Entrega;
import ec.edu.uta.verificador.verificacion.dominio.Estado;
import ec.edu.uta.verificador.verificacion.dominio.Informe;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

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
        jdbc.update("INSERT INTO verificacion_entrega (id, nombre, bytes, estado, cuenta_github) VALUES (?, ?, ?, 'EN_COLA', ?)",
            entrega.id, entrega.nombre, bytes, cuenta);
    }

    @Override
    public Optional<Long> propietario(UUID id) {
        return jdbc.query("SELECT cuenta_github FROM verificacion_entrega WHERE id=? AND cuenta_github IS NOT NULL",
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
    public void completar(UUID id, Informe informe) {
        jdbc.update("UPDATE verificacion_entrega SET informe = CAST(? AS jsonb), estado = 'COMPLETADA', " +
            "actualizada_en = clock_timestamp() WHERE id = ? AND estado = 'EN_EJECUCION'", escribir(informe), id);
    }

    @Override
    public void fallar(UUID id, String mensaje) {
        jdbc.update("UPDATE verificacion_entrega SET error = ?, estado = 'FALLIDA', actualizada_en = clock_timestamp() " +
            "WHERE id = ? AND estado = 'EN_EJECUCION'", mensaje, id);
    }

    @Override
    public Optional<VistaRevision> consultar(UUID id) {
        return jdbc.query("SELECT * FROM verificacion_entrega WHERE id = ?", (fila, n) -> new VistaRevision(
            id, fila.getString("nombre"), fila.getLong("bytes"), Estado.valueOf(fila.getString("estado")),
            fila.getTimestamp("creada_en").toInstant(), fila.getTimestamp("actualizada_en").toInstant(),
            leer(fila.getString("informe")), fila.getString("error")), id).stream().findFirst();
    }

    private String escribir(Informe informe) {
        try {
            return json.writeValueAsString(informe);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("No se pudo representar el informe.", e);
        }
    }

    private Object leer(String valor) {
        if (valor == null) return null;
        try {
            return json.readTree(valor);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("No se pudo leer el informe.", e);
        }
    }
}
