CREATE TABLE clave_firma_evento (
    cuenta bigint NOT NULL REFERENCES cuenta(github_id),
    version bigint NOT NULL CHECK (version > 0),
    huella char(64) NOT NULL UNIQUE,
    documento text NOT NULL,
    firma_anterior text NOT NULL,
    firma_nueva text NOT NULL,
    registrada timestamptz NOT NULL DEFAULT clock_timestamp(),
    PRIMARY KEY (cuenta, version)
);

CREATE TRIGGER historial_claves_inmutable BEFORE UPDATE OR DELETE OR TRUNCATE ON clave_firma_evento
FOR EACH STATEMENT EXECUTE FUNCTION preservar_autorizacion();
