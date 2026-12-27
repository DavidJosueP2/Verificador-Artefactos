package ec.edu.uta.verificador.verificacion.interfaces;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

@Component
final class EspecificacionesControles {
    // Ordenar primero la versión vigente de cada control. Las versiones anteriores se conservan.
    private static final String[] ARCHIVOS = {
        "LOCAL-01-1.0.0.json", "LOCAL-02-1.0.0.json", "CV-B08.1-1.0.0.json", "CV-B07.1-1.0.0.json",
        "CV-B07.2-1.0.0.json", "CV-B04.1-1.0.0.json", "CV-B14.2-1.0.0.json", "CV-B15.3-1.0.0.json",
        "CV-B17.1-1.0.0.json", "CV-B17.2-1.0.0.json",
        "CV-B14.2-2.1.0.json",
        "CV-T01.2-1.0.0.json",
        "CV-B03.1-1.0.0.json",
        "CV-B03.2-1.0.0.json",
        "CV-B20.1-1.0.0.json",
        "CV-B10.2-1.0.0.json",
        "CV-B11.1-1.0.0.json",
        "CV-B18.1-1.0.0.json",
        "CV-B18.2-1.0.0.json",
        "CV-B12.2-1.0.0.json",
        "CV-B13.3-1.0.0.json",
        "CV-B21.2-1.0.0.json",
        "CV-B13.2-1.0.0.json",
        "CV-B06.2-1.0.0.json",
        "CV-B19.1-1.1.0.json", "CV-B19.1-1.0.0.json",
        "CV-B21.1-1.0.0.json",
        "CV-B04.2-1.0.0.json",
        "CV-B09.1-1.0.0.json",
        "LOCAL-02-1.1.0.json", "CV-B14.2-2.0.0.json", "CV-B15.3-1.1.0.json",
        "CV-B17.1-1.1.0.json", "CV-B17.2-1.1.0.json", "LOCAL-02-1.2.0.json"
    };
    private final Map<String, JsonNode> vigentes = new LinkedHashMap<>();
    private final Map<String, JsonNode> versiones = new LinkedHashMap<>();

    EspecificacionesControles(ObjectMapper json) throws IOException {
        for (String archivo : ARCHIVOS) {
            try (InputStream entrada = new ClassPathResource("controles/" + archivo).getInputStream()) {
                JsonNode ficha = json.readTree(entrada);
                String id = ficha.path("id").asText();
                versiones.put(id + "/" + ficha.path("version").asText(), ficha);
                vigentes.putIfAbsent(id, ficha);
            }
        }
    }

    JsonNode obtener(String id, String version) {
        return version == null ? vigentes.get(id) : versiones.get(id + "/" + version);
    }

    Set<String> ids() { return java.util.Collections.unmodifiableSet(vigentes.keySet()); }
}
