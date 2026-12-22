package ec.edu.uta.verificador.verificacion.infraestructura;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.node.MissingNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import ec.edu.uta.verificador.verificacion.aplicacion.EvaluadorEntrega;
import ec.edu.uta.verificador.verificacion.aplicacion.EvaluacionInterrumpida;
import ec.edu.uta.verificador.verificacion.dominio.Entrega;
import ec.edu.uta.verificador.verificacion.dominio.EvaluacionControl;
import ec.edu.uta.verificador.verificacion.dominio.Informe;
import ec.edu.uta.verificador.verificacion.dominio.Resultado;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import java.util.Collections;

import static ec.edu.uta.verificador.verificacion.dominio.Resultado.Control.*;
import static ec.edu.uta.verificador.verificacion.dominio.Resultado.Estado.*;
import static ec.edu.uta.verificador.verificacion.infraestructura.DiscoEvidencias.*;

@Component
class EvaluadorSlsa implements EvaluadorEntrega {
    private static final Logger LOG = LoggerFactory.getLogger(EvaluadorSlsa.class);
    private static final String BUILD_V1 = "https://slsa.dev/provenance/v1";
    private static final String STATEMENT_V1 = "https://in-toto.io/Statement/v1";
    private final DiscoEvidencias disco;
    private final ProcesosVerificacion procesos;
    private final PerfilVerificacion perfil;
    private final ObjectMapper json;
    private final ObjectReader lectura;
    private final String syft;
    private final String cosign;
    private final String opa;

    EvaluadorSlsa(DiscoEvidencias disco, ProcesosVerificacion procesos, PerfilVerificacion perfil, ObjectMapper json,
                 @Value("${verificador.herramientas.syft:syft}") String syft,
                 @Value("${verificador.herramientas.cosign:cosign}") String cosign,
                 @Value("${verificador.herramientas.opa:opa}") String opa) {
        this.disco = disco;
        this.procesos = procesos;
        this.perfil = perfil;
        this.json = json;
        this.lectura = json.reader().with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
        this.syft = syft;
        this.cosign = cosign;
        this.opa = opa;
    }

