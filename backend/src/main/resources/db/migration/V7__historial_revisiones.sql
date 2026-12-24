ALTER TABLE github_construccion ADD COLUMN rama_destino varchar(255);
ALTER TABLE github_ejecucion ADD COLUMN pr integer, ADD COLUMN rama_destino varchar(255);

CREATE INDEX github_construccion_historial ON github_construccion (proyecto, creada_en DESC, id DESC);
CREATE INDEX github_ejecucion_historial ON github_ejecucion (proyecto, creada_en DESC, id DESC);
