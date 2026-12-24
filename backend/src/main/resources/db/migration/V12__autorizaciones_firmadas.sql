-- Una configuración retirada nunca recupera su autorización por restaurar los mismos textos.
ALTER TABLE github_proyecto ADD COLUMN configuracion uuid NOT NULL DEFAULT gen_random_uuid();
CREATE FUNCTION cambiar_configuracion_firma() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF (NEW.usuario_github,NEW.instalacion,NEW.repositorio,NEW.nombre_repositorio,NEW.comando,NEW.salidas,NEW.activo)
        IS DISTINCT FROM (OLD.usuario_github,OLD.instalacion,OLD.repositorio,OLD.nombre_repositorio,OLD.comando,OLD.salidas,OLD.activo)
    THEN NEW.configuracion := gen_random_uuid();
    ELSE NEW.configuracion := OLD.configuracion;
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER nueva_configuracion BEFORE UPDATE ON github_proyecto
FOR EACH ROW EXECUTE FUNCTION cambiar_configuracion_firma();

CREATE TABLE autorizacion_firma (
    proyecto uuid NOT NULL REFERENCES github_proyecto(id),
    version bigint NOT NULL CHECK(version > 0),
    huella char(64) NOT NULL UNIQUE,
    documento text NOT NULL,
    firma text NOT NULL,
    publica text NOT NULL,
    registrada timestamptz NOT NULL DEFAULT clock_timestamp(),
    PRIMARY KEY (proyecto,version)
);
CREATE FUNCTION preservar_autorizacion() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'El historial de autorizaciones es de solo inserción';
END $$;
CREATE TRIGGER historial_inmutable BEFORE UPDATE OR DELETE OR TRUNCATE ON autorizacion_firma
FOR EACH STATEMENT EXECUTE FUNCTION preservar_autorizacion();

ALTER TABLE github_construccion ADD COLUMN autorizacion char(64) REFERENCES autorizacion_firma(huella);
ALTER TABLE constructor_contacto ADD COLUMN imagen_npm text, ADD COLUMN imagen_java text;
