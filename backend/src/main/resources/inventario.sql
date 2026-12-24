WITH visibles AS MATERIALIZED (
    SELECT c.*,s.estado,s.resultado FROM inv_contexto c JOIN sca_estado s USING(documento)
    WHERE ((c.cuenta IS NOT NULL AND c.cuenta=:cuenta) OR (c.cuenta IS NULL AND c.usuario_github=:github))
      AND (:ambito='historico' OR (:ambito='actual' AND c.actual) OR (:ambito='pr' AND c.pr IS NOT NULL))
), base AS MATERIALIZED (
    SELECT v.documento,v.proyecto,v.fecha,v.resultado,i.ordinal,i.nombre,i.ecosistema,i.familia,i.variante,
           i.version,i.purl,i.licencias,i.evaluable,
           CASE WHEN NOT i.evaluable THEN 'INSUFICIENTE'
                WHEN v.estado='CON_HALLAZGOS' AND NOT EXISTS (SELECT FROM sca_hallazgo h
                    WHERE h.resultado=v.resultado AND h.ordinal=i.ordinal) THEN 'SIN_HALLAZGOS'
                ELSE v.estado END estado
    FROM visibles v JOIN inv_componente i USING(documento)
    WHERE (:proyecto='' OR v.proyecto::text=:proyecto)
      AND (:familia='' OR i.familia=:familia)
      AND (:q='' OR strpos(lower(i.nombre||' '||i.purl||' '||i.version),lower(:q))>0)
      AND (:version='' OR i.version=:version)
      AND (:ecosistema='' OR i.ecosistema=:ecosistema)
      AND (:licencia='' OR :licencia=ANY(i.licencias))
), usos AS MATERIALIZED (
    SELECT b.* FROM base b
    WHERE (:estado='' OR b.estado=:estado)
    AND (:presencia='' OR (:presencia='sin' AND b.evaluable AND b.resultado IS NOT NULL AND NOT EXISTS
           (SELECT FROM sca_hallazgo h WHERE h.resultado=b.resultado AND h.ordinal=b.ordinal))
         OR (:presencia='con' AND EXISTS (SELECT FROM sca_hallazgo h WHERE h.resultado=b.resultado AND h.ordinal=b.ordinal)))
    AND (:nivel='' OR EXISTS (SELECT FROM sca_hallazgo h WHERE h.resultado=b.resultado AND h.ordinal=b.ordinal AND h.nivel::text=:nivel))
), avisos AS MATERIALIZED (
    SELECT DISTINCT u.variante,h.aviso,h.nivel,h.corregible FROM usos u
    JOIN sca_hallazgo h ON h.resultado=u.resultado AND h.ordinal=u.ordinal
), versiones AS (
    SELECT familia,variante,min(nombre) nombre,min(version) version,min(ecosistema) ecosistema,
           min(purl) purl,string_agg(DISTINCT nullif(array_to_string(licencias,', '),''),' · ') licencias,
           count(DISTINCT proyecto) proyectos,count(*) apariciones,min(fecha) primera,max(fecha) ultima,
           array_agg(DISTINCT estado) estados
    FROM usos GROUP BY familia,variante
), filas AS (
    SELECT v.*,a.cantidad,a.nivel,a.corregible FROM versiones v LEFT JOIN
        (SELECT variante,count(DISTINCT aviso) cantidad,max(nivel) nivel,bool_or(corregible) corregible
         FROM avisos GROUP BY variante) a USING(variante)
    ORDER BY /*orden*/, variante LIMIT 25 OFFSET :desplazamiento
)
SELECT jsonb_build_object(
    'filas',coalesce((SELECT jsonb_agg(f) FROM filas f),'[]'),
    'familias',(SELECT count(DISTINCT familia) FROM versiones),
    'versiones',(SELECT count(*) FROM versiones),
    'apariciones',(SELECT count(*) FROM usos),
    'proyectos',(SELECT count(DISTINCT proyecto) FROM usos),
    'proyectosAfectados',(SELECT count(DISTINCT proyecto) FROM usos u JOIN sca_hallazgo h ON h.resultado=u.resultado AND h.ordinal=u.ordinal),
    'fecha',(SELECT max(ultima) FROM versiones),
    'evaluadas',(SELECT count(DISTINCT variante) FROM usos WHERE evaluable AND resultado IS NOT NULL),
    'afectadas',(SELECT count(DISTINCT variante) FROM avisos),
    'avisos',(SELECT count(DISTINCT aviso) FROM avisos),
    'niveles',(SELECT jsonb_object_agg(nivel,cantidad) FROM
        (SELECT nivel,count(*) cantidad FROM (SELECT aviso,max(nivel) nivel FROM avisos GROUP BY aviso) a GROUP BY nivel) t),
    'opciones',(SELECT jsonb_agg(o) FROM (SELECT DISTINCT proyecto AS value,proyecto_nombre AS label
                FROM visibles WHERE proyecto IS NOT NULL ORDER BY label) o),
    'ecosistemas',(SELECT array_agg(DISTINCT i.ecosistema) FROM visibles v JOIN inv_componente i USING(documento)),
    'licencias',(SELECT array_agg(DISTINCT l) FROM visibles v JOIN inv_componente i USING(documento),unnest(i.licencias) l),
    'errores',(SELECT count(*) FROM visibles WHERE error IS NOT NULL),
    'base',(SELECT to_jsonb(b)-'unica' FROM sca_base b)
)::text
