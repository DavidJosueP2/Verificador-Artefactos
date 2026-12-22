CREATE TABLE cuenta_github (
    github_id bigint PRIMARY KEY,
    usuario varchar(100) NOT NULL,
    nombre varchar(200),
    creada_en timestamptz NOT NULL DEFAULT now(),
    ultimo_acceso timestamptz NOT NULL DEFAULT now()
);

ALTER TABLE github_proyecto ADD COLUMN comando text;
ALTER TABLE github_proyecto ADD COLUMN salidas text;
ALTER TABLE verificacion_entrega ADD COLUMN cuenta_github bigint REFERENCES cuenta_github(github_id);

CREATE TABLE github_construccion (
    id uuid PRIMARY KEY,
    proyecto uuid NOT NULL REFERENCES github_proyecto(id),
    clave varchar(100) NOT NULL,
    revision varchar(40) NOT NULL,
    referencia varchar(255) NOT NULL,
    pr integer,
    comando text NOT NULL,
    salidas text NOT NULL,
    estado varchar(22) NOT NULL DEFAULT 'EN_COLA'
        CHECK (estado IN ('EN_COLA','COMPILANDO','RECIBIENDO','VERIFICANDO','COMPLETADA','FALLIDA')),
    reclamo uuid,
    vence_en timestamptz,
    creada_en timestamptz NOT NULL DEFAULT clock_timestamp(),
    entrega uuid REFERENCES verificacion_entrega(id),
    bitacora text,
    mensaje text,
    check_id bigint,
    check_finalizado boolean NOT NULL DEFAULT false,
    avisar_en timestamptz NOT NULL DEFAULT now(),
    UNIQUE (proyecto, clave)
);

CREATE INDEX github_construccion_cola ON github_construccion (creada_en) WHERE estado = 'EN_COLA';
