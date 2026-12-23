package ec.edu.uta.verificador.verificacion.infraestructura;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import ec.edu.uta.verificador.github.dominio.Construccion;

import java.io.IOException;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class AutorizacionConstructor {
    public long repositorio;
    public String perfil;
    public List<String> referencias;
    public String comando;
    public List<String> salidas;

    static Map<Long, AutorizacionConstructor> cargar(ObjectMapper json, String archivo) throws IOException {
        if (archivo.trim().isEmpty()) return Collections.emptyMap();
        List<AutorizacionConstructor> configuraciones = json.readerFor(new TypeReference<List<AutorizacionConstructor>>() {})
            .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .readValue(Paths.get(archivo).toFile());
        if (configuraciones == null || configuraciones.isEmpty()) {
            throw new IllegalArgumentException("El archivo de autorizaciones debe contener al menos un repositorio.");
        }
        Map<Long, AutorizacionConstructor> porRepo = new LinkedHashMap<>();
        for (AutorizacionConstructor regla : configuraciones) {
            if (regla == null || !regla.valida() || porRepo.putIfAbsent(regla.repositorio, regla) != null) {
                throw new IllegalArgumentException("Autorización de constructor inválida o repositorio repetido.");
            }
        }
        return Collections.unmodifiableMap(porRepo);
    }

    boolean springAngular() {
        return "spring-angular".equals(perfil);
    }

    String salidasEsperadas() {
        return String.join("\n", salidas);
    }

    boolean permite(Construccion c) {
        return comando.equals(c.comando) && salidasEsperadas().equals(c.salidas)
            && referencias.stream().anyMatch(ref -> ref.endsWith("/*")
                ? c.referencia.startsWith(ref.substring(0, ref.length() - 1))
                : c.referencia.equals(ref));
    }

    private boolean valida() {
        return repositorio > 0 && (springAngular() || "npm".equals(perfil))
            && comando != null && !comando.trim().isEmpty() && comando.length() <= 2000
            && salidas != null && !salidas.isEmpty()
            && salidas.stream().allMatch(ruta -> ruta != null && !ruta.trim().isEmpty() && ruta.indexOf('\n') < 0 && ruta.indexOf('\r') < 0)
            && referencias != null && !referencias.isEmpty()
            && referencias.stream().allMatch(ref -> ref != null && ref.matches("refs/heads/[a-zA-Z0-9._-]+(?:/[a-zA-Z0-9._-]+)*(?:/\\*)?"));
    }
}
