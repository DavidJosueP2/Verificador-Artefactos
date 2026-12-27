package ec.edu.uta.verificador.verificacion.infraestructura;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.Iterator;
import java.util.Map;
import java.util.regex.Pattern;

/** Comprueba el subconjunto declarativo empleado por el contrato interno versionado. */
final class EsquemaProcedencia {
    private EsquemaProcedencia() {}

    static boolean coincide(JsonNode dato, JsonNode esquema, boolean exigirRequeridos) {
        if (dato.isMissingNode() || !esquema.isObject() || !tipo(dato, esquema.path("type"))) return false;
        if (esquema.has("const") && !dato.equals(esquema.get("const"))) return false;
        if (dato.isTextual()) {
            String texto = dato.asText();
            return texto.length() >= esquema.path("minLength").asInt(0)
                && (!esquema.has("pattern") || Pattern.compile(esquema.path("pattern").asText()).matcher(texto).find());
        }
        if (dato.isObject()) {
            if (dato.size() < esquema.path("minProperties").asInt(0)
                    || dato.size() > esquema.path("maxProperties").asInt(Integer.MAX_VALUE)) return false;
            if (exigirRequeridos) {
                for (JsonNode requerido : esquema.path("required")) {
                    if (!dato.has(requerido.asText())) return false;
                }
            }
            Iterator<Map.Entry<String, JsonNode>> campos = dato.fields();
            while (campos.hasNext()) {
                Map.Entry<String, JsonNode> campo = campos.next();
                JsonNode definicion = esquema.path("properties").path(campo.getKey());
                if (definicion.isMissingNode()) {
                    if (!esquema.path("additionalProperties").asBoolean(true)) return false;
                } else if (!coincide(campo.getValue(), definicion, exigirRequeridos)) {
                    return false;
                }
            }
        } else if (dato.isArray()) {
            if (dato.size() < esquema.path("minItems").asInt(0)
                    || dato.size() > esquema.path("maxItems").asInt(Integer.MAX_VALUE)) return false;
            for (JsonNode item : dato) {
                if (!coincide(item, esquema.path("items"), exigirRequeridos)) return false;
            }
        }
        return true;
    }

    private static boolean tipo(JsonNode dato, JsonNode tipos) {
        if (tipos.isArray()) {
            for (JsonNode t : tipos) if (tipo(dato, t)) return true;
            return false;
        }
        switch (tipos.asText()) {
            case "object": return dato.isObject();
            case "array": return dato.isArray();
            case "string": return dato.isTextual();
            case "null": return dato.isNull();
            default: return false;
        }
    }
}
