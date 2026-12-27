package ec.edu.uta.verificador.verificacion.infraestructura;

import ec.edu.uta.verificador.github.aplicacion.RepositorioConstrucciones;
import ec.edu.uta.verificador.verificacion.dominio.RegistroConstruccion;
import com.fasterxml.jackson.core.JsonParser;
import ec.edu.uta.verificador.verificacion.aplicacion.RepositorioRevisiones;
import ec.edu.uta.verificador.autorizaciones.PoliticasFirma;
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
import ec.edu.uta.verificador.verificacion.dominio.VerificacionControl.Estado;
import ec.edu.uta.verificador.verificacion.infraestructura.RegistroEvaluaciones.Medicion;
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
import java.security.GeneralSecurityException;
import java.security.PublicKey;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static ec.edu.uta.verificador.verificacion.dominio.Resultado.Control.*;
import static ec.edu.uta.verificador.verificacion.dominio.Resultado.Estado.*;
import static ec.edu.uta.verificador.verificacion.infraestructura.DiscoEvidencias.*;
import static ec.edu.uta.verificador.github.aplicacion.FirmaDeConstruccion.*;

@Component
class EvaluadorSlsa implements EvaluadorEntrega {
    private final PoliticasFirma politicas;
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
    private final RepositorioConstrucciones construcciones;
    private final RepositorioRevisiones revisiones;

