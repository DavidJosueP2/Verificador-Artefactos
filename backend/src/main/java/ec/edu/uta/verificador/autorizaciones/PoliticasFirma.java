package ec.edu.uta.verificador.autorizaciones;

import ec.edu.uta.verificador.entornos.CatalogoEntornos;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import ec.edu.uta.verificador.github.aplicacion.ConstruirEnServidor;
import ec.edu.uta.verificador.github.aplicacion.RepositorioGithub;
import ec.edu.uta.verificador.github.dominio.Construccion;
import ec.edu.uta.verificador.github.dominio.ProyectoGithub;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;

@Service
public class PoliticasFirma {
    private static final String ESQUEMA = "consta-origen/autorizacion/v1";
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final Autoridad autoridad;
    private final ClavesFirma claves;
    private final RepositorioGithub proyectos;
    private final String constructor;
    private final CatalogoEntornos catalogo;

    public PoliticasFirma(JdbcTemplate db,ObjectMapper json,Autoridad autoridad,ClavesFirma claves,RepositorioGithub proyectos,
                          CatalogoEntornos catalogo, @Value("${verificador.constructor.firma.huella:}") String constructor) {
        this.catalogo=catalogo;
        this.db=db;
        this.json=json;
        this.autoridad=autoridad;
        this.claves=claves;
        this.proyectos=proyectos;
        this.constructor=constructor;
    }

    public static class Solicitud {
        public String accion,perfil,ramas,motivo,publica,documento,firma;
        public int dias;
        public long version;
    }

    private static String hash(String documento) {
        return Autoridad.sha(documento.getBytes(StandardCharsets.UTF_8));
    }

    private UUID configuracion(UUID id, boolean bloquear) {
        return db.queryForObject("SELECT configuracion FROM github_proyecto WHERE id=?" +
            (bloquear ? " FOR UPDATE" : ""),UUID.class,id);
    }

    public void informarImagenes(String npm,String java) {
        if (npm == null && java == null) return;
        if (!digest(npm)) npm = null;
        if (!digest(java)) java = null;
        db.update("UPDATE constructor_contacto SET imagen_npm=?,imagen_java=? WHERE " +
            "imagen_npm IS DISTINCT FROM ? OR imagen_java IS DISTINCT FROM ?",npm,java,npm,java);
    }

    private static boolean digest(String valor) {
        return valor!=null && valor.matches("sha256:[a-f0-9]{64}");
    }

    private String conjunto(ProyectoGithub p, boolean nueva, ObjectNode documento) {
        java.util.List<String> huellas=new ArrayList<>();
        for (ProyectoGithub.Componente c:p.componentes) {
            String id=catalogo.imagen(c.entorno,c.entorno.startsWith("node")?"npm":"spring-angular",nueva);
            if (!digest(id)) return null;
            huellas.add(id);
        }
        if (documento!=null) {
            documento.set("componentes",json.valueToTree(p.componentes));
            documento.set("huellas",json.valueToTree(huellas));
        }
        return "sha256:"+hash(String.join("\n",huellas));
    }

    private String perfilComponentes(ProyectoGithub p) {
        boolean java=false,node=false;
        for (ProyectoGithub.Componente c:p.componentes) {
            if (c.entorno.startsWith("node")) node=true;
            else java=true;
        }
        return java && node ? "spring-angular" : "componentes";
    }

    private ObjectNode imagenes(ProyectoGithub p) {
        if (p.componentes!=null) {
            String huella=conjunto(p,true,null);
            return json.createObjectNode().put("componentes",huella).put(perfilComponentes(p),huella);
        }
        if (p.entorno != null) return json.createObjectNode()
            .put("npm",catalogo.imagen(p.entorno,"npm",true))
            .put("spring-angular",catalogo.imagen(p.entorno,"spring-angular",true));
        Map<String,Object> fila=db.queryForMap("SELECT imagen_npm,imagen_java FROM constructor_contacto");
        return json.createObjectNode().put("npm",(String)fila.get("imagen_npm"))
            .put("spring-angular",(String)fila.get("imagen_java"));
    }

    private static void exigir(boolean prueba,String mensaje) {
        if (!prueba) throw new IllegalArgumentException(mensaje);
    }

    private static boolean ramaValida(String rama) {
        return rama.length()<=240 && rama.matches("[A-Za-z0-9_-][A-Za-z0-9._-]*(/[A-Za-z0-9_-][A-Za-z0-9._-]*)*(/\\*)?")
            && !rama.contains("..") && !rama.endsWith(".") && !rama.matches(".*\\.lock(/.*)?");
    }