    @Override
    public Informe evaluar(Entrega entrega) throws IOException {
        UUID id = entrega.id;
        Path carpeta = disco.carpeta(id);
        Path producto = disco.producto(entrega);
        PerfilVerificacion confianza = perfil.para(disco.contexto(id), json);
        String huella = DiscoEvidencias.sha256(producto);
        Path temporal = Files.createTempDirectory(carpeta, "evaluacion-");
        List<Resultado> resultados = new ArrayList<>();
        Map<String, String> evidencias = new LinkedHashMap<>();
        EvaluacionControl contenedor = null;
        try {
            json.writeValue(carpeta.resolve(PERFIL).toFile(), confianza.evidencia(json));
            try (InputStream rego = new ClassPathResource("slsa/verificacion.rego").getInputStream()) {
                Files.copy(rego, carpeta.resolve(REGLAS), StandardCopyOption.REPLACE_EXISTING);
            }

            Path expansion = entrega.tipo == Entrega.Tipo.ZIP ? temporal.resolve("contenido") : null;
            contenedor = EvaluarContenedor.evaluar(entrega, huella, producto, expansion,
                carpeta.resolve(ARCHIVO_INVENTARIO), json);
            resultados.add(new Resultado(ENVASE, contenedor.estado, contenedor.detalle));
            if (contenedor.estado == ACREDITADO) catalogar(id, producto, expansion, carpeta, temporal, resultados);
            else resultados.add(new Resultado(INVENTARIO, NO_APLICA, "El contenedor no se admitió para catalogación."));
            Path entrada = carpeta.resolve(PROCEDENCIA);
            JsonNode declaracion = leerDeclaracion(entrada, resultados);
            JsonNode predicado = declaracion.path("predicate");
            JsonNode definicion = predicado.path("buildDefinition");
            JsonNode builder = predicado.path("runDetails").path("builder");
            boolean tipoValido = BUILD_V1.equals(declaracion.path("predicateType").asText());
            boolean estructuraValida = tipoValido && estructura(declaracion, definicion, builder);
            if (tipoValido) {
                resultados.add(juicio(ESTRUCTURA, estructuraValida, "Statement v1 y objetos del predicado Build presentes.",
                    "La declaración no cumple los campos estructurales comprobados de Build v1."));
            } else {
                resultados.add(new Resultado(ESTRUCTURA, NO_APLICA, "Se requiere un predicado Build v1 interpretable."));
            }

            boolean idValido = builder.isObject() && uri(builder.path("id"));
            resultados.add(tipoValido && builder.isObject()
                ? juicio(IDENTIDAD_CONSTRUCTOR, idValido, "builder.id identifica explícitamente al constructor.",
                    "Falta builder.id o su valor no es una URI.")
                : new Resultado(IDENTIDAD_CONSTRUCTOR, NO_APLICA, "No hay un objeto builder de Build v1 interpretable."));
            resultados.add(estructuraValida ? cotejarSalida(declaracion.path("subject"), entrega.nombre, huella)
                : new Resultado(HUELLA, INDETERMINADO, "No hay sujetos de una declaración Build v1 interpretable."));

            Resultado firma = autenticar(entrada, carpeta.resolve(ARCHIVO_FIRMA), temporal, confianza);
            resultados.add(firma);
            evaluarPolitica(carpeta, temporal, definicion, builder.path("id").asText(),
                firma.estado == ACREDITADO && estructuraValida, resultados, confianza);
            for (String evidencia : Arrays.asList(ARCHIVO_INVENTARIO, SBOM, PROCEDENCIA, ARCHIVO_FIRMA, PERFIL, REGLAS, POLITICA)) {
                Path ruta = carpeta.resolve(evidencia);
                if (Files.isRegularFile(ruta)) evidencias.put(evidencia, DiscoEvidencias.sha256(ruta));
            }
            return new Informe(PerfilVerificacion.VERSION, huella, resultados, evidencias, Collections.singletonList(contenedor));
        } catch (IOException | RuntimeException error) {
            if (contenedor != null) throw new EvaluacionInterrumpida(error, contenedor);
            throw error;
        } finally {
            try (Stream<Path> rutas = Files.walk(temporal)) {
                Iterator<Path> hojas = rutas.sorted(Comparator.reverseOrder()).iterator();
                while (hojas.hasNext()) Files.deleteIfExists(hojas.next());
            } catch (IOException error) {
                LOG.warn("No se pudo retirar la carpeta temporal de la revisión {}", id, error);
            }
        }
    }

    private void catalogar(UUID id, Path producto, Path expansion, Path carpeta, Path temporal, List<Resultado> resultados) {
        Path salida = temporal.resolve(SBOM);
        try {
            String insumo = expansion == null ? "file:" + producto : "dir:" + expansion;
            int codigo = procesos.ejecutar(Arrays.asList(syft, "scan", insumo, "-o", "cyclonedx-json"),
                salida, temporal.resolve("syft.log"), 150);
            if (codigo != 0 || !"CycloneDX".equals(leerJson(salida).path("bomFormat").asText())) {
                resultados.add(new Resultado(INVENTARIO, ERROR, "Syft no produjo un SBOM CycloneDX legible."));
                return;
            }
            Files.move(salida, carpeta.resolve(SBOM), StandardCopyOption.REPLACE_EXISTING);
            resultados.add(new Resultado(INVENTARIO, ACREDITADO,
                "Syft produjo un inventario CycloneDX para el material escaneado. La cobertura de dependencias no se presume exhaustiva."));
        } catch (IOException e) {
            LOG.warn("Fallo del adaptador Syft para {}", id, e);
            resultados.add(new Resultado(INVENTARIO, ERROR, "No fue posible ejecutar Syft o conservar el SBOM."));
        }
    }

