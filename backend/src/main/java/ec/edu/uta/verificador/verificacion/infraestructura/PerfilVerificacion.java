package ec.edu.uta.verificador.verificacion.infraestructura;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import ec.edu.uta.verificador.verificacion.dominio.ContextoConfianza;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Component
class PerfilVerificacion {
    static final String VERSION = "eeasa-build-v1/1";
    final String identidad;
    final String emisor;
    final String constructor;
    final String tipo;
    final JsonNode parametros;

    @Autowired
    PerfilVerificacion(ObjectMapper json,
            @Value("${verificador.confianza.identidad:}") String identidad,
            @Value("${verificador.confianza.emisor:}") String emisor,
            @Value("${verificador.confianza.constructor:}") String constructor,
            @Value("${verificador.confianza.tipo:}") String tipo,
            @Value("${verificador.confianza.parametros:}") String parametros) throws IOException {
        this(identidad, emisor, constructor, tipo, parametros.trim().isEmpty() ? null : json.readTree(parametros));
    }

    private PerfilVerificacion(String identidad, String emisor, String constructor, String tipo, JsonNode parametros) {
        this.identidad = identidad.trim();
        this.emisor = emisor.trim();
        this.constructor = constructor.trim();
        this.tipo = tipo.trim();
        this.parametros = parametros;
        if (this.parametros != null && !this.parametros.isObject()) {
            throw new IllegalArgumentException("Los parámetros esperados tienen que ser un objeto JSON.");
        }
    }

    PerfilVerificacion para(ContextoConfianza contexto, ObjectMapper json) {
        if (contexto == null) return this;
        return new PerfilVerificacion(contexto.identidad, contexto.emisor, contexto.constructor, contexto.tipo,
            json.valueToTree(contexto.parametros));
    }

    boolean firmanteConfigurado() {
        return !identidad.isEmpty() && !emisor.isEmpty();
    }

    ObjectNode evidencia(ObjectMapper json) {
        return json.createObjectNode().put("version", VERSION).put("identidad", identidad)
            .put("emisor", emisor).put("constructor", constructor).put("tipo", tipo)
            .put("modoFirma", "sigstore-keyless")
            .set("parametros", parametros);
    }
}
