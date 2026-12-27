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
    public final String huellaClave;
    public final boolean springAngular;
    public final String huellaRegistro;
    public final String productoPublicado;
    public final String mensajePublicado;
    public final String versionPerfil;

    public ContextoConfianza(String identidad, String emisor, String constructor, String tipo, Map<String, String> parametros) {
        this(identidad, emisor, constructor, tipo, parametros, null);
    }

    public ContextoConfianza(String identidad, String emisor, String constructor, String tipo,
                             Map<String, String> parametros, String huellaClave) {
        this(identidad, emisor, constructor, tipo, parametros, huellaClave, false);
    }

    public ContextoConfianza(String identidad, String emisor, String constructor, String tipo,
                             Map<String, String> parametros, String huellaClave, boolean springAngular) {
        this(identidad, emisor, constructor, tipo, parametros, huellaClave, springAngular, null, null, null, null);
    }

    public ContextoConfianza conRegistro(String huella) {
        return new ContextoConfianza(identidad, emisor, constructor, tipo, parametros, huellaClave, springAngular, huella, null, null, null);
    }

    public ContextoConfianza conPublicacion(RegistroConstruccion registro, String huella) {
        return conPublicacion(registro, huella, Informe.perfilInternoVigente(springAngular));
    }

    public ContextoConfianza conPublicacion(RegistroConstruccion registro, String huella, String version) {
        return new ContextoConfianza(identidad, emisor, constructor, tipo, parametros, huellaClave, springAngular,
            huella, registro.sha256Producto, registro.sha256Procedencia, version);
    }

    @JsonCreator
    public ContextoConfianza(@JsonProperty("identidad") String identidad, @JsonProperty("emisor") String emisor,
                             @JsonProperty("constructor") String constructor, @JsonProperty("tipo") String tipo,
                             @JsonProperty("parametros") Map<String, String> parametros,
                             @JsonProperty("huellaClave") String huellaClave,
                             @JsonProperty("springAngular") boolean springAngular,
                             @JsonProperty("huellaRegistro") String huellaRegistro,
                             @JsonProperty("productoPublicado") String productoPublicado,
                             @JsonProperty("mensajePublicado") String mensajePublicado,
                             @JsonProperty("versionPerfil") String versionPerfil) {
        this.versionPerfil = versionPerfil;
        this.productoPublicado = productoPublicado;
        this.mensajePublicado = mensajePublicado;
        this.huellaRegistro = huellaRegistro;
        this.identidad = identidad;
        this.emisor = emisor;
        this.constructor = constructor;
        this.tipo = tipo;
        this.parametros = Collections.unmodifiableMap(new LinkedHashMap<>(parametros));
        this.huellaClave = huellaClave;
        this.springAngular = springAngular;
    }

    public static ContextoConfianza preliminar() {
        return new ContextoConfianza("", "", "", "", Collections.emptyMap());
    }
}