    private JsonNode leerJson(Path ruta) throws IOException {
        try (InputStream datos = Files.newInputStream(ruta)) {
            return lectura.readTree(datos);
        }
    }

    private JsonNode leerDeclaracion(Path entrada, List<Resultado> resultados) throws IOException {
        if (!Files.isRegularFile(entrada)) {
            resultados.add(new Resultado(TIPO, INDETERMINADO, "Falta la declaración de procedencia."));
            return MissingNode.getInstance();
        }
        try {
            limitarProfundidad(entrada);
            JsonNode declaracion = leerJson(entrada);
            resultados.add(juicio(TIPO, BUILD_V1.equals(declaracion.path("predicateType").asText()),
                "predicateType coincide con el literal de SLSA Build v1.", "predicateType falta o corresponde a otro contrato."));
            return declaracion;
        } catch (JsonProcessingException error) {
            resultados.add(new Resultado(TIPO, REFUTADO, "La declaración no es un JSON inequívoco."));
            return MissingNode.getInstance();
        }
    }

    private void limitarProfundidad(Path entrada) throws IOException {
        try (JsonParser parser = json.getFactory().createParser(entrada.toFile())) {
            int profundidad = 0;
            JsonToken token;
            while ((token = parser.nextToken()) != null) {
                if (token.isStructStart() && ++profundidad > 128) {
                    throw new com.fasterxml.jackson.core.JsonParseException(parser, "Demasiados niveles de JSON.");
                }
                if (token.isStructEnd()) profundidad--;
            }
        }
    }

    private static boolean estructura(JsonNode declaracion, JsonNode definicion, JsonNode builder) {
        JsonNode sujetos = declaracion.path("subject");
        if (!STATEMENT_V1.equals(declaracion.path("_type").asText()) || !sujetos.isArray() || sujetos.isEmpty()
                || !definicion.isObject() || !uri(definicion.path("buildType"))
                || !definicion.path("externalParameters").isObject() || !builder.isObject()) return false;
        for (JsonNode sujeto : sujetos) {
            if (!sujeto.isObject() || !sujeto.path("digest").isObject() || sujeto.path("digest").isEmpty()) return false;
        }
        return true;
    }