    static boolean incluye(JsonNode regla,String referencia) {
        for (JsonNode valor : regla.path("referencias")) {
            String patron=valor.asText();
            if (patron.equals(referencia) || (patron.endsWith("/*") &&
                referencia.startsWith(patron.substring(0,patron.length()-1)))) return true;
        }
        return false;
    }

    private ObjectNode construir(ProyectoGithub p,UUID config,String login,Solicitud s,Instant fecha,
                                  JsonNode previa) {
        exigir(s.publica!=null && s.publica.length()<=256,"Falta la clave pública.");
        exigir(s.motivo!=null && s.motivo.trim().length()>=3 && s.motivo.length()<=300,"Indica un motivo de 3 a 300 caracteres.");
        if (s.version!=previa.path("version").asLong()) throw new IllegalStateException("Hay una versión más reciente.");
        ObjectNode d=json.createObjectNode().put("esquema",ESQUEMA).put("proyecto",p.id.toString())
            .put("version",s.version+1).put("anterior",previa.path("huella").asText(""))
            .put("accion",s.accion).put("fecha",fecha.toString()).put("responsable",p.usuario)
            .put("usuario",login).put("clave",Autoridad.huella(s.publica)).put("motivo",s.motivo.trim())
            .put("configuracion",config.toString()).put("repositorio",p.repositorio).put("nombre",p.nombreRepositorio)
            .put("instalacion",p.instalacion);
        if ("REVOCAR".equals(s.accion)) {
            exigir("APROBAR".equals(previa.path("accion").asText()),"No hay una autorización que revocar.");
            return d;
        }
        exigir("APROBAR".equals(s.accion) && p.activo && p.comando!=null,"Se requiere una construcción activa de servidor propio.");
        exigir(constructor.matches("[a-f0-9]{64}"),"Falta configurar la clave del constructor.");
        exigir(p.componentes!=null ? ("componentes".equals(s.perfil)||perfilComponentes(p).equals(s.perfil)) : "npm".equals(s.perfil)||"spring-angular".equals(s.perfil),"Perfil desconocido.");
        if (p.entorno!=null) d.put("entorno",p.entorno);
        String imagen=p.componentes!=null ? conjunto(p,true,d) : imagenes(p).path(s.perfil).asText("");
        exigir(digest(imagen),"El worker aún no comunicó la imagen de este perfil. Comprueba que esté actualizado.");
        exigir(s.dias>=1 && s.dias<=365,"La vigencia debe ser de 1 a 365 días.");
        exigir(s.ramas!=null && s.ramas.length()<=5000,"Indica las ramas de la autorización.");
        Set<String> referencias=new TreeSet<>();
        for (String valor:s.ramas.split("\\R")) {
            String rama=valor.trim().replaceFirst("^refs/heads/","");
            if (rama.isEmpty()) continue;
            exigir(ramaValida(rama),"Rama inválida. Usa nombres exactos o un prefijo seguido de /*.");
            referencias.add("refs/heads/"+rama);
        }
        exigir(!referencias.isEmpty() && referencias.size()<=30,"Indica entre 1 y 30 ramas.");
        d.put("perfil",s.perfil).put("imagen",imagen).put("constructor",ConstruirEnServidor.BUILDER_ID)
            .put("tipo",ConstruirEnServidor.BUILD_TYPE).put("claveConstructor",constructor)
            .put("vence",fecha.plus(Duration.ofDays(s.dias)).toString()).put("comando",p.comando);
        d.set("salidas",json.valueToTree(p.salidas.split("\n")));
        d.set("referencias",json.valueToTree(referencias));
        return d;
    }

    private boolean autentica(JsonNode d,String documento,String firma,String publica,UUID proyecto) throws IOException {
        return ESQUEMA.equals(d.path("esquema").asText()) && proyecto.toString().equals(d.path("proyecto").asText())
            && Autoridad.verifica(publica,documento,firma)
            && Autoridad.huella(publica).equals(d.path("clave").asText())
            && claves.historica(d.path("responsable").asLong(),d.path("clave").asText(),Instant.parse(d.path("fecha").asText()));
    }

    private List<ObjectNode> historial(UUID proyecto) throws IOException {
        List<ObjectNode> eventos=new ArrayList<>();
        String anterior="";
        for (Map<String,Object> fila:db.queryForList("SELECT * FROM autorizacion_firma WHERE proyecto=? ORDER BY version",proyecto)) {
            String texto=(String)fila.get("documento");
            ObjectNode d=(ObjectNode)json.readTree(texto);
            if (!autentica(d,texto,(String)fila.get("firma"),(String)fila.get("publica"),proyecto)
                || !anterior.equals(d.path("anterior").asText()) || !hash(texto).equals(fila.get("huella"))
                || d.path("version").asLong()!=eventos.size()+1 || d.path("version").asLong()!=(Long)fila.get("version"))
                throw new IllegalStateException("Firma o secuencia de autorizaciones inválida. Se ha suspendido la firma.");
            anterior=hash(texto);
            eventos.add(d.put("huella",anterior));
        }
        if (!autoridad.ultima(proyecto).equals(anterior))
            throw new IllegalStateException("El historial difiere del registro protegido. Firma suspendida.");
        Collections.reverse(eventos);
        return eventos;
    }

