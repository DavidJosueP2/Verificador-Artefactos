-- El informe firmado sigue siendo la única fuente de huellas del SBOM.
CREATE TABLE inv_documento (
    id uuid PRIMARY KEY,
    entrega uuid NOT NULL REFERENCES verificacion_entrega(id) ON DELETE CASCADE,
    archivo text NOT NULL CHECK (archivo IN ('sbom.cdx.json','sbom.workspace.cdx.json')),
    sha text NOT NULL,
    metadata jsonb, grafo jsonb, error text, solicitado boolean NOT NULL DEFAULT false,
    indexado timestamptz NOT NULL DEFAULT now(),
    UNIQUE(entrega,archivo)
);
CREATE TABLE inv_componente (
    documento uuid REFERENCES inv_documento ON DELETE CASCADE,
    ordinal int NOT NULL, familia text NOT NULL, variante text NOT NULL,
    nombre text NOT NULL, version text, ecosistema text NOT NULL, purl text,
    licencias text[] NOT NULL, relacion text NOT NULL, datos jsonb NOT NULL,
    evaluable boolean NOT NULL,
    PRIMARY KEY(documento,ordinal)
);
CREATE INDEX inv_version ON inv_componente(variante);
CREATE INDEX inv_familia ON inv_componente(familia);
CREATE INDEX inv_licencias ON inv_componente USING gin(licencias);

CREATE TABLE sca_base (
    unica boolean PRIMARY KEY DEFAULT true CHECK(unica), identidad text, construida timestamptz,
    intento timestamptz, actualizada timestamptz, error text, valida boolean NOT NULL DEFAULT false
);
INSERT INTO sca_base DEFAULT VALUES;

-- Un informe bruto por combinación única, con historial de uso por evidencia.
CREATE TABLE sca_resultado (
    clave text PRIMARY KEY, informe bytea NOT NULL, sha text NOT NULL,
    fecha timestamptz NOT NULL DEFAULT now(), omitidos int NOT NULL
);
CREATE TABLE sca_analisis (
    id uuid PRIMARY KEY, documento uuid NOT NULL REFERENCES inv_documento ON DELETE CASCADE,
    motor text NOT NULL, base text, construida timestamptz, configuracion text NOT NULL,
    fecha timestamptz NOT NULL DEFAULT clock_timestamp(), duracion bigint,
    estado text NOT NULL, error text, resultado text REFERENCES sca_resultado
);
CREATE INDEX sca_reciente ON sca_analisis(documento,fecha DESC);
CREATE TABLE sca_hallazgo (
    resultado text REFERENCES sca_resultado ON DELETE CASCADE,
    ordinal int NOT NULL, aviso text NOT NULL, nivel smallint NOT NULL,
    corregible boolean NOT NULL, datos jsonb NOT NULL,
    PRIMARY KEY(resultado,ordinal,aviso)
);

-- Se elige la revisión ANTES de unir sus SBOM, para no arrastrar paquetes retirados.
CREATE VIEW inv_contexto AS
WITH revisiones AS (
    SELECT c.proyecto,c.id revision,c.entrega,c.revision AS commit_sha,c.referencia rama,c.pr,
           c.creada_en fecha,'servidor' AS canal,c.estado='COMPLETADA' AS completa
      FROM github_construccion c
    UNION ALL
    SELECT a.proyecto,a.id,a.entrega,coalesce(a.revision_fuente,a.commit_sha),a.rama_fuente,a.pr,
           a.creada_en,'actions:'||a.artefacto,a.estado='TERMINADA' AND a.conclusion='success'
      FROM github_ejecucion a
), referencias AS (
    SELECT DISTINCT ON (proyecto,canal) revision FROM revisiones
    WHERE pr IS NULL AND completa ORDER BY proyecto,canal,fecha DESC,revision DESC
)
SELECT d.id documento,d.entrega,d.archivo,d.sha,d.error,d.solicitado,e.cuenta,p.usuario_github,
       p.id proyecto,p.nombre_proyecto proyecto_nombre,p.nombre_repositorio repositorio,
       r.revision,r.commit_sha,r.pr,r.rama,coalesce(r.fecha,e.creada_en) fecha,
       e.nombre artefacto,e.informe->>'sha256' producto,
       coalesce(p.activo AND f.revision IS NOT NULL,false) actual
FROM inv_documento d JOIN verificacion_entrega e ON e.id=d.entrega
LEFT JOIN revisiones r ON r.entrega=e.id
LEFT JOIN github_proyecto p ON p.id=r.proyecto
LEFT JOIN referencias f ON f.revision=r.revision;

CREATE VIEW sca_estado AS
SELECT d.id documento,a.id analisis,a.fecha,a.base,a.construida,a.resultado,
       coalesce(d.error,a.error) error,
       CASE WHEN d.error IS NOT NULL THEN 'FALLIDO'
            WHEN d.solicitado OR a.id IS NULL THEN 'PENDIENTE'
            WHEN a.resultado IS NOT NULL AND
              (NOT b.valida OR b.identidad IS DISTINCT FROM a.base OR a.construida < now()-interval '120 hours')
            THEN 'DESACTUALIZADO' ELSE a.estado END estado
FROM inv_documento d CROSS JOIN sca_base b
LEFT JOIN LATERAL (SELECT * FROM sca_analisis WHERE documento=d.id ORDER BY fecha DESC LIMIT 1) a ON true;
