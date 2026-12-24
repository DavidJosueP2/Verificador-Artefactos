package ec.edu.uta.verificador.verificacion.infraestructura;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ComponentesSbom {
    private static final Pattern PURL = Pattern.compile("(?i)^pkg:([a-z0-9.+-]+)/([^?#]+?)(?:@([^/?#@]+))?([?#].*)?$");
    final List<Fila> filas = new ArrayList<>();

    static String huella(String texto) {
        try {
            return DiscoEvidencias.hex(MessageDigest.getInstance("SHA-256").digest(texto.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException error) { throw new IllegalStateException(error); }
    }

    static String normalizar(String purl) {
        Matcher m = PURL.matcher(purl.trim());
        if (!m.matches()) return "";
        String tipo = m.group(1).toLowerCase(Locale.ROOT);
        String nombre = m.group(2).replaceAll("(?i)%40", "@");
        if (tipo.equals("npm")) nombre = nombre.toLowerCase(Locale.ROOT);
        if (tipo.equals("pypi")) nombre = nombre.toLowerCase(Locale.ROOT).replaceAll("[_.-]+", "-");
        String sufijo = m.group(4) == null ? "" : m.group(4);
        if (sufijo.startsWith("?")) {
            String[] partes = sufijo.substring(1).split("#", 2);
            String[] atributos = partes[0].split("&");
            Arrays.sort(atributos);
            sufijo = "?" + String.join("&", atributos) + (partes.length > 1 ? "#" + partes[1] : "");
        }
        return "pkg:" + tipo + "/" + nombre + (m.group(3) == null ? "" : "@" + m.group(3)) + sufijo;
    }

    static final class Fila {
        final int ordinal;
        final String nombre, version, ecosistema, purl, familia, variante, ref;
        final Set<String> licencias = new TreeSet<>();
        final JsonNode datos;
        final boolean evaluable;
        String relacion = "No determinada";

        Fila(JsonNode componente, int indice, String sha) {
            ordinal = indice;
            datos = ((ObjectNode)componente).without("components");
            ref = datos.path("bom-ref").asText("").trim();
            String grupo = datos.path("group").asText("").trim();
            nombre = (grupo.isEmpty() ? "" : grupo + "/") + datos.path("name").asText("").trim();
            purl = normalizar(datos.path("purl").asText(""));
            Matcher m = PURL.matcher(purl);
            boolean disponible = m.matches();
            ecosistema = disponible ? m.group(1) : "Sin identificar";
            String declarada = datos.path("version").asText("").trim();
            String enPurl = disponible && m.group(3) != null ? m.group(3) : "";
            version = declarada.isEmpty() ? enPurl : declarada;
            evaluable = disponible && !version.isEmpty() && (enPurl.isEmpty() || version.equals(enPurl))
                && Arrays.asList("npm","maven","pypi","golang","gem","cargo","nuget","deb","rpm","apk","composer").contains(ecosistema);
            String identidad = disponible ? ecosistema + "/" + m.group(2) : sha + ":" + ordinal;
            familia = huella(identidad);
            SortedSet<String> origenes = new TreeSet<>();
            for (JsonNode h : datos.path("hashes")) origenes.add(h.path("alg").asText() + ":" + h.path("content").asText());
            for (JsonNode r : datos.path("externalReferences"))
                if ("distribution".equals(r.path("type").asText())) origenes.add(r.path("url").asText());
            variante = huella(Arrays.asList(familia, version, purl, origenes,
                version.isEmpty() ? sha + ":" + ordinal : "").toString());
            for (JsonNode l : datos.path("licenses")) {
                String valor = l.path("expression").asText(l.path("license").path("id")
                    .asText(l.path("license").path("name").asText("")));
                if (!valor.isEmpty()) licencias.add(valor);
            }
        }
    }

    ComponentesSbom(JsonNode bom, String sha) {
        if (!"CycloneDX".equals(bom.path("bomFormat").asText()) || !bom.hasNonNull("specVersion")
                || (bom.has("components") && !bom.path("components").isArray()))
            throw new IllegalArgumentException("Formato de SBOM inválido.");
        Deque<JsonNode> pila = new ArrayDeque<>();
        apilar(pila, bom.path("components"));
        Set<String> refs = new HashSet<>();
        while (!pila.isEmpty()) {
            JsonNode c = pila.pop();
            apilar(pila, c.path("components"));
            if (c.path("name").asText("").trim().isEmpty()) continue;
            Fila fila = new Fila(c, filas.size(), sha);
            filas.add(fila);
            if (!fila.ref.isEmpty()) refs.add(fila.ref);
        }
        Map<String,Set<String>> grafo = new HashMap<>();
        Set<String> entradas = new HashSet<>();
        for (JsonNode d : bom.path("dependencies")) {
            String ref = d.path("ref").asText("");
            for (JsonNode h : d.path("dependsOn")) {
                String hijo = h.asText("");
                if (ref.isEmpty() || hijo.isEmpty() || ref.equals(hijo)) continue;
                grafo.computeIfAbsent(ref, k -> new HashSet<>()).add(hijo);
                entradas.add(hijo);
            }
        }
        String raiz = bom.path("metadata").path("component").path("bom-ref").asText("");
        Set<String> origenes = new HashSet<>();
        if (grafo.containsKey(raiz)) origenes.add(raiz);
        else for (String ref : grafo.keySet()) if (refs.contains(ref) && !entradas.contains(ref)) origenes.add(ref);

        // Dos primeros saltos distintos bastan incluso en grafos con ciclos.
        Deque<String[]> cola = new ArrayDeque<>();
        Map<String,Set<String>> primeros = new HashMap<>();
        for (String origen : origenes) for (String hijo : grafo.get(origen)) cola.add(new String[]{hijo,hijo});
        while (!cola.isEmpty()) {
            String[] paso = cola.remove();
            if (origenes.contains(paso[0])) continue;
            Set<String> vistos = primeros.computeIfAbsent(paso[0], k -> new HashSet<>());
            if (vistos.size() >= 2 || !vistos.add(paso[1])) continue;
            for (String hijo : grafo.getOrDefault(paso[0], Collections.emptySet()))
                cola.add(new String[]{hijo,paso[1]});
        }
        for (Fila fila : filas) {
            Set<String> saltos = primeros.getOrDefault(fila.ref, Collections.emptySet());
            if (origenes.contains(fila.ref)) fila.relacion = "Origen del grafo";
            else if (saltos.contains(fila.ref)) fila.relacion = saltos.size() > 1 ? "Directa y transitiva" : "Directa";
            else if (!saltos.isEmpty()) fila.relacion = "Transitiva";
        }
    }

    private static void apilar(Deque<JsonNode> pila, JsonNode hijos) {
        if (hijos.isArray()) for (int i = hijos.size()-1; i >= 0; i--) pila.push(hijos.get(i));
    }
}