    private JsonNode ultima(List<ObjectNode> eventos) {
        return eventos.isEmpty()?json.createObjectNode():eventos.get(0);
    }

    private String vigencia(ProyectoGithub p,UUID config,JsonNode d) throws IOException {
        if (!d.has("accion")) return "PENDIENTE";
        if ("REVOCAR".equals(d.path("accion").asText())) return "REVOCADA";
        if (!d.path("clave").asText().equals(claves.activa(p.usuario))) return "CLAVE_RETIRADA";
        if (!p.activo || p.comando==null || !p.id.toString().equals(d.path("proyecto").asText())
                || p.repositorio!=d.path("repositorio").asLong() || p.instalacion!=d.path("instalacion").asLong()
                || !config.toString().equals(d.path("configuracion").asText()) || !p.nombreRepositorio.equals(d.path("nombre").asText())
                || !p.comando.equals(d.path("comando").asText()) || !json.valueToTree(p.salidas.split("\n")).equals(d.path("salidas"))
                || !constructor.equals(d.path("claveConstructor").asText()) || p.usuario!=d.path("responsable").asLong()
                || !autoridad.operador(p.usuario) || !ConstruirEnServidor.BUILDER_ID.equals(d.path("constructor").asText())
                || !ConstruirEnServidor.BUILD_TYPE.equals(d.path("tipo").asText())) return "CAMBIOS";
        if (!Instant.parse(d.path("vence").asText()).isAfter(Instant.now())) return "VENCIDA";
        if (!Objects.equals(p.entorno,d.path("entorno").asText(null))) return "CAMBIOS";
        String perfil=d.path("perfil").asText();
        if (p.componentes!=null && !json.valueToTree(p.componentes).equals(d.path("componentes"))) return "CAMBIOS";
        String imagen = p.componentes!=null ? conjunto(p,false,null) : p.entorno==null ? imagenes(p).path(perfil).asText() : catalogo.imagen(p.entorno,perfil,false);
        if (!d.path("imagen").asText().equals(imagen)) return "IMAGEN_CAMBIADA";
        return "VIGENTE";
    }

    @Transactional(readOnly=true)
    public ObjectNode consultar(ProyectoGithub p,boolean conectado) throws IOException {
        claves.bloquear(p.usuario);
        List<ObjectNode> lista=historial(p.id);
        ObjectNode respuesta=json.createObjectNode().put("estado",vigencia(p,configuracion(p.id,false),ultima(lista)))
            .put("operador",autoridad.operador(p.usuario)).put("conectado",conectado)
            .put("pin",claves.activa(p.usuario)).put("cuenta",p.usuario).put("claveConstructor",constructor);
        respuesta.set("imagenes",imagenes(p));
        respuesta.set("historial",json.valueToTree(lista));
        return respuesta;
    }

    @Transactional(rollbackFor=Exception.class)
    public ObjectNode gestionar(ProyectoGithub proyecto,String login,Solicitud s,boolean confirmar) throws IOException {
        if (!autoridad.operador(proyecto.usuario)) throw new SecurityException("La cuenta no tiene el rol de autorizador.");
        UUID config=configuracion(proyecto.id,true);
        ProyectoGithub p=proyectos.proyecto(proyecto.id).orElseThrow(IllegalStateException::new);
        if (p.usuario!=proyecto.usuario || !p.nombreRepositorio.equals(proyecto.nombreRepositorio))
            throw new IllegalStateException("El proyecto cambió.");
        claves.bloquear(p.usuario);
        List<ObjectNode> eventos=historial(p.id);
        Instant fecha=Instant.now();
        if (confirmar) {
            exigir(s.documento!=null && s.documento.length()<60000 && s.firma!=null && s.firma.length()<200,"Firma incompleta.");
            try { fecha=Instant.parse(json.readTree(s.documento).path("fecha").asText()); }
            catch (Exception e) { throw new IllegalArgumentException("Documento inválido."); }
            exigir(!fecha.isAfter(Instant.now()) && fecha.isAfter(Instant.now().minusSeconds(300)),"La revisión caducó. Vuelve a prepararla.");
        }
        ObjectNode d=construir(p,config,login,s,fecha,ultima(eventos));
        String pin=claves.activa(p.usuario);
        if (pin.isEmpty() || !pin.equals(d.path("clave").asText())) throw new SecurityException("Registra o importa la clave vigente en Mi perfil.");
        String texto=json.writeValueAsString(d);
        String huella=hash(texto);
        if (confirmar) {
            if (!texto.equals(s.documento) || !Autoridad.verifica(s.publica,texto,s.firma))
                throw new SecurityException("Firma inválida o configuración modificada. Vuelve a revisar la política.");
            db.update("INSERT INTO autorizacion_firma(proyecto,version,huella,documento,firma,publica) VALUES (?,?,?,?,?,?)",
                p.id,s.version+1,huella,texto,s.firma,s.publica);
            autoridad.anclar(p.usuario,p.id,d.path("anterior").asText(),huella);
        }
        return json.createObjectNode().put("documento",texto).put("huella",huella);
    }

