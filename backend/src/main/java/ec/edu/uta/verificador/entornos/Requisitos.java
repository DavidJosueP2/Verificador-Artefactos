package ec.edu.uta.verificador.entornos;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Extrae únicamente versiones y rutas. Los manifiestos no se ejecutan ni se envían al cliente. */
public final class Requisitos {
    private static final Pattern JAVA = Pattern.compile(
        "(?:<java\\.version>|<maven\\.compiler\\.(?:release|source)>|<release>|JavaLanguageVersion\\.of\\(|" +
        "sourceCompatibility\\s*=\\s*(?:JavaVersion\\.VERSION_)?|jvmToolchain\\()\\s*['\"]?(\\d{1,2})\\b");
    private final ObjectMapper json;
    public final ObjectNode datos;
    private final ArrayNode archivos;

    public Requisitos(ObjectMapper json) {
        this.json=json;
        datos=json.createObjectNode().put("parcial",false);
        archivos=datos.putArray("archivos");
    }

    public boolean admite(String ruta) {
        return ruta.length()<220 && ruta.matches("(?:[a-zA-Z0-9_-]+/){0,3}(?:package\\.json|\\.nvmrc|\\.node-version|\\.java-version|pom\\.xml|build\\.gradle(?:\\.kts)?)")
            && !ruta.contains("node_modules/") && !ruta.contains("dist/") && !ruta.contains("target/");
    }

    public void leer(String ruta,String texto) {
        ObjectNode r=archivos.addObject().put("ruta",ruta);
        String nombre=ruta.substring(ruta.lastIndexOf('/')+1);
        if ("package.json".equals(nombre)) {
            try {
                JsonNode pkg=json.readTree(texto);
                String nodo=pkg.at("/engines/node").asText(pkg.at("/volta/node").asText(""));
                if (!nodo.isEmpty()) version(r,"node",nodo);
                String angular=pkg.path("dependencies").path("@angular/core").asText(
                    pkg.path("devDependencies").path("@angular/core").asText(""));
                if (!angular.isEmpty()) version(r,"angular",angular);
            } catch (IOException e) { datos.put("parcial",true); }
        } else if (nombre.equals(".nvmrc") || nombre.equals(".node-version")) {
            version(r,"node",texto.trim());
        } else {
            r.put("herramienta",nombre.equals("pom.xml") ? "Maven" :
                nombre.startsWith("build.gradle") ? "Gradle" : "Java");
            if (nombre.equals(".java-version")) {
                version(r,"java",texto.trim().split("\\.")[0]);
            } else {
                Matcher m=JAVA.matcher(texto);
                if (m.find()) r.put("java",m.group(1));
            }
        }
    }

    private void version(ObjectNode r,String tipo,String valor) {
        if (valor.matches("[A-Za-z0-9.*^|+<>=~ /_-]{1,100}")) r.put(tipo,valor);
        else datos.put("parcial",true);
    }
}
