ALTER TABLE github_construccion
    ADD COLUMN etapa varchar(24),
    ADD COLUMN etapa_desde timestamptz,
    ADD COLUMN actividad_en timestamptz;

CREATE TABLE constructor_contacto (
    unico boolean PRIMARY KEY CHECK (unico),
    consultado_en timestamptz
);
INSERT INTO constructor_contacto (unico) VALUES (true);

ALTER TABLE verificacion_entrega
    ADD COLUMN control_actual varchar(24),
    ADD COLUMN controles_evaluados integer,
    ADD COLUMN controles_total integer;