    private static boolean uri(JsonNode texto) {
        if (!texto.isTextual()) return false;
        try {
            return URI.create(texto.textValue()).isAbsolute();
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private static Resultado cotejarSalida(JsonNode sujetos, String nombre, String huella) {
        String declarado = "";
        int coincidencias = 0;
        for (JsonNode sujeto : sujetos) {
            if (nombre.equals(sujeto.path("name").asText())) {
                coincidencias++;
                declarado = sujeto.path("digest").path("sha256").asText();
            }
        }
        return juicio(HUELLA, coincidencias == 1 && huella.equalsIgnoreCase(declarado),
            "El sujeto nombrado es único y su SHA-256 coincide con el archivo observado.",
            "El sujeto falta, es ambiguo o su SHA-256 difiere del archivo.");
    }

    private Resultado autenticar(Path entrada, Path bundle, Path temporal, PerfilVerificacion perfil) {
        if (!Files.isRegularFile(entrada) || !Files.isRegularFile(bundle)) {
            return new Resultado(FIRMA, INDETERMINADO, "Se necesitan la declaración original y su bundle Sigstore.");
        }
        if (!perfil.firmanteConfigurado()) {
            return new Resultado(FIRMA, INDETERMINADO, "El operador debe configurar la identidad exacta y el emisor OIDC esperados.");
        }
        try {
            int codigo = procesos.ejecutar(Arrays.asList(cosign, "verify-blob", "--new-bundle-format=true",
                "--bundle", bundle.toString(), "--certificate-identity", perfil.identidad,
                "--certificate-oidc-issuer", perfil.emisor, entrada.toString()),
                temporal.resolve("cosign.salida"), temporal.resolve("cosign.log"), 90);
            if (codigo == 0) {
                return new Resultado(FIRMA, ACREDITADO, "Cosign autenticó los bytes de la declaración con el firmante y emisor esperados.");
            }
            return new Resultado(FIRMA, INDETERMINADO,
                "Cosign no acreditó la firma o la identidad. El mismo código de salida puede indicar un fallo de acceso a servicios Sigstore.");
        } catch (IOException e) {
            LOG.warn("Fallo del adaptador Cosign", e);
            return new Resultado(FIRMA, ERROR, "Cosign no se pudo ejecutar en la ventana configurada.");
        }
    }

    private void evaluarPolitica(Path carpeta, Path temporal, JsonNode definicion, String constructor,
                                 boolean autenticada, List<Resultado> resultados, PerfilVerificacion perfil) {
        Resultado.Control[] controles = { PAREJA, INVOCACION, PARAMETROS };
        String[] claves = { "pareja", "invocacion", "imprevistos" };
        if (!autenticada) {
            for (Resultado.Control control : controles)
                resultados.add(new Resultado(control, INDETERMINADO, "Se requiere procedencia Build v1 autenticada."));
            return;
        }

        Path entradaOpa = temporal.resolve("entrada-opa.json");
        Path salida = temporal.resolve("salida-opa.json");
        ObjectNode entrada = json.createObjectNode().put("autenticada", true)
            .put("constructor", constructor).put("constructor_esperado", perfil.constructor)
            .put("tipo", definicion.path("buildType").asText()).put("tipo_esperado", perfil.tipo);
        entrada.set("parametros", definicion.path("externalParameters"));
        entrada.set("parametros_esperados", perfil.parametros);
        try {
            json.writeValue(entradaOpa.toFile(), entrada);
            int codigo = procesos.ejecutar(Arrays.asList(opa, "eval", "--strict", "--fail", "--format=json",
                "--data", carpeta.resolve(REGLAS).toString(), "--input", entradaOpa.toString(), "data.eeasa.verificacion.decision"),
                salida, temporal.resolve("opa.log"), 30);
            if (codigo != 0) throw new IOException("OPA no produjo un veredicto.");
            JsonNode decision = leerJson(salida).path("result").path(0).path("expressions").path(0).path("value");
            List<Resultado> evaluados = new ArrayList<>();
            for (int i = 0; i < controles.length; i++) {
                Resultado.Estado estado = Resultado.Estado.valueOf(decision.path(claves[i]).asText());
                evaluados.add(new Resultado(controles[i], estado, detallePolitica(controles[i], estado)));
            }
            ObjectNode evidencia = json.createObjectNode();
            evidencia.set("entrada", entrada);
            evidencia.set("decision", decision);
            json.writeValue(carpeta.resolve(POLITICA).toFile(), evidencia);
            resultados.addAll(evaluados);
        } catch (IOException | IllegalArgumentException e) {
            LOG.warn("Fallo del adaptador OPA", e);
            for (Resultado.Control control : controles)
                resultados.add(new Resultado(control, ERROR, "No fue posible evaluar la política con OPA."));
        }
    }

    private static String detallePolitica(Resultado.Control control, Resultado.Estado estado) {
        if (estado == INDETERMINADO) return "Falta una expectativa configurada por el operador para esta condición.";
        if (control == PAREJA) return estado == ACREDITADO
            ? "La identidad autenticada y builder.id coinciden con la pareja del perfil."
            : "El constructor declarado no está autorizado para la identidad autenticada.";
        if (control == INVOCACION) return estado == ACREDITADO
            ? "Coinciden buildType y los valores esperados. Las claves adicionales se evalúan aparte."
            : "El tipo, algún valor esperado o la presencia de un parámetro difieren de la política.";
        return estado == ACREDITADO ? "El objeto no contiene claves adicionales." : "La invocación tiene claves imprevistas.";
    }

    private static Resultado juicio(Resultado.Control c, boolean valido, String favorable, String desfavorable) {
        return new Resultado(c, valido ? ACREDITADO : REFUTADO, valido ? favorable : desfavorable);
    }
}
