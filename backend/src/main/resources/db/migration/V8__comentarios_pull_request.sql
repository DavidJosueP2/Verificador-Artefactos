CREATE TABLE github_comentario_pr (
    proyecto uuid NOT NULL REFERENCES github_proyecto(id),
    pr integer NOT NULL CHECK (pr > 0),
    revision uuid NOT NULL,
    sha varchar(40) NOT NULL,
    entrega uuid REFERENCES verificacion_entrega(id),
    creada_en timestamptz NOT NULL,
    conclusion varchar(20) NOT NULL,
    disponible_en timestamptz DEFAULT now(),
    reclamo uuid,
    reclamada_hasta timestamptz,
    intentos integer NOT NULL DEFAULT 0,
    PRIMARY KEY (proyecto, pr)
);

CREATE INDEX github_comentario_pr_pendiente ON github_comentario_pr (disponible_en) WHERE disponible_en IS NOT NULL;
