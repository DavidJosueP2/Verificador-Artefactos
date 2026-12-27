package ec.edu.uta.verificador.verificacion.infraestructura;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import ec.edu.uta.verificador.verificacion.dominio.ContextoConfianza;
import ec.edu.uta.verificador.verificacion.dominio.Informe;
import ec.edu.uta.verificador.verificacion.dominio.Resultado.Control;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Arrays;
import java.util.Set;

import static ec.edu.uta.verificador.verificacion.dominio.Resultado.Control.*;

@Component
class PerfilVerificacion {
    static final String VERSION = "eeasa-build-v1/1";
    static final String VERSION_INTERNA = "eeasa-build-v1/constructor-clave-interna/1";
    static final String VERSION_SPRING_ANGULAR = "eeasa-build-v1/spring-angular-clave-interna/1";
    final String identidad;
    final String emisor;
    final String constructor;
    final String tipo;
    final JsonNode parametros;
    final String huellaClave;
    final boolean springAngular;
    final String huellaRegistro;
    private final String version;
    private final Set<Control> controles;

    @Autowired
    PerfilVerificacion(ObjectMapper json,
            @Value("${verificador.confianza.identidad:}") String identidad,
            @Value("${verificador.confianza.emisor:}") String emisor,
            @Value("${verificador.confianza.constructor:}") String constructor,
            @Value("${verificador.confianza.tipo:}") String tipo,
            @Value("${verificador.confianza.parametros:}") String parametros) throws IOException {
        this(identidad, emisor, constructor, tipo, parametros.trim().isEmpty() ? null : json.readTree(parametros), null, false, null, null);
    }

    private PerfilVerificacion(String identidad, String emisor, String constructor, String tipo, JsonNode parametros,
                              String huellaClave, boolean springAngular, String huellaRegistro, String versionRegistrada) {
        this.huellaRegistro = huellaClave == null ? null : huellaRegistro;
        this.identidad = identidad.trim();
        this.emisor = emisor.trim();
        this.constructor = constructor.trim();
        this.tipo = tipo.trim();
        this.parametros = parametros;
        this.huellaClave = huellaClave;
        this.springAngular = springAngular && huellaClave != null;
        this.version = versionRegistrada == null ? versionHistorica() : versionRegistrada;
        this.controles = Informe.obligatorios(this.version);
        if (this.parametros != null && !this.parametros.isObject()) {
            throw new IllegalArgumentException("Los parámetros esperados tienen que ser un objeto JSON.");
        }
    }

    PerfilVerificacion para(ContextoConfianza contexto, ObjectMapper json) {
        if (contexto == null) return this;
        String versionRegistrada = contexto.versionPerfil;
        // Compatibilidad con contextos guardados antes de persistir explícitamente el perfil.
        if (versionRegistrada == null && contexto.mensajePublicado != null && contexto.huellaClave != null) {
            versionRegistrada = contexto.springAngular ? Informe.SPRING_V3 : Informe.INTERNO_V3;
        }
        return new PerfilVerificacion(contexto.identidad, contexto.emisor, contexto.constructor, contexto.tipo,
            json.valueToTree(contexto.parametros), contexto.huellaClave, contexto.springAngular, contexto.huellaRegistro,
            versionRegistrada);
    }

    boolean firmanteConfigurado() {
        return !identidad.isEmpty() && !emisor.isEmpty();
    }

    ObjectNode evidencia(ObjectMapper json) {
        ObjectNode datos = json.createObjectNode().put("version", version())
            .put("constructor", constructor).put("tipo", tipo);
        if (huellaRegistro != null) datos.put("sha256Registro", huellaRegistro);
        if (firmaInterna()) {
            datos.put("modoFirma", "cosign-clave-interna").put("sha256ClavePublica", huellaClave);
            if (springAngular) datos.put("perfilConstruccion", "spring-angular");
        } else {
            datos.put("modoFirma", "sigstore-keyless").put("identidad", identidad).put("emisor", emisor);
        }
        return datos.set("parametros", parametros);
    }

    boolean firmaInterna() {
        return huellaClave != null;
    }

    boolean exige(Control control) {
        return controles.contains(control);
    }

    boolean requiereRegistroConstruccion() {
        return Arrays.asList(ORIGEN, RESOLUCION, METADATOS, PRODUCTO, DISPONIBILIDAD,
            EMISION, PROCESO, DEPENDENCIAS, ACOMPANANTES, PERMANENCIA,
            CONTRATO_INICIO, VALORES_INTERNOS, AUTORIDAD_EMISION, TRANSPARENCIA_CAMPOS,
            PRODUCTOS_SECUNDARIOS, AUTORIA_CAMPOS, COMPLETITUD).stream().anyMatch(this::exige);
    }

    String version() {
        return version;
    }

    private String versionHistorica() {
        if (huellaRegistro != null) return springAngular ? Informe.SPRING_V2 : Informe.INTERNO_V2;
        if (springAngular) return VERSION_SPRING_ANGULAR;
        return firmaInterna() ? VERSION_INTERNA : VERSION;
    }
}
