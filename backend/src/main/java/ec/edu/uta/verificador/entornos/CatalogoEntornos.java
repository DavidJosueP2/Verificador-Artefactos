package ec.edu.uta.verificador.entornos;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import ec.edu.uta.verificador.autorizaciones.Autoridad;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.util.*;

@Service
public class CatalogoEntornos {
    // Proyectos anteriores al catálogo que usan los dos perfiles predeterminados del piloto.
    private static final String ENTORNO_PROYECTO = "COALESCE(p.entorno, CASE WHEN p.componentes IS NOT NULL OR p.comando IS NULL THEN NULL " +
        "WHEN p.comando ~ '(gradle|mvn)' THEN 'java21-node22' ELSE 'node22' END)";
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final Autoridad autoridad;
    private static final List<String> ESTADOS = Arrays.asList("COMPROBANDO","RESTAURANDO","DESCARGANDO",
        "CONSTRUYENDO","RESPALDANDO","LISTO","ERROR","SIN_RESPALDO","DISTINTA");

    public CatalogoEntornos(JdbcTemplate db, ObjectMapper json, Autoridad autoridad) {
        this.db = db;
        this.json = json;
        this.autoridad = autoridad;
    }

    public ObjectNode consultar(long usuario) {
        ObjectNode datos = json.createObjectNode().put("operador", autoridad.operador(usuario));
        datos.put("conectado", Boolean.TRUE.equals(db.queryForObject(
            "SELECT consultado_en>now()-interval '60 seconds' OR EXISTS(SELECT FROM github_construccion " +
            "WHERE estado='COMPILANDO' AND actividad_en>now()-interval '60 seconds') FROM constructor_contacto",Boolean.class)));
        datos.set("entornos", json.valueToTree(db.queryForList(
            "SELECT e.*,e.actualizado::text AS fecha,(SELECT count(*) FROM github_proyecto p WHERE (" + ENTORNO_PROYECTO + "=e.id OR EXISTS(SELECT FROM jsonb_array_elements(p.componentes) c WHERE c->>'entorno'=e.id)) AND p.activo) AS usos " +
            "FROM entorno_compilacion e ORDER BY activo DESC,jdk,nodo DESC,id DESC")));
        return datos;
    }

    public void gestionar(long usuario,String id,String accion) {
        if (!autoridad.operador(usuario)) throw new SecurityException("Se necesita el rol de autorizador.");
        if ("pausar".equals(accion)) {
            if (db.update("UPDATE entorno_compilacion SET activo=false, solicitud=solicitud+1 " +
                    "WHERE id=? AND NOT EXISTS(SELECT FROM github_proyecto p WHERE (" + ENTORNO_PROYECTO + "=? OR EXISTS(SELECT FROM jsonb_array_elements(p.componentes) c WHERE c->>'entorno'=?)) AND p.activo) " +
                    "AND NOT EXISTS(SELECT FROM github_construccion WHERE (entorno=? OR EXISTS(SELECT FROM jsonb_array_elements(componentes) c WHERE c->>'entorno'=?)) AND estado IN ('EN_COLA','COMPILANDO'))",id,id,id,id,id)==0)
                throw new IllegalStateException("El entorno está en uso. Cambia primero los proyectos que lo utilizan.");
        } else if ("preparar".equals(accion)) {
            if (db.update("UPDATE entorno_compilacion SET activo=true,estado='PENDIENTE',solicitud=solicitud+1 WHERE id=?",id)==0)
                throw new IllegalArgumentException("Entorno desconocido.");
        } else throw new IllegalArgumentException("Operación desconocida.");
    }

    public List<Map<String,Object>> plan() {
        return db.queryForList("SELECT id,solicitud,imagen FROM entorno_compilacion e WHERE activo " +
            "AND (jdk=0 OR nodo='' OR EXISTS(SELECT FROM github_proyecto p WHERE p.activo AND " +
            ENTORNO_PROYECTO + "=e.id) OR EXISTS(SELECT FROM github_construccion c WHERE c.entorno=e.id " +
            "AND c.estado IN ('EN_COLA','COMPILANDO'))) ORDER BY actualizado NULLS FIRST");
    }

    public static class Informe {
        public String estado, imagen;
        public boolean respaldo;
        public long solicitud;
    }

    public void informar(String id, Informe i) {
        boolean listo = "LISTO".equals(i.estado) || "SIN_RESPALDO".equals(i.estado);
        if (!ESTADOS.contains(i.estado) || (listo && (i.imagen==null || !i.imagen.matches("sha256:[a-f0-9]{64}"))))
            throw new IllegalArgumentException("Informe de entorno inválido.");
        db.update("UPDATE entorno_compilacion SET estado=?,imagen=COALESCE(?,imagen),respaldo=?,actualizado=now() " +
            "WHERE id=? AND activo AND solicitud=?",i.estado,listo ? i.imagen : null,i.respaldo,id,i.solicitud);
    }

    public String imagen(String id, String perfil, boolean nueva) {
        return db.queryForObject("SELECT CASE WHEN activo AND (jdk>0)=? AND (estado IN ('LISTO','SIN_RESPALDO') OR " +
            "(? AND estado NOT IN ('ERROR','DISTINTA'))) THEN imagen END FROM entorno_compilacion WHERE id=?",
            String.class,"spring-angular".equals(perfil),!nueva,id);
    }

    public com.fasterxml.jackson.databind.JsonNode componentes(UUID id) {
        String datos=db.queryForObject("SELECT componentes::text FROM github_construccion WHERE id=?",String.class,id);
        try { return datos==null ? null : json.readTree(datos); }
        catch (java.io.IOException e) { throw new IllegalStateException(e); }
    }

    public String delTrabajo(UUID id) {
        return db.queryForObject("SELECT entorno FROM github_construccion WHERE id=?",String.class,id);
    }
}