    EvaluadorSlsa(DiscoEvidencias disco, ProcesosVerificacion procesos, PerfilVerificacion perfil, ObjectMapper json,
                 @Value("${verificador.herramientas.syft:syft}") String syft,
                 @Value("${verificador.herramientas.cosign:cosign}") String cosign,
                 @Value("${verificador.herramientas.opa:opa}") String opa,
                 RepositorioConstrucciones construcciones, PoliticasFirma politicas, RepositorioRevisiones revisiones) {
        this.revisiones = revisiones;
        this.politicas = politicas;
        this.construcciones = construcciones;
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
    public Informe evaluar(Entrega entrega, Progreso progreso) throws IOException {
        UUID id = entrega.id;
        Path carpeta = disco.carpeta(id);
        Path producto = disco.producto(entrega);
        PerfilVerificacion confianza = perfil.para(disco.contexto(id), json);
        int total = Informe.obligatorios(confianza.version()).size();
        progreso.informar(ENVASE.id, 0, total);
        String huella = DiscoEvidencias.sha256(producto);
        Path temporal = Files.createTempDirectory(carpeta, "evaluacion-");
        List<Resultado> resultados = new ArrayList<>();
        Map<String, String> evidencias = new LinkedHashMap<>();
        RegistroEvaluaciones registro = new RegistroEvaluaciones(entrega, huella,
            (actual, evaluados) -> progreso.informar(actual, evaluados, total));
        try {
            json.writeValue(carpeta.resolve(PERFIL).toFile(), confianza.evidencia(json));
            try (InputStream rego = new ClassPathResource("slsa/verificacion.rego").getInputStream()) {
                Files.copy(rego, carpeta.resolve(REGLAS), StandardCopyOption.REPLACE_EXISTING);
            }

            Path expansion = entrega.tipo == Entrega.Tipo.ZIP ? temporal.resolve("contenido") : null;
            EvaluacionControl contenedor = EvaluarContenedor.evaluar(entrega, huella, producto, expansion,
                carpeta.resolve(ARCHIVO_INVENTARIO), json);
            registro.evaluaciones.add(contenedor);
            resultados.add(new Resultado(ENVASE, contenedor.estado, contenedor.detalle));
            Path entrada = carpeta.resolve(PROCEDENCIA);
            JsonNode declaracion = leerDeclaracion(entrada, resultados, registro.medir(TIPO, 3));
            JsonNode predicado = declaracion.path("predicate");
            boolean conWorkspace = confianza.firmaInterna() || Files.isRegularFile(carpeta.resolve(SBOM_WORKSPACE));
            int pasosInventario = confianza.springAngular ? 8 : conWorkspace ? 6 : 4;
            String versionInventario = confianza.springAngular ? "1.2.0" : conWorkspace ? "1.1.0" : "1.0.0";
            resultados.add(1, catalogar(id, producto, expansion, carpeta, temporal, contenedor.estado == ACREDITADO,
                conWorkspace, confianza.springAngular, predicado.path("runDetails").path("byproducts"),
                registro.medir(INVENTARIO, pasosInventario, versionInventario)));
            JsonNode definicion = predicado.path("buildDefinition");
            JsonNode builder = predicado.path("runDetails").path("builder");
            boolean tipoValido = BUILD_V1.equals(declaracion.path("predicateType").asText());
            Resultado forma = evaluarEstructura(declaracion, definicion, builder, tipoValido, registro.medir(ESTRUCTURA, 8));
            resultados.add(forma);
            boolean estructuraValida = forma.estado == ACREDITADO;
            resultados.add(identificarConstructor(builder, tipoValido, registro.medir(IDENTIDAD_CONSTRUCTOR, 2)));
            resultados.add(cotejarSalida(declaracion.path("subject"), entrega.nombre, huella, estructuraValida,
                registro.medir(HUELLA, 3)));

            Resultado firma = confianza.firmaInterna()
                ? autenticarClaveInterna(entrada, carpeta, temporal, confianza,
                    registro.medir(FIRMA, 3, confianza.huellaRegistro == null ? "2.0.0" : "2.1.0"))
                : autenticar(entrada, carpeta.resolve(ARCHIVO_FIRMA), temporal, confianza, registro.medir(FIRMA, 3));
            resultados.add(firma);
            evaluarPolitica(carpeta, temporal, definicion, builder.path("id").asText(),
                firma.estado == ACREDITADO && estructuraValida, resultados, confianza, registro);
            for (String evidencia : Arrays.asList(ARCHIVO_INVENTARIO, SBOM, SBOM_WORKSPACE, PROCEDENCIA,
                    ARCHIVO_FIRMA, FIRMA_INTERNA, CLAVE_PUBLICA, AUTORIZACION, PERFIL, REGLAS, POLITICA)) {
                Path ruta = carpeta.resolve(evidencia);
                if (Files.isRegularFile(ruta)) evidencias.put(evidencia, DiscoEvidencias.sha256(ruta));
            }
            if (confianza.requiereRegistroConstruccion()) {
                EvaluarConstruccion construccion = new EvaluarConstruccion(disco, construcciones, json, registro, entrega, confianza);
                construccion.evaluar(declaracion, huella, resultados, evidencias);
                new EvaluarProcedencia(disco, revisiones, json, registro, entrega, confianza)
                    .evaluar(construccion, declaracion, huella, resultados, evidencias);
                new EvaluarContratoConstruccion(disco, json, registro, entrega, confianza)
                    .evaluar(construccion, declaracion, resultados, evidencias);
            }
            progreso.informar(null, registro.evaluaciones.size(), total);
            return new Informe(confianza.version(), huella, resultados, evidencias, registro.evaluaciones);
        } catch (EvaluacionInterrumpida error) {
            registro.evaluaciones.addAll(error.evaluaciones());
            throw new EvaluacionInterrumpida(error, registro.evaluaciones);
        } catch (IOException | RuntimeException error) {
            if (!registro.evaluaciones.isEmpty()) throw new EvaluacionInterrumpida(error, registro.evaluaciones);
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

    private Resultado catalogar(UUID id, Path producto, Path expansion, Path carpeta, Path temporal,
                               boolean admitido, boolean conWorkspace, boolean springAngular, JsonNode subproductos, Medicion medida) {
        medida.paso(1, admitido ? Estado.ACREDITADA : Estado.NO_APLICA,
            admitido ? "LOCAL-01 acreditó el contenedor." : "LOCAL-01 no admitió el contenedor.", null, ARCHIVO_INVENTARIO);
        if (!admitido) return medida.terminar(NO_APLICA, "El contenedor no se admitió para catalogación.");
        Path salida = temporal.resolve(SBOM);
        int fase = 2;
        try {
            String insumo = expansion == null ? "file:" + producto : "dir:" + expansion;
            int codigo = procesos.ejecutar(Arrays.asList(syft, "scan", insumo, "-o", "cyclonedx-json"),
                salida, temporal.resolve("syft.log"), 150);
            if (codigo != 0) {
                medida.paso(2, Estado.ERROR, "Syft terminó con código " + codigo + ".", "SYFT_SALIDA", null);
                return medida.terminar(ERROR, "Syft no produjo un SBOM CycloneDX legible.");
            }
            medida.paso(2, Estado.ACREDITADA, "Syft terminó con código 0.", null, null);
            fase = 3;
            JsonNode bom = leerJson(salida);
            if (!"CycloneDX".equals(bom.path("bomFormat").asText())) {
                medida.paso(3, Estado.ERROR, "La salida no declara bomFormat = CycloneDX.", "FORMATO_SBOM", null);
                return medida.terminar(ERROR, "Syft no produjo un SBOM CycloneDX legible.");
            }
            medida.paso(3, Estado.ACREDITADA, "La salida es JSON y declara bomFormat = CycloneDX.", null, SBOM);
            fase = 4;
            Files.move(salida, carpeta.resolve(SBOM), StandardCopyOption.REPLACE_EXISTING);
            medida.paso(4, Estado.ACREDITADA, "Se publicó el fichero sbom.cdx.json.", null, SBOM);
            if (conWorkspace) return cotejarSbomWorkspace(carpeta.resolve(SBOM_WORKSPACE), subproductos,
                bom.path("components"), springAngular, medida);
            return medida.terminar(ACREDITADO,
                "Syft produjo un inventario CycloneDX para el material escaneado. La cobertura de dependencias no se presume exhaustiva.");
        } catch (IOException e) {
            LOG.warn("Fallo del adaptador Syft para {}", id, e);
            String[] errores = {"No se pudo ejecutar Syft.", "No se pudo leer su salida JSON.", "No se pudo publicar el SBOM."};
            medida.paso(fase, Estado.ERROR, errores[fase - 2], "SYFT_PASO_" + fase, null);
            return medida.terminar(ERROR, "No fue posible ejecutar Syft o conservar el SBOM.");
        }
    }

    private Resultado cotejarSbomWorkspace(Path ruta, JsonNode subproductos, JsonNode producto,
                                            boolean springAngular, Medicion medida) {
        if (!Files.isRegularFile(ruta)) {
            medida.paso(5, Estado.INDETERMINADA, "No se recibió el SBOM del workspace.", "SIN_SBOM_WORKSPACE", null);
            return medida.terminar(INDETERMINADO, "El perfil de construcción requiere el SBOM de los manifiestos del repositorio.");
        }
        try {
            limitarProfundidad(ruta);
            JsonNode workspace = leerJson(ruta);
            JsonNode componentes = workspace.path("components");
            boolean valido = "CycloneDX".equals(workspace.path("bomFormat").asText())
                && componentes.isArray() && componentes.size() > 0;
            medida.comprobar(5, valido, valido ? "Componentes en el workspace: " + componentes.size() + "."
                : "Falta el formato CycloneDX o una lista de componentes.", "SBOM_WORKSPACE_INVALIDO", SBOM_WORKSPACE);
            if (!valido) return medida.terminar(REFUTADO, "El SBOM del workspace no satisface el formato esperado.");
            String huella = DiscoEvidencias.sha256(ruta);
            int coincidencias = 0;
            int referencias = 0;
            for (JsonNode item : subproductos) {
                if (!SBOM_WORKSPACE.equals(item.path("name").asText())) continue;
                referencias++;
                if (huella.equals(item.path("digest").path("sha256").asText())) coincidencias++;
            }
            boolean vinculado = coincidencias == 1 && referencias == 1;
            medida.comprobar(6, vinculado, vinculado ? "La procedencia contiene el SHA-256 exacto del SBOM del workspace."
                : "La declaración debe contener una única referencia con el SHA-256 exacto.",
                "HUELLA_SBOM_WORKSPACE", PROCEDENCIA);
            if (!vinculado) return medida.terminar(REFUTADO, "El SBOM del workspace no coincide con la declaración.");
            if (springAngular) {
                boolean spring = contienePurl(producto, "pkg:maven/org.springframework.boot/spring-boot@");
                boolean angular = contienePurl(componentes, "pkg:npm/%40angular/core@");
                medida.paso(7, spring ? Estado.ACREDITADA : Estado.INDETERMINADA,
                    spring ? "Syft identificó Spring Boot en el producto construido."
                        : "El SBOM de la entrega no identificó la dependencia de Spring Boot.",
                    spring ? null : "SIN_SPRING_BOOT", SBOM);
                medida.paso(8, angular ? Estado.ACREDITADA : Estado.INDETERMINADA,
                    angular ? "Syft identificó @angular/core en los manifiestos del repositorio."
                        : "El SBOM del workspace no identificó @angular/core.",
                    angular ? null : "SIN_ANGULAR", SBOM_WORKSPACE);
                if (!spring || !angular) {
                    return medida.terminar(INDETERMINADO, "Se requiere evidencia de Spring Boot en la entrega y de Angular en el lockfile npm.");
                }
            }
            return medida.terminar(ACREDITADO, "Syft catalogó " + producto.size() + " componentes en la entrega y "
                + componentes.size() + (springAngular ? " en los manifiestos del repositorio." : " en el workspace npm."));
        } catch (JsonProcessingException error) {
            medida.comprobar(5, false, "Se rechazó el JSON del workspace.", "JSON_SBOM_WORKSPACE_INVALIDO", SBOM_WORKSPACE);
            return medida.terminar(REFUTADO, "El SBOM del workspace no se pudo interpretar como JSON inequívoco.");
        } catch (IOException error) {
            LOG.warn("No se pudo leer el SBOM del workspace", error);
            medida.paso(5, Estado.ERROR, "No se pudo leer o cotejar la evidencia.", "LECTURA_SBOM_WORKSPACE", null);
            return medida.terminar(ERROR, "No fue posible comprobar el SBOM del workspace.");
        }
    }

    private static boolean contienePurl(JsonNode componentes, String purl) {
        for (JsonNode componente : componentes) {
            if (componente.path("purl").asText().startsWith(purl)) return true;
        }
        return false;
    }

    private JsonNode leerJson(Path ruta) throws IOException {
        try (InputStream datos = Files.newInputStream(ruta)) {
            return lectura.readTree(datos);
        }
    }

    private JsonNode leerDeclaracion(Path entrada, List<Resultado> resultados, Medicion medida) throws IOException {
        if (!Files.isRegularFile(entrada)) {
            medida.paso(1, Estado.INDETERMINADA, "No se recibió procedencia.json.", "SIN_DECLARACION", null);
            resultados.add(medida.terminar(INDETERMINADO, "Falta la declaración de procedencia."));
            return MissingNode.getInstance();
        }
        medida.paso(1, Estado.ACREDITADA, "Se recibió procedencia.json.", null, PROCEDENCIA);
        try {
            limitarProfundidad(entrada);
            JsonNode declaracion = leerJson(entrada);
            medida.paso(2, Estado.ACREDITADA, "El lector JSON completó la lectura dentro del límite de profundidad.",
                null, PROCEDENCIA);
            JsonNode tipo = declaracion.path("predicateType");
            boolean coincide = BUILD_V1.equals(tipo.asText());
            medida.comprobar(3, coincide, coincide ? BUILD_V1
                : tipo.isMissingNode() ? "No se encontró predicateType." : "El valor de predicateType es distinto del literal esperado.",
                "PREDICADO_DISTINTO", PROCEDENCIA);
            resultados.add(medida.juicio(coincide,
                "predicateType coincide con el literal de SLSA Build v1.", "predicateType falta o corresponde a otro contrato."));
            return declaracion;
        } catch (JsonProcessingException error) {
            medida.comprobar(2, false, "El lector rechazó la declaración o su profundidad.",
                "DECLARACION_JSON_INVALIDA", PROCEDENCIA);
            resultados.add(medida.terminar(REFUTADO, "La declaración no es un JSON inequívoco."));
            return MissingNode.getInstance();
        } catch (IOException error) {
            medida.paso(2, Estado.ERROR, "No se pudo leer la declaración desde el almacenamiento.", "DECLARACION_LECTURA", null);
            medida.terminar(ERROR, "La lectura de la declaración se interrumpió.");
            throw error;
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

    private static Resultado evaluarEstructura(JsonNode declaracion, JsonNode definicion, JsonNode builder,
                                               boolean tipoValido, Medicion medida) {
        medida.paso(1, tipoValido ? Estado.ACREDITADA : Estado.NO_APLICA,
            tipoValido ? "predicateType corresponde a Build v1." : "El predicado Build v1 no está disponible.", null, PROCEDENCIA);
        if (!tipoValido) return medida.terminar(NO_APLICA, "Se requiere un predicado Build v1 interpretable.");
        JsonNode sujetos = declaracion.path("subject");
        boolean valida = campo(medida, 2, STATEMENT_V1.equals(declaracion.path("_type").asText()), "_type")
            && campo(medida, 3, sujetos.isArray() && !sujetos.isEmpty(), "subject")
            && campo(medida, 4, definicion.isObject(), "buildDefinition")
            && campo(medida, 5, uri(definicion.path("buildType")), "buildType")
            && campo(medida, 6, definicion.path("externalParameters").isObject(), "externalParameters")
            && campo(medida, 7, builder.isObject(), "runDetails.builder");
        if (valida) {
            int validos = 0;
            for (JsonNode sujeto : sujetos) {
                if (!sujeto.isObject() || !sujeto.path("digest").isObject() || sujeto.path("digest").isEmpty()) break;
                validos++;
            }
            valida = validos == sujetos.size();
            medida.comprobar(8, valida, "Sujetos con un digest admitido antes de detener la comprobación: " + validos
                + " de " + sujetos.size() + ".", "SUJETO_DIGEST_INVALIDO", PROCEDENCIA);
        }
        return medida.juicio(valida, "Statement v1 y objetos del predicado Build presentes.",
            "La declaración no cumple los campos estructurales comprobados de Build v1.");
    }

    private static boolean campo(Medicion medida, int paso, boolean valido, String campo) {
        medida.comprobar(paso, valido, valido ? campo + " cumple la condición." : campo + " está ausente o no tiene el valor o tipo exigido.",
            "ESTRUCTURA_PASO_" + paso, PROCEDENCIA);
        return valido;
    }

    private static Resultado identificarConstructor(JsonNode builder, boolean tipoValido, Medicion medida) {
        boolean aplica = tipoValido && builder.isObject();
        medida.paso(1, aplica ? Estado.ACREDITADA : Estado.NO_APLICA, aplica ? "El objeto runDetails.builder está disponible."
            : "No hay un objeto builder de Build v1 interpretable.", null, PROCEDENCIA);
        if (!aplica) return medida.terminar(NO_APLICA, "No hay un objeto builder de Build v1 interpretable.");
        boolean valido = uri(builder.path("id"));
        medida.comprobar(2, valido, valido ? "builder.id contiene una URI absoluta."
            : "builder.id falta o no contiene una URI absoluta.", "BUILDER_ID_INVALIDO", PROCEDENCIA);
        return medida.juicio(valido, "builder.id identifica explícitamente al constructor.",
            "Falta builder.id o su valor no es una URI.");
    }

    private static boolean uri(JsonNode texto) {
        if (!texto.isTextual()) return false;
        try {
            return URI.create(texto.textValue()).isAbsolute();
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private static Resultado cotejarSalida(JsonNode sujetos, String nombre, String huella, boolean estructura,
                                           Medicion medida) {
        medida.paso(1, estructura ? Estado.ACREDITADA : Estado.INDETERMINADA, estructura
            ? "La declaración tiene sujetos interpretables." : "No se pudo interpretar la estructura del Statement.", null, PROCEDENCIA);
        if (!estructura) return medida.terminar(INDETERMINADO, "No hay sujetos de una declaración Build v1 interpretable.");
        String declarado = "";
        int coincidencias = 0;
        for (JsonNode sujeto : sujetos) {
            if (nombre.equals(sujeto.path("name").asText())) {
                coincidencias++;
                declarado = sujeto.path("digest").path("sha256").asText();
            }
        }
        medida.comprobar(2, coincidencias == 1, "Sujetos cuyo nombre coincide con la entrega: " + coincidencias + ".",
            "SUJETO_NO_UNICO", PROCEDENCIA);
        boolean coincide = coincidencias == 1 && huella.equalsIgnoreCase(declarado);
        if (coincidencias == 1) {
            String digest = declarado.matches("[a-fA-F0-9]{64}") ? declarado : "ausente o inválido";
            medida.comprobar(3, coincide, "SHA-256 declarado: " + digest + ". SHA-256 calculado: " + huella + ".",
                "HUELLA_DISTINTA", PROCEDENCIA);
        }
        return medida.juicio(coincide,
            "El sujeto nombrado es único y su SHA-256 coincide con el archivo observado.",
            "El sujeto falta, es ambiguo o su SHA-256 difiere del archivo.");
    }

    private Resultado autenticarClaveInterna(Path entrada, Path carpeta, Path temporal, PerfilVerificacion perfil,
                                              Medicion medida) {
        Path firma = carpeta.resolve(FIRMA_INTERNA);
        Path publica = carpeta.resolve(CLAVE_PUBLICA);
        boolean recibida = Files.isRegularFile(entrada) && Files.isRegularFile(firma) && Files.isRegularFile(publica);
        medida.paso(1, recibida ? Estado.ACREDITADA : Estado.INDETERMINADA,
            recibida ? "Se conservaron la declaración, la firma de Cosign y la clave pública."
                : "Falta la declaración, la firma de Cosign o la clave pública.",
            recibida ? null : "FIRMA_INTERNA_INCOMPLETA", recibida ? FIRMA_INTERNA : null);
        if (!recibida) return medida.terminar(INDETERMINADO, "El constructor todavía no aportó todos los archivos de firma.");
        int paso = 2;
        try {
            PublicKey clave = ClaveDeConstruccion.publica(ClaveDeConstruccion.leer(publica));
            boolean autorizada = perfil.huellaClave.equals(ClaveDeConstruccion.huella(clave));
            medida.comprobar(2, autorizada, autorizada ? "La huella SPKI coincide con el pin del operador."
                : "La huella SPKI difiere del pin del operador.", "CLAVE_NO_AUTORIZADA", CLAVE_PUBLICA);
            if (!autorizada) return medida.terminar(REFUTADO, "La clave pública no corresponde a la autorizada en el perfil.");
            paso = 3;
            boolean valida = ClaveDeConstruccion.verifica(clave, Files.readAllBytes(entrada), ClaveDeConstruccion.leer(firma));
            if (valida && perfil.huellaRegistro != null) {
                JsonNode declaracion = lectura.readTree(Files.readAllBytes(entrada));
                Path autorizacion = carpeta.resolve(AUTORIZACION);
                if (perfil.parametros.has("authorizationSha256") || Files.exists(autorizacion)
                        || declaracion.at("/predicate/buildDefinition/externalParameters").has("authorizationSha256")) {
                    if (!Files.isRegularFile(autorizacion, java.nio.file.LinkOption.NOFOLLOW_LINKS)
                            || !politicas.comprobarHistorica(Files.readAllBytes(autorizacion), declaracion,
                                perfil.huellaClave, perfil.springAngular)) {
                        medida.comprobar(3, false, "La autorización de firma falta o no corresponde a esta construcción.",
                            "AUTORIZACION_INVALIDA", AUTORIZACION);
                        return medida.terminar(REFUTADO, "No se pudo acreditar la autorización firmada.");
                    }
                }
                int codigo = procesos.ejecutar(Arrays.asList(cosign, "verify-blob", "--offline",
                    "--insecure-ignore-tlog", "--key", publica.toString(), "--signature", firma.toString(),
                    entrada.toString()), temporal.resolve("cosign.salida"), temporal.resolve("cosign.log"), 45);
                if (codigo != 0) {
                    medida.paso(3, Estado.ERROR, "Cosign no confirmó la verificación local.", "COSIGN_VERIFICACION", FIRMA_INTERNA);
                    return medida.terminar(ERROR, "Falló la comprobación de la firma con Cosign.");
                }
            }
            medida.comprobar(3, valida, valida ? "ECDSA-SHA256 validó los bytes originales de la declaración."
                : "La firma no autentica la declaración original.", "FIRMA_INTERNA_INVALIDA", FIRMA_INTERNA);
            return medida.juicio(valida, "La clave autorizada del constructor autenticó los bytes de la declaración.",
                "La firma de procedencia es inválida para la clave autorizada.");
        } catch (IOException | GeneralSecurityException error) {
            LOG.warn("No se pudo procesar la evidencia de firma interna", error);
            medida.paso(paso, Estado.ERROR, "No se pudo leer o procesar la evidencia de firma.", "FIRMA_INTERNA_LECTURA", null);
            return medida.terminar(ERROR, "La evidencia de firma interna no se pudo evaluar.");
        }
    }

    private Resultado autenticar(Path entrada, Path bundle, Path temporal, PerfilVerificacion perfil, Medicion medida) {
        boolean declaracion = Files.isRegularFile(entrada);
        boolean firma = Files.isRegularFile(bundle);
        medida.paso(1, declaracion && firma ? Estado.ACREDITADA : Estado.INDETERMINADA,
            "Declaración: " + (declaracion ? "recibida" : "ausente") + ". Bundle: " + (firma ? "recibido" : "ausente") + ".",
            declaracion && firma ? null : "EVIDENCIA_FIRMA_INCOMPLETA", firma ? ARCHIVO_FIRMA : PROCEDENCIA);
        if (!declaracion || !firma) {
            return medida.terminar(INDETERMINADO, "Se necesitan la declaración original y su bundle Sigstore.");
        }
        medida.paso(2, perfil.firmanteConfigurado() ? Estado.ACREDITADA : Estado.INDETERMINADA,
            "Identidad esperada: " + (perfil.identidad.isEmpty() ? "sin configurar" : "configurada")
                + ". Emisor OIDC esperado: " + (perfil.emisor.isEmpty() ? "sin configurar" : "configurado") + ".",
            perfil.firmanteConfigurado() ? null : "PERFIL_FIRMANTE_INCOMPLETO", PERFIL);
        if (!perfil.firmanteConfigurado()) {
            return medida.terminar(INDETERMINADO, "El operador debe configurar la identidad exacta y el emisor OIDC esperados.");
        }
        try {
            int codigo = procesos.ejecutar(Arrays.asList(cosign, "verify-blob", "--new-bundle-format=true",
                "--bundle", bundle.toString(), "--certificate-identity", perfil.identidad,
                "--certificate-oidc-issuer", perfil.emisor, entrada.toString()),
                temporal.resolve("cosign.salida"), temporal.resolve("cosign.log"), 90);
            if (codigo == 0) {
                medida.paso(3, Estado.ACREDITADA, "Cosign autenticó la declaración y terminó con código 0.", null, ARCHIVO_FIRMA);
                return medida.terminar(ACREDITADO, "Cosign autenticó los bytes de la declaración con el firmante y emisor esperados.");
            }
            medida.paso(3, Estado.INDETERMINADA, "Cosign terminó con código " + codigo + " sin acreditar la firma.",
                "COSIGN_SIN_ACREDITACION", ARCHIVO_FIRMA);
            return medida.terminar(INDETERMINADO,
                "Cosign no acreditó la firma o la identidad. El mismo código de salida puede indicar un fallo de acceso a servicios Sigstore.");
        } catch (IOException e) {
            LOG.warn("Fallo del adaptador Cosign", e);
            medida.paso(3, Estado.ERROR, "La ejecución de Cosign falló o excedió su plazo.", "COSIGN_EJECUCION", null);
            return medida.terminar(ERROR, "Cosign no se pudo ejecutar en la ventana configurada.");
        }
    }

    private void evaluarPolitica(Path carpeta, Path temporal, JsonNode definicion, String constructor,
                                 boolean autenticada, List<Resultado> resultados, PerfilVerificacion perfil,
                                 RegistroEvaluaciones registro) {
        Resultado.Control[] controles = { PAREJA, INVOCACION, PARAMETROS };
        String[] claves = { "pareja", "invocacion", "imprevistos" };
        String version = perfil.firmaInterna() ? "1.1.0" : "1.0.0";
        Medicion[] medidas = { registro.medir(PAREJA, 4, version), registro.medir(INVOCACION, 6, version),
            registro.medir(PARAMETROS, 4, version) };
        for (Medicion medida : medidas) {
            medida.paso(1, autenticada ? Estado.ACREDITADA : Estado.INDETERMINADA,
                autenticada ? "Existe una procedencia Build v1 estructuralmente admitida y autenticada."
                    : "La estructura o la autenticación aún no acredita una procedencia Build v1 utilizable.",
                autenticada ? null : "PROCEDENCIA_NO_AUTENTICADA", PROCEDENCIA);
        }
        if (!autenticada) {
            for (Medicion medida : medidas)
                resultados.add(medida.terminar(INDETERMINADO, "Se requiere procedencia Build v1 autenticada."));
            return;
        }

        boolean parametrosConfigurados = perfil.parametros != null && perfil.parametros.isObject();
        expectativa(medidas[0], !perfil.constructor.isEmpty(), "Constructor autorizado");
        expectativa(medidas[1], !perfil.tipo.isEmpty() && parametrosConfigurados,
            "Tipo de construcción y objeto de parámetros");
        expectativa(medidas[2], parametrosConfigurados, "Objeto de claves permitidas");
        Path entradaOpa = temporal.resolve("entrada-opa.json");
        Path salida = temporal.resolve("salida-opa.json");
        ObjectNode entrada = json.createObjectNode().put("autenticada", true)
            .put("constructor", constructor).put("constructor_esperado", perfil.constructor)
            .put("tipo", definicion.path("buildType").asText()).put("tipo_esperado", perfil.tipo);
        entrada.set("parametros", definicion.path("externalParameters"));
        entrada.set("parametros_esperados", perfil.parametros);
        boolean decisionLeida = false;
        try {
            json.writeValue(entradaOpa.toFile(), entrada);
            int codigo = procesos.ejecutar(Arrays.asList(opa, "eval", "--strict", "--fail", "--format=json",
                "--data", carpeta.resolve(REGLAS).toString(), "--input", entradaOpa.toString(), "data.eeasa.verificacion.decision"),
                salida, temporal.resolve("opa.log"), 30);
            if (codigo != 0) throw new IOException("OPA no produjo un veredicto.");
            JsonNode decision = leerJson(salida).path("result").path(0).path("expressions").path(0).path("value");
            Resultado.Estado[] estados = new Resultado.Estado[controles.length];
            for (int i = 0; i < controles.length; i++) estados[i] = Resultado.Estado.valueOf(decision.path(claves[i]).asText());
            decisionLeida = true;
            JsonNode observaciones = decision.path("observaciones");
            if (!perfil.tipo.isEmpty()) {
                observacionIgualdad(medidas[1], 3, observaciones.path("tipo_coincide"), "El tipo de construcción", "TIPO_DISTINTO");
            }
            if (parametrosConfigurados) {
                observacionIgualdad(medidas[1], 4, observaciones.path("parametros_coinciden"), "Los parámetros esperados",
                    "PARAMETROS_DISTINTOS");
            }
            for (int i = 0; i < controles.length; i++) {
                String detalle = detallePolitica(controles[i], estados[i]);
                if (controles[i] == PARAMETROS && observaciones.path("claves_imprevistas").isIntegralNumber()) {
                    detalle += " Claves imprevistas: " + observaciones.path("claves_imprevistas").asInt() + ".";
                }
                medidas[i].paso(pasoDecision(controles[i]), estadoPaso(estados[i]), detalle,
                    estados[i] == ACREDITADO ? null : "OPA_" + claves[i].toUpperCase(java.util.Locale.ROOT), POLITICA);
            }
            ObjectNode evidencia = json.createObjectNode();
            evidencia.set("entrada", entrada);
            evidencia.set("decision", decision);
            json.writeValue(carpeta.resolve(POLITICA).toFile(), evidencia);
            for (int i = 0; i < controles.length; i++) {
                medidas[i].paso(pasoDecision(controles[i]) + 1, Estado.ACREDITADA, "Se publicó la evaluación de OPA.", null, POLITICA);
                resultados.add(medidas[i].terminar(estados[i], detallePolitica(controles[i], estados[i])));
            }
        } catch (IOException | IllegalArgumentException e) {
            LOG.warn("Fallo del adaptador OPA", e);
            for (int i = 0; i < controles.length; i++) {
                int paso = pasoDecision(controles[i]);
                medidas[i].paso(decisionLeida ? paso + 1 : paso, Estado.ERROR,
                    decisionLeida ? "No se pudo conservar la evidencia de la política." : "OPA no devolvió una decisión interpretable.",
                    decisionLeida ? "OPA_EVIDENCIA" : "OPA_EJECUCION", null);
                resultados.add(medidas[i].terminar(ERROR, "No fue posible evaluar la política con OPA."));
            }
        }
    }

    private static void expectativa(Medicion medida, boolean configurada, String nombre) {
        medida.paso(2, configurada ? Estado.ACREDITADA : Estado.INDETERMINADA,
            nombre + (configurada ? " disponible en el perfil." : " sin completar en el perfil."),
            configurada ? null : "EXPECTATIVA_INCOMPLETA", PERFIL);
    }

    private static void observacionIgualdad(Medicion medida, int paso, JsonNode dato, String nombre, String codigo) {
        if (!dato.isBoolean()) {
            medida.paso(paso, Estado.INDETERMINADA, "OPA no informó esta comparación.", null, POLITICA);
            return;
        }
        medida.comprobar(paso, dato.asBoolean(), nombre + (dato.asBoolean() ? " coincide con la política."
            : " difiere de la política."), codigo, POLITICA);
    }

    private static int pasoDecision(Resultado.Control control) { return control == INVOCACION ? 5 : 3; }

    private static Estado estadoPaso(Resultado.Estado estado) {
        switch (estado) {
            case ACREDITADO: return Estado.ACREDITADA;
            case REFUTADO: return Estado.REFUTADA;
            case ERROR: return Estado.ERROR;
            case NO_APLICA: return Estado.NO_APLICA;
            default: return Estado.INDETERMINADA;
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

}
