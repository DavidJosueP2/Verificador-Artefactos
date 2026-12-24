package ec.edu.uta.verificador.verificacion.infraestructura;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.util.*;

final class AvisosGrype {
    static final List<String> NIVELES = Arrays.asList("unknown","negligible","low","medium","high","critical");
    final Map<String,Hallazgo> hallazgos = new LinkedHashMap<>();
    int omitidos;

    static class Hallazgo {
        final int ordinal;
        final String aviso;
        final ArrayNode datos = JsonNodeFactory.instance.arrayNode();
        boolean corregible;
        int nivel;
        Hallazgo(int ordinal, String aviso) { this.ordinal = ordinal; this.aviso = aviso; }
        void agregar(JsonNode match) {
            JsonNode v = match.path("vulnerability");
            nivel = Math.max(nivel, NIVELES.indexOf(v.path("severity").asText("").toLowerCase(Locale.ROOT)));
            corregible |= v.path("fix").path("versions").size() > 0;
            datos.add(match);
        }
    }

    // Sólo se unen alias que el proveedor relacionó expresamente, nunca por título.
    private final Map<String,String> padres = new HashMap<>();
    private String raiz(String id) {
        String clave = id;
        while (padres.containsKey(clave)) clave = padres.get(clave);
        if (!id.equals(clave)) padres.put(id, clave);
        return clave;
    }

    AvisosGrype(JsonNode informe, List<ComponentesSbom.Fila> filas) {
        if (!informe.path("matches").isArray()) throw new IllegalArgumentException("Informe incompleto.");
        Map<String,List<ComponentesSbom.Fila>> porPaquete = new HashMap<>();
        for (ComponentesSbom.Fila f : filas) if (f.evaluable)
            porPaquete.computeIfAbsent(f.purl, k -> new ArrayList<>()).add(f);
        for (JsonNode match : informe.path("matches")) {
            String id = match.path("vulnerability").path("id").asText("");
            if (id.isEmpty()) continue;
            for (JsonNode relacionado : match.path("relatedVulnerabilities")) {
                String otro = relacionado.path("id").asText("");
                if (otro.isEmpty()) continue;
                String a = raiz(id), b = raiz(otro);
                if (!a.equals(b)) {
                    boolean primero = a.startsWith("CVE-") != b.startsWith("CVE-") ?
                        a.startsWith("CVE-") : a.compareTo(b) < 0;
                    padres.put(primero ? b : a, primero ? a : b);
                }
            }
        }
        for (JsonNode match : informe.path("matches")) {
            JsonNode artefacto = match.path("artifact");
            String id = raiz(match.path("vulnerability").path("id").asText(""));
            String purl = ComponentesSbom.normalizar(artefacto.path("purl").asText(""));
            boolean asignado = false;
            List<ComponentesSbom.Fila> candidatas = porPaquete.getOrDefault(purl, Collections.emptyList());
            boolean ambiguo = candidatas.stream().map(f -> f.variante).distinct().limit(2).count() > 1;
            for (ComponentesSbom.Fila f : candidatas) {
                if (id.isEmpty() || !f.version.equals(artefacto.path("version").asText())) continue;
                if (ambiguo && (f.ref.isEmpty() || !f.ref.equals(artefacto.path("id").asText()))) continue;
                hallazgos.computeIfAbsent(f.ordinal + ":" + id, k -> new Hallazgo(f.ordinal, id)).agregar(match);
                asignado = true;
            }
            if (!asignado) omitidos++;
        }
    }
}
