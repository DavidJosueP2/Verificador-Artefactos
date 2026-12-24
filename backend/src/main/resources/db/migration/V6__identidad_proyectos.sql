ALTER TABLE github_proyecto ADD COLUMN ruta_icono varchar(240);
ALTER TABLE github_ejecucion ADD COLUMN rama_fuente varchar(255), ADD COLUMN revision_fuente varchar(40);
