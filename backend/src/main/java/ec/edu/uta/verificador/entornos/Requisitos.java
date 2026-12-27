package ec.edu.uta.verificador.entornos;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.core.json.JsonReadFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.StringReader;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.InputSource;
import org.xml.sax.helpers.DefaultHandler;

/** Extrae metadatos de compilación sin ejecutar ni devolver los manifiestos. */
public final class Requisitos {
    private static final Pattern JAVA = Pattern.compile(
        "(?:<java\\.version>|<maven\\.compiler\\.(?:release|source)>|<release>|JavaLanguageVersion\\.of\\(|" +
        "sourceCompatibility\\s*=\\s*(?:JavaVersion\\.VERSION_)?|jvmToolchain\\()\\s*['\"]?(\\d{1,2})\\b");
    private final ObjectMapper json;
    public final ObjectNode datos;
    private final ArrayNode archivos;
    private final ArrayNode presentes;
    private final ArrayNode directorios;

    public Requisitos(ObjectMapper json) {
        this.json=json;
        datos=json.createObjectNode().put("parcial",false);
        archivos=datos.putArray("archivos");
        presentes=datos.putArray("presentes");
        directorios=datos.putArray("directorios");
    }

    public boolean admite(String ruta) {
        return rutaSegura(ruta) && ruta.matches("(?:[a-zA-Z0-9_.-]+/){0,4}(?:package\\.json|\\.nvmrc|\\.node-version|\\.java-version|pom\\.xml|build\\.gradle(?:\\.kts)?|angular\\.json|nest-cli\\.json|tsconfig(?:\\.[a-zA-Z0-9_-]+)?\\.json|vite\\.config\\.(?:[cm]?[jt]s))")
            && !generado(ruta);
    }

    /** Las presencias se obtienen del árbol, sin descargar lockfiles ni archivos de credenciales. */
    public void registrar(String ruta, boolean directorio) {
        if (!rutaSegura(ruta) || generado(ruta)) return;
        if (directorio) {
            if (directorios.size() < 2000) directorios.add(ruta);
            else datos.put("arbolParcial", true);
        } else if (admite(ruta) || ruta.matches("(?:[a-zA-Z0-9_.-]+/)*(?:package-lock\\.json|npm-shrinkwrap\\.json|yarn\\.lock|pnpm-lock\\.yaml|settings\\.gradle(?:\\.kts)?|gradlew|mvnw)")) {
            if (presentes.size() < 2000) presentes.add(ruta);
            else datos.put("arbolParcial", true);
        }
    }

    private static boolean generado(String ruta) {
        return ("/" + ruta + "/").matches(".*/(?:node_modules|dist|target|build|\\.git)/.*");
    }

    private static boolean rutaSegura(String ruta) {
        return ruta != null && ruta.length() <= 220 && ruta.matches("[a-zA-Z0-9_.-]+(?:/[a-zA-Z0-9_.-]+)*")
            && !java.util.Arrays.asList(ruta.split("/")).contains("..") && !java.util.Arrays.asList(ruta.split("/")).contains(".");
    }

    public void leer(String ruta,String texto) {
        ObjectNode r=archivos.addObject().put("ruta",ruta);
        String nombre=ruta.substring(ruta.lastIndexOf('/')+1);
        if ("package.json".equals(nombre)) {
            try {
                JsonNode pkg=json.readTree(texto);
                if (pkg == null || !pkg.isObject()) { datos.put("parcial",true); return; }
                String nodo=pkg.at("/engines/node").asText(pkg.at("/volta/node").asText(""));
                if (!nodo.isEmpty()) version(r,"node",nodo);
                String angular=pkg.path("dependencies").path("@angular/core").asText(
                    pkg.path("devDependencies").path("@angular/core").asText(""));
                if (!angular.isEmpty()) version(r,"angular",angular);
                leerPaquete(r, pkg);
            } catch (IOException e) { datos.put("parcial",true); }
        } else if (nombre.equals(".nvmrc") || nombre.equals(".node-version")) {
            version(r,"node",texto.trim());
        } else if (nombre.equals("angular.json") || nombre.startsWith("tsconfig") || nombre.equals("nest-cli.json")) {
            try {
                JsonNode config = json.reader().with(JsonReadFeature.ALLOW_JAVA_COMMENTS)
                    .with(JsonReadFeature.ALLOW_TRAILING_COMMA).readTree(texto);
                if (config == null || !config.isObject()) { datos.put("parcial", true); return; }
                if (nombre.equals("angular.json")) leerAngular(r, config);
                else if (nombre.equals("nest-cli.json")) ruta(r, "config", config.at("/compilerOptions/tsConfigPath").asText(""));
                else {
                    salida(r, config.at("/compilerOptions/outDir").asText(""), "declarada");
                    ruta(r, "config", config.path("extends").asText(""));
                }
            } catch (IOException e) { datos.put("parcial", true); }
        } else if (nombre.startsWith("vite.config.")) {
            Matcher m = Pattern.compile("\\boutDir\\s*:\\s*['\"]([^'\"]+)['\"]").matcher(texto);
            if (m.find()) salida(r, m.group(1), "declarada");
            else if (!texto.contains("outDir")) salida(r, "dist", "convencion");
        } else {
            r.put("herramienta",nombre.equals("pom.xml") ? "Maven" :
                nombre.startsWith("build.gradle") ? "Gradle" : "Java");
            if (nombre.equals(".java-version")) {
                version(r,"java",texto.trim().split("\\.")[0]);
            } else {
                Matcher m=JAVA.matcher(texto);
                if (m.find()) r.put("java",m.group(1));
                if (nombre.equals("pom.xml")) leerMaven(r, texto);
                else leerGradle(r, texto);
            }
        }
    }

