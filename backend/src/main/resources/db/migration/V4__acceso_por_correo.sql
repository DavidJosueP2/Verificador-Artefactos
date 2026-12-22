ALTER TABLE cuenta_github RENAME TO cuenta;
ALTER TABLE cuenta RENAME COLUMN github_id TO id;
ALTER TABLE cuenta ADD COLUMN github_id bigint UNIQUE;
ALTER TABLE cuenta ADD COLUMN correo varchar(254) UNIQUE;
ALTER TABLE cuenta ADD COLUMN clave_hash varchar(160);
UPDATE cuenta SET github_id = id;
ALTER TABLE cuenta ADD CONSTRAINT cuenta_credenciales CHECK (
    (correo IS NULL) = (clave_hash IS NULL) AND (github_id IS NOT NULL OR correo IS NOT NULL)
);
CREATE SEQUENCE cuenta_local_id AS bigint INCREMENT BY -1 START WITH -1;
ALTER TABLE verificacion_entrega RENAME COLUMN cuenta_github TO cuenta;
