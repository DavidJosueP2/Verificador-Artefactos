-- El índice se fija en el mismo INSERT que habilita el canal privado de la revisión.
ALTER TABLE verificacion_entrega ADD COLUMN publicacion jsonb;

CREATE FUNCTION preservar_publicacion() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.publicacion IS DISTINCT FROM OLD.publicacion THEN
        RAISE EXCEPTION 'La publicación original requiere una revisión nueva';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER verificacion_publicacion_fija BEFORE UPDATE OF publicacion ON verificacion_entrega
    FOR EACH ROW EXECUTE FUNCTION preservar_publicacion();