    private void leerPaquete(ObjectNode r, JsonNode pkg) {
        String gestor = pkg.path("packageManager").asText("").split("@", 2)[0];
        if (gestor.matches("npm|pnpm|yarn|bun")) r.put("gestor", gestor);
        JsonNode workspaces = pkg.path("workspaces");
        if (workspaces.isObject()) workspaces = workspaces.path("packages");
        if (workspaces.isArray()) {
            ArrayNode espacios = r.putArray("workspaces");
            for (JsonNode espacio : workspaces) {
                String patron = espacio.asText("");
                if (patron.matches("[a-zA-Z0-9_.*?/-]{1,180}") && !patron.startsWith("/") && !patron.contains("..")) espacios.add(patron);
                if (espacios.size() == 100) { datos.put("parcial",true); break; }
            }
        }
        JsonNode scripts = pkg.path("scripts");
        for (String nombre : new String[]{"build", "build:prod", "build:production", "compile"}) {
            String comando = scripts.path(nombre).asText("");
            if (comando.trim().isEmpty()) continue;
            r.put("script", nombre);
            if (comando.matches("(?s).*\\bng\\s+build\\b.*")) {
                r.put("tipoBuild", "angular");
                Matcher m = Pattern.compile("\\bng\\s+build\\s+([a-zA-Z0-9_.-]+)").matcher(comando);
                if (m.find() && !m.group(1).startsWith("-")) r.put("proyectoAngular", m.group(1));
                Matcher configuracion = Pattern.compile("(?:--configuration[= ]+|-c\\s+)([a-zA-Z0-9_-]+)").matcher(comando);
                if (configuracion.find()) r.put("configuracionAngular", configuracion.group(1));
            } else if (comando.matches("(?s).*\\bvite\\s+build\\b.*")) r.put("tipoBuild", "vite");
            else if (comando.matches("(?s).*\\bnest\\s+build\\b.*")) r.put("tipoBuild", "nest");
            else if (comando.matches("(?s).*\\btsc\\b.*")) r.put("tipoBuild", "typescript");
            Matcher config = Pattern.compile("\\btsc\\s+(?:-p|--project)[= ]+['\"]?([a-zA-Z0-9_./-]+)").matcher(comando);
            if (config.find()) ruta(r,"config", config.group(1));
            Matcher salida = Pattern.compile("--(?:outDir|output-path)[= ]+['\"]?([a-zA-Z0-9_./-]+)").matcher(comando);
            if (salida.find() && !"angular".equals(r.path("tipoBuild").asText())) salida(r, salida.group(1), "declarada");
            break;
        }
    }

    private void leerAngular(ObjectNode r, JsonNode config) {
        ArrayNode proyectos = r.putArray("proyectosAngular");
        config.path("projects").fields().forEachRemaining(entrada -> {
            JsonNode proyecto = entrada.getValue();
            JsonNode build = proyecto.path("architect").path("build");
            if (build.isMissingNode()) build = proyecto.path("targets").path("build");
            if (!"application".equals(proyecto.path("projectType").asText()) || !rutaSegura(entrada.getKey()) || !build.isObject()) return;
            boolean aplicacion = build.path("builder").asText().endsWith(":application");
            ObjectNode p = proyectos.addObject().put("nombre",entrada.getKey());
            String defecto = build.path("defaultConfiguration").asText("");
            if (!defecto.isEmpty() && defecto.matches("[a-zA-Z0-9_-]+")) p.put("configuracion", defecto);
            JsonNode opciones = build.path("options");
            JsonNode base = opciones.path("outputPath");
            JsonNode seleccionada = build.path("configurations").path(defecto);
            salida(p, salidaAngular(seleccionada.has("outputPath") ? seleccionada.path("outputPath") : base,
                aplicacion && !servidorAngular(opciones, seleccionada)), "declarada");
            ObjectNode variantes = p.putObject("configuraciones");
            build.path("configurations").fields().forEachRemaining(variante -> {
                if (variante.getKey().matches("[a-zA-Z0-9_-]+")) {
                    String valor = salidaAngular(variante.getValue().has("outputPath") ? variante.getValue().path("outputPath") : base,
                        aplicacion && !servidorAngular(opciones, variante.getValue()));
                    ruta(variantes, variante.getKey(), valor);
                }
            });
        });
    }

    private static boolean servidorAngular(JsonNode opciones, JsonNode configuracion) {
        JsonNode servidor = configuracion.has("server") ? configuracion.path("server") : opciones.path("server");
        return servidor.isTextual() && !servidor.asText().isEmpty();
    }

