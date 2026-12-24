ALTER TABLE github_construccion
    ADD COLUMN iniciada_en timestamptz,
    ADD COLUMN recibida_en timestamptz,
    ADD COLUMN fuente_repositorio bigint,
    ADD COLUMN fuente_nombre varchar(220),
    ADD COLUMN fuente_commit varchar(40),
    ADD COLUMN fuente_sha256 varchar(64);
