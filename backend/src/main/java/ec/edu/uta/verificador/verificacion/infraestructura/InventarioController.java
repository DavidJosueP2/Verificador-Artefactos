package ec.edu.uta.verificador.verificacion.infraestructura;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import ec.edu.uta.verificador.cuentas.dominio.Cuenta;
import ec.edu.uta.verificador.cuentas.interfaces.SesionCuenta;
import ec.edu.uta.verificador.verificacion.aplicacion.NombreDescarga;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.*;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.util.StreamUtils;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import javax.servlet.http.HttpServletRequest;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

@RestController
@RequestMapping("/api/inventario")
class InventarioController {
    private static final String PERMISO = " ((c.cuenta IS NOT NULL AND c.cuenta=:cuenta) OR " +
        "(c.cuenta IS NULL AND c.usuario_github=:github)) ";
    private static final String HALLAZGOS = "(SELECT coalesce(jsonb_agg(jsonb_build_object('aviso',h.aviso," +
        "'nivel',h.nivel,'corregible',h.corregible,'datos',h.datos) ORDER BY h.nivel DESC,h.aviso),'[]') " +
        "FROM sca_hallazgo h WHERE h.resultado=a.resultado AND h.ordinal=i.ordinal)";
    private final NamedParameterJdbcTemplate db;
    private final ObjectMapper json;
    private final String consulta;

    InventarioController(NamedParameterJdbcTemplate db, ObjectMapper json) throws IOException {
        this.db = db;
        this.json = json;
        try (InputStream in = new ClassPathResource("inventario.sql").getInputStream()) {
            consulta = StreamUtils.copyToString(in, StandardCharsets.UTF_8);
        }
    }

    private Map<String,Object> parametros(HttpServletRequest req) {
        Cuenta cuenta = SesionCuenta.actual(req).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        Map<String,Object> p = new HashMap<>();
        p.put("cuenta",cuenta.id);
        p.put("github",cuenta.github);
        return p;
    }