    private static String salidaAngular(JsonNode ruta, boolean aplicacion) {
        String base = ruta.isObject() ? ruta.path("base").asText("") : ruta.asText("");
        if (base.isEmpty() || !aplicacion) return base;
        String browser = ruta.isObject() ? ruta.path("browser").asText("browser") : "browser";
        return browser.isEmpty() ? base : base + "/" + browser;
    }

    private void leerMaven(ObjectNode r, String texto) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            factory.setExpandEntityReferences(false);
            javax.xml.parsers.DocumentBuilder lector = factory.newDocumentBuilder();
            lector.setErrorHandler(new DefaultHandler());
            Element proyecto = lector.parse(new InputSource(new StringReader(texto))).getDocumentElement();
            if (!"project".equals(proyecto.getTagName())) return;
            String tipo = valor(proyecto,"packaging");
            if (tipo.isEmpty()) tipo = "jar";
            r.put("tipoBuild", tipo.matches("jar|war|pom") ? tipo : "otro");
            Element modulos = hijo(proyecto, "modules");
            if (modulos != null) {
                ArrayNode lista = r.putArray("modulos");
                for (Node n = modulos.getFirstChild(); n != null; n = n.getNextSibling()) {
                    if (n instanceof Element && "module".equals(n.getNodeName())) {
                        String modulo = n.getTextContent().trim();
                        if (rutaSegura(modulo)) lista.add(modulo);
                    }
                }
            }
            if (!tipo.matches("jar|war")) return;
            Map<String,String> propiedades = new LinkedHashMap<>();
            Element props = hijo(proyecto,"properties");
            if (props != null) for (Node n = props.getFirstChild(); n != null; n = n.getNextSibling())
                if (n instanceof Element) propiedades.put(n.getNodeName(), n.getTextContent().trim());
            String artefacto = valor(proyecto,"artifactId"), version = valor(proyecto,"version");
            if (version.isEmpty()) version = valor(hijo(proyecto,"parent"),"version");
            propiedades.put("project.artifactId", artefacto);
            propiedades.put("project.version", version);
            propiedades.put("project.basedir", ".");
            Element build = hijo(proyecto,"build");
            String directorio = valor(build,"directory");
            if (directorio.isEmpty()) directorio = "target";
            propiedades.put("project.build.directory", directorio);
            String nombre = valor(build,"finalName");
            if (nombre.isEmpty() && !artefacto.isEmpty() && !version.isEmpty()) nombre = artefacto + "-" + version;
            if (!nombre.isEmpty()) salida(r, resolver(directorio + "/" + nombre + "." + tipo, propiedades), "declarada");
        } catch (Exception e) {
            datos.put("parcial", true);
        }
    }

    private static Element hijo(Element padre, String nombre) {
        if (padre != null) for (Node n = padre.getFirstChild(); n != null; n = n.getNextSibling())
            if (n instanceof Element && nombre.equals(n.getNodeName())) return (Element)n;
        return null;
    }

    private static String valor(Element padre, String nombre) {
        Element e = hijo(padre,nombre);
        return e == null ? "" : e.getTextContent().trim();
    }

    private static String resolver(String texto, Map<String,String> propiedades) {
        if (texto.length() > 220) return "";
        for (int i = 0; i < 5; i++) for (Map.Entry<String,String> p : propiedades.entrySet()) {
            String variable = "${" + p.getKey() + "}";
            if (!texto.contains(variable)) continue;
            if (p.getValue().length() > 220) return "";
            texto = texto.replace(variable,p.getValue());
            if (texto.length() > 220) return "";
        }
        return texto;
    }

    private void leerGradle(ObjectNode r, String texto) {
        Matcher archivo = Pattern.compile("\\barchiveFileName\\s*(?:=|\\.set\\()\\s*['\"]([a-zA-Z0-9_.-]+\\.(?:jar|war))['\"]").matcher(texto);
        if (archivo.find() && !texto.matches("(?s).*\\b(?:destinationDirectory|buildDir|buildDirectory)\\b.*"))
            salida(r,"build/libs/" + archivo.group(1),"declarada");
        else if (texto.matches("(?s).*['\"](?:java|java-library|war|org\\.springframework\\.boot|org\\.jetbrains\\.kotlin\\.jvm|jvm)['\"].*") &&
                !texto.matches("(?s).*\\b(?:destinationDirectory|buildDir|buildDirectory)\\b.*")) salida(r,"build/libs","convencion");
    }

    private static void ruta(ObjectNode r, String campo, String valor) {
        String limpia = valor.replaceFirst("^\\./", "").replaceFirst("/$", "");
        if (rutaSegura(limpia)) r.put(campo, limpia);
    }

    private static void salida(ObjectNode r, String valor, String certeza) {
        ruta(r,"salida",valor);
        if (r.has("salida")) r.put("certezaSalida",certeza);
    }

    private void version(ObjectNode r,String tipo,String valor) {
        if (valor.matches("[A-Za-z0-9.*^|+<>=~ /_-]{1,100}")) r.put(tipo,valor);
        else datos.put("parcial",true);
    }
}
