CREATE TABLE github_proyecto (
    id uuid PRIMARY KEY,
    usuario_github bigint NOT NULL,
    instalacion bigint NOT NULL,
    repositorio bigint NOT NULL,
    nombre_repositorio varchar(220) NOT NULL,
    nombre_proyecto varchar(100) NOT NULL,
    workflow bigint NOT NULL,
    patron_artefacto varchar(100) NOT NULL,
    activo boolean NOT NULL DEFAULT true,
    UNIQUE (instalacion, repositorio)
);

CREATE TABLE github_ejecucion (
    id uuid PRIMARY KEY,
    proyecto uuid NOT NULL REFERENCES github_proyecto(id),
    run_id bigint NOT NULL,
    intento integer NOT NULL CHECK (intento > 0),
    workflow bigint NOT NULL,
    artefacto varchar(120) NOT NULL,
    estado varchar(20) NOT NULL DEFAULT 'PENDIENTE'
        CHECK (estado IN ('PENDIENTE','ESPERA_REVISION','PUBLICAR','TERMINADA','FALLIDA')),
    entrega uuid REFERENCES verificacion_entrega(id),
    commit_sha varchar(40),
    check_id bigint,
    conclusion varchar(20),
    resumen text,
    disponible_en timestamptz NOT NULL DEFAULT now(),
    reclamada_hasta timestamptz,
    errores integer NOT NULL DEFAULT 0,
    creada_en timestamptz NOT NULL DEFAULT now(),
    UNIQUE (proyecto, run_id, intento)
);

CREATE INDEX github_ejecucion_pendiente
    ON github_ejecucion (disponible_en, creada_en)
    WHERE estado IN ('PENDIENTE','ESPERA_REVISION','PUBLICAR');