    private JsonNode leer(String sql, Map<String,Object> p) throws IOException {
        List<String> filas = db.queryForList(sql,p,String.class);
        if (filas.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return json.readTree(filas.get(0));
    }

    @GetMapping
    JsonNode listar(HttpServletRequest req, @RequestParam Map<String,String> filtros,
                    @RequestParam(defaultValue="1") int pagina) throws IOException {
        Map<String,Object> p = parametros(req);
        for (String filtro : Arrays.asList("proyecto","ecosistema","familia","version","q","licencia","estado","nivel","presencia"))
            p.put(filtro,filtros.getOrDefault(filtro,"").trim());
        p.put("ambito",filtros.getOrDefault("ambito","actual"));
        p.put("desplazamiento",25L * Math.max(0L,pagina-1L));
        String orden;
        switch (filtros.getOrDefault("orden","")) {
            case "nivel": orden = "a.nivel DESC NULLS LAST,v.nombre"; break;
            case "fecha": orden = "v.ultima DESC"; break;
            case "proyectos": orden = "v.proyectos DESC,v.nombre"; break;
            case "version": orden = "v.version,v.nombre"; break;
            default: orden = "lower(v.nombre),v.version";
        }
        return leer(consulta.replace("/*orden*/",orden),p);
    }

    @GetMapping("/versiones/{variante}")
    JsonNode detalle(HttpServletRequest req, @PathVariable String variante,
                     @RequestParam(defaultValue="1") int pagina,
                     @RequestParam(defaultValue="historico") String ambito) throws IOException {
        Map<String,Object> p = parametros(req);
        p.put("variante",variante);
        p.put("ambito",ambito);
        p.put("inicio",25L * Math.max(0L,pagina-1L));
        return leer("WITH usos AS (SELECT c.documento,c.entrega,c.archivo,c.sha,c.proyecto,c.proyecto_nombre,c.repositorio," +
            "c.revision,c.commit_sha,c.pr,c.rama,c.fecha,c.artefacto,c.producto,c.actual,i.relacion,i.ordinal,i.datos," +
            "i.familia,i.evaluable,a.analisis,a.fecha analizado,a.estado,a.construida,a.resultado,count(*) OVER() total " +
            "FROM inv_contexto c JOIN inv_componente i USING(documento) JOIN sca_estado a USING(documento) " +
            "WHERE i.variante=:variante AND "+PERMISO+" AND (:ambito='historico' OR (:ambito='actual' AND c.actual) " +
            "OR (:ambito='pr' AND c.pr IS NOT NULL)) ORDER BY c.fecha DESC,c.documento,i.ordinal LIMIT 25 OFFSET :inicio) " +
            "SELECT jsonb_agg(to_jsonb(i)-'resultado'||jsonb_build_object('hallazgos',"+HALLAZGOS.replace("a.resultado","i.resultado")+
            "))::text FROM usos i HAVING count(*)>0",p);
    }

    @GetMapping("/sbom/{entrega}/{archivo}")
    JsonNode revision(HttpServletRequest req, @PathVariable UUID entrega,@PathVariable String archivo,
                      @RequestParam(required=false) UUID analisis) throws IOException {
        Map<String,Object> p = parametros(req);
        p.put("entrega",entrega);
        p.put("archivo",archivo);
        p.put("analisis",analisis);
        return leer("SELECT jsonb_build_object('documento',c.documento,'sha',c.sha,'actual',c.actual," +
            "'estado',CASE WHEN a.id IS DISTINCT FROM s.analisis THEN a.estado ELSE s.estado END," +
            "'error',coalesce(c.error,a.error),'seleccion',a.id,'ultimo',s.analisis,'base',(SELECT to_jsonb(b)-'unica' FROM sca_base b)," +
            "'historial',(SELECT coalesce(jsonb_agg(to_jsonb(t) ORDER BY t.fecha DESC),'[]') FROM " +
            "(SELECT z.id,z.fecha,z.motor,z.base,z.construida,z.configuracion,z.duracion,z.estado,z.error,r.sha,r.omitidos,r.fecha generado " +
            "FROM sca_analisis z LEFT JOIN sca_resultado r ON r.clave=z.resultado WHERE z.documento=c.documento) t)," +
            "'componentes',(SELECT coalesce(jsonb_agg(jsonb_build_object('ordinal',i.ordinal,'variante',i.variante," +
            "'familia',i.familia,'evaluable',i.evaluable,'hallazgos',"+HALLAZGOS+") ORDER BY i.ordinal),'[]') " +
            "FROM inv_componente i WHERE i.documento=c.documento))::text " +
            "FROM inv_contexto c JOIN sca_estado s USING(documento) LEFT JOIN sca_analisis a ON a.documento=c.documento " +
            "AND a.id=coalesce(cast(:analisis AS uuid),s.analisis) WHERE c.entrega=:entrega AND c.archivo=:archivo " +
            "AND (cast(:analisis AS uuid) IS NULL OR a.id IS NOT NULL) AND "+PERMISO,p);
    }

    @PostMapping(value="/{documento}/reevaluar",headers="X-Verificador-Operacion=1")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void reevaluar(HttpServletRequest req,@PathVariable UUID documento) {
        Map<String,Object> p = parametros(req);
        p.put("documento",documento);
        if (db.update("UPDATE inv_documento SET solicitado=true WHERE id=:documento " +
            "AND EXISTS(SELECT FROM inv_contexto c WHERE c.documento=:documento AND "+PERMISO+")",p)==0)
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    @GetMapping("/analisis/{id}/vulnerabilities.json")
    ResponseEntity<byte[]> descargar(HttpServletRequest req,@PathVariable UUID id) throws IOException {
        Map<String,Object> p = parametros(req);
        p.put("id",id);
        List<Map<String,Object>> filas = db.queryForList("SELECT r.informe,r.sha,c.proyecto_nombre,c.commit_sha,c.revision,c.entrega,c.archivo FROM sca_analisis a " +
            "JOIN sca_resultado r ON r.clave=a.resultado JOIN inv_contexto c USING(documento) WHERE a.id=:id AND "+PERMISO,p);
        if (filas.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        Map<String,Object> fila = filas.get(0);
        byte[] bytes = (byte[])fila.get("informe");
        String sha = DiscoEvidencias.hex(DiscoEvidencias.digerir(new ByteArrayInputStream(bytes)));
        if (!sha.equals(fila.get("sha"))) throw new ResponseStatusException(HttpStatus.CONFLICT);
        UUID revision = (UUID)fila.get("revision");
        NombreDescarga nombre = new NombreDescarga((String)fila.get("proyecto_nombre"), (String)fila.get("commit_sha"),
            revision != null ? revision : (UUID)fila.get("entrega"));
        String fuente = ((String)fila.get("archivo")).replaceFirst("\\.json$", "");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_JSON)
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                .filename(nombre.archivo("vulnerabilities-" + fuente + "-" + id.toString().substring(0, 8) + ".json")).build().toString())
            .eTag(sha).body(bytes);
    }
}
