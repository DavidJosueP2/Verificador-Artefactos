CREATE TABLE verificacion_entrega (
    id uuid PRIMARY KEY,
    nombre varchar(200) NOT NULL,
    bytes bigint NOT NULL CHECK (bytes > 0),
    estado varchar(20) NOT NULL CHECK (estado IN ('EN_COLA','EN_EJECUCION','COMPLETADA','FALLIDA')),
    creada_en timestamptz NOT NULL DEFAULT clock_timestamp(),
    actualizada_en timestamptz NOT NULL DEFAULT clock_timestamp(),
    informe jsonb,
    error text
);

CREATE INDEX verificacion_entrega_pendiente ON verificacion_entrega (creada_en, id)
    WHERE estado = 'EN_COLA';