    /** Se fija la versión al reclamar y se comprueba otra vez bajo bloqueo al firmar. */
    @Transactional(rollbackFor=Exception.class)
    public JsonNode aplicar(Construccion c,boolean reclamar) throws IOException {
        UUID config=configuracion(c.proyecto,true);
        ProyectoGithub p=proyectos.proyecto(c.proyecto).orElseThrow(IllegalStateException::new);
        claves.bloquear(p.usuario);
        JsonNode d=ultima(historial(p.id));
        if (!"VIGENTE".equals(vigencia(p,config,d)) || !incluye(d,c.referencia)
            || !c.comando.equals(p.comando) || !c.salidas.equals(p.salidas)
            || !Objects.equals(p.componentes==null ? null : json.valueToTree(p.componentes),catalogo.componentes(c.id))
            || !Objects.equals(p.entorno,catalogo.delTrabajo(c.id))) return null;
        String huella=d.path("huella").asText();
        if (reclamar) {
            if (db.update("UPDATE github_construccion SET autorizacion=? WHERE id=? AND reclamo=? AND estado='COMPILANDO'",
                huella,c.id,c.reclamo)!=1) return null;
        } else if (!huella.equals(db.queryForObject("SELECT autorizacion FROM github_construccion WHERE id=? AND reclamo=?",
            String.class,c.id,c.reclamo))) return null;
        return d;
    }

    @Transactional(readOnly=true, isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public byte[] descargar(UUID proyecto, long version) throws IOException {
        for (JsonNode evento : historial(proyecto)) {
            if (evento.get("version").asLong() == version) return evidencia(evento.get("huella").asText());
        }
        throw new IllegalArgumentException("No existe esa versión de la autorización.");
    }

    public byte[] evidencia(String huella) throws IOException {
        Map<String,Object> valores=db.queryForMap("SELECT documento,firma,publica FROM autorizacion_firma WHERE huella=?",huella);
        return json.writeValueAsBytes(valores);
    }

    public boolean comprobarHistorica(byte[] evidencia,JsonNode declaracion,String claveConstructor,boolean spring) {
        try {
            JsonNode sobre=json.readTree(evidencia);
            String texto=sobre.path("documento").asText();
            JsonNode d=json.readTree(texto);
            UUID proyecto=UUID.fromString(d.path("proyecto").asText());
            JsonNode parametros=declaracion.at("/predicate/buildDefinition/externalParameters");
            JsonNode meta=declaracion.at("/predicate/runDetails/metadata");
            Instant fin=Instant.parse(meta.path("finishedOn").asText());
            String id=meta.path("invocationId").asText().replaceFirst("^urn:uuid:","");
            return autentica(d,texto,sobre.path("firma").asText(),sobre.path("publica").asText(),proyecto)
                && "APROBAR".equals(d.path("accion").asText()) && claveConstructor.equals(d.path("claveConstructor").asText())
                && spring=="spring-angular".equals(d.path("perfil").asText())
                && hash(texto).equals(parametros.path("authorizationSha256").asText())
                && d.path("imagen").equals(parametros.path("image"))
                && d.path("constructor").equals(declaracion.at("/predicate/runDetails/builder/id"))
                && d.path("tipo").equals(declaracion.at("/predicate/buildDefinition/buildType"))
                && d.path("nombre").equals(parametros.path("repository")) && incluye(d,parametros.path("ref").asText())
                && d.path("comando").equals(parametros.path("command"))
                && d.path("salidas").equals(json.valueToTree(parametros.path("outputs").asText().split("\n")))
                && !fin.isBefore(Instant.parse(d.path("fecha").asText())) && fin.isBefore(Instant.parse(d.path("vence").asText()))
                && db.queryForObject("SELECT EXISTS(SELECT FROM github_construccion WHERE id=? AND proyecto=? AND autorizacion=?)",
                    Boolean.class,UUID.fromString(id),proyecto,hash(texto));
        } catch (IOException | RuntimeException error) { return false; }
    }
}
