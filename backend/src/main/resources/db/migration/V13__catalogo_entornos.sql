CREATE TABLE entorno_compilacion (
    id text PRIMARY KEY,
    nodo text NOT NULL,
    jdk integer NOT NULL,
    gradle text,
    activo boolean NOT NULL DEFAULT false,
    estado text NOT NULL DEFAULT 'PENDIENTE',
    imagen text,
    respaldo boolean NOT NULL DEFAULT false,
    solicitud bigint NOT NULL DEFAULT 1,
    actualizado timestamptz
);

INSERT INTO entorno_compilacion(id,nodo,jdk,gradle,activo)
SELECT (CASE WHEN jdk=0 THEN '' ELSE 'java'||jdk||'-' END)||'node'||split_part(nodo,'.',1),
       nodo,jdk,CASE WHEN jdk=17 THEN '8.3.0' WHEN jdk=21 AND nodo NOT LIKE '22.%' THEN '8.14.3' END,
       (jdk=0 OR jdk=21) AND nodo LIKE '22.%'
FROM unnest(ARRAY['18.20.8','20.19.5','22.22.3','24.11.0']) AS nodo
CROSS JOIN unnest(ARRAY[0,17,21]) AS jdk;
INSERT INTO entorno_compilacion(id,nodo,jdk,gradle) VALUES ('gradle21-node22','22.22.3',21,'8.14.3');

ALTER TABLE github_proyecto ADD COLUMN entorno text REFERENCES entorno_compilacion(id);
ALTER TABLE github_construccion ADD COLUMN entorno text REFERENCES entorno_compilacion(id);

-- Aplicar después del disparador de configuración de V12.
CREATE FUNCTION registrar_entorno() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.entorno IS DISTINCT FROM OLD.entorno THEN
        NEW.configuracion := gen_random_uuid();
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER nueva_configuracion_entorno BEFORE UPDATE ON github_proyecto
FOR EACH ROW EXECUTE FUNCTION registrar_entorno();

CREATE FUNCTION fijar_entorno_construccion() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    SELECT entorno INTO NEW.entorno FROM github_proyecto WHERE id=NEW.proyecto;
    RETURN NEW;
END $$;
CREATE TRIGGER fijar_entorno BEFORE INSERT ON github_construccion
FOR EACH ROW EXECUTE FUNCTION fijar_entorno_construccion();
