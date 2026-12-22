package ec.edu.uta.verificador.verificacion.dominio;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Expectativas calculadas por el adaptador de CI. La API de carga nunca las recibe. */
public final class ContextoConfianza {
    public final String identidad;
    public final String emisor;
    public final String constructor;
    public final String tipo;
    public final Map<String, String> parametros;

    @JsonCreator
    public ContextoConfianza(@JsonProperty("identidad") String identidad, @JsonProperty("emisor") String emisor,
                             @JsonProperty("constructor") String constructor, @JsonProperty("tipo") String tipo,
                             @JsonProperty("parametros") Map<String, String> parametros) {
        this.identidad = identidad;
        this.emisor = emisor;
        this.constructor = constructor;
        this.tipo = tipo;
        this.parametros = Collections.unmodifiableMap(new LinkedHashMap<>(parametros));
    }

    public static ContextoConfianza preliminar() {
        return new ContextoConfianza("", "", "", "", Collections.emptyMap());
    }
}
