ALTER TABLE github_proyecto ADD COLUMN componentes jsonb;
ALTER TABLE github_construccion ADD COLUMN componentes jsonb;
CREATE OR REPLACE FUNCTION registrar_entorno() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.entorno IS DISTINCT FROM OLD.entorno OR NEW.componentes IS DISTINCT FROM OLD.componentes THEN
        NEW.configuracion := gen_random_uuid();
    END IF;
    RETURN NEW;
END $$;
CREATE OR REPLACE FUNCTION fijar_entorno_construccion() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    SELECT entorno,componentes INTO NEW.entorno,NEW.componentes FROM github_proyecto WHERE id=NEW.proyecto;
    RETURN NEW;
END $$;
INSERT INTO entorno_compilacion(id,nodo,jdk,gradle) VALUES
('maven17','',17,null),('maven21','',21,null),('gradle17','',17,'8.3.0'),('gradle21','',21,'8.14.3');
