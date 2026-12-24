package ec.edu.uta.verificador.cuentas.infraestructura;

import ec.edu.uta.verificador.cuentas.aplicacion.RepositorioCuentas;
import ec.edu.uta.verificador.cuentas.dominio.Cuenta;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
class PostgresCuentas implements RepositorioCuentas {
    private static final String CAMPOS = "id,usuario,github_id";
    private static final RowMapper<Cuenta> MAPA = (r, n) ->
        new Cuenta(r.getLong("id"), r.getString("usuario"), r.getObject("github_id", Long.class));
    private final JdbcTemplate jdbc;

    PostgresCuentas(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Cuenta crear(String nombre, String correo, String hash) {
        return jdbc.queryForObject("INSERT INTO cuenta(id,usuario,nombre,correo,clave_hash) " +
            "VALUES(nextval('cuenta_local_id'),?,?,?,?) RETURNING " + CAMPOS, MAPA, nombre, nombre, correo, hash);
    }

    @Override
    public Optional<Credencial> credencial(String correo) {
        return jdbc.query("SELECT " + CAMPOS + ",clave_hash FROM cuenta WHERE correo=?", (r, n) ->
            new Credencial(MAPA.mapRow(r, n), r.getString("clave_hash")), correo).stream().findFirst();
    }

    @Override
    public Cuenta ingresarGithub(long id, String login, String nombre) {
        return jdbc.queryForObject("INSERT INTO cuenta(id,github_id,usuario,nombre) VALUES(?,?,?,?) " +
            "ON CONFLICT(github_id) DO UPDATE SET usuario=CASE WHEN cuenta.correo IS NULL THEN excluded.usuario ELSE cuenta.usuario END," +
            "ultimo_acceso=now() RETURNING " + CAMPOS, MAPA, id, id, login, nombre);
    }

    @Override
    public Cuenta vincularGithub(long cuenta, long github) {
        return jdbc.query("UPDATE cuenta SET github_id=?,ultimo_acceso=now() WHERE id=? " +
            "AND (github_id IS NULL OR github_id=?) RETURNING " + CAMPOS, MAPA, github, cuenta, github)
            .stream().findFirst().orElseThrow(() -> new IllegalStateException("La cuenta ya tiene otro GitHub vinculado."));
    }
}
