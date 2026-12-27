package ec.edu.uta.verificador.verificacion.infraestructura;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import ec.edu.uta.verificador.github.aplicacion.ConstruirEnServidor;
import ec.edu.uta.verificador.verificacion.aplicacion.ArchivosRevision;
import ec.edu.uta.verificador.verificacion.aplicacion.RepositorioRevisiones;
import ec.edu.uta.verificador.verificacion.dominio.Entrega;
import ec.edu.uta.verificador.verificacion.dominio.RegistroConstruccion;
import ec.edu.uta.verificador.verificacion.dominio.RegistroConstruccion.Emision;
import ec.edu.uta.verificador.verificacion.dominio.RegistroConstruccion.Modulo;
import ec.edu.uta.verificador.verificacion.dominio.RegistroConstruccion.Recurso;
import ec.edu.uta.verificador.verificacion.dominio.Resultado;
import ec.edu.uta.verificador.verificacion.infraestructura.RegistroEvaluaciones.Medicion;
import org.springframework.dao.DataAccessException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static ec.edu.uta.verificador.github.aplicacion.FirmaDeConstruccion.AUTORIZACION;
import static ec.edu.uta.verificador.verificacion.dominio.RegistroConstruccion.ARCHIVO;
import static ec.edu.uta.verificador.verificacion.dominio.Resultado.Control.*;
import static ec.edu.uta.verificador.verificacion.dominio.VerificacionControl.Estado.*;
import static ec.edu.uta.verificador.verificacion.infraestructura.DiscoEvidencias.*;
import static ec.edu.uta.verificador.verificacion.infraestructura.EvaluarConstruccion.acreditado;

/** Evalúa la emisión, el proceso, las dependencias y el canal de una revisión autenticada. */
final class EvaluarProcedencia {
    private static final String INDICE = "publicacion.json";
    private final ArchivosRevision archivos;
    private final RepositorioRevisiones revisiones;
    private final ObjectMapper json;
    private final RegistroEvaluaciones registro;
    private final Entrega entrega;
    private final PerfilVerificacion perfil;
    private EvaluarConstruccion base;
    private RegistroConstruccion trabajo;
    private List<Resultado> resultados;
    private Map<String, String> evidencias;
    private JsonNode indice;
    private boolean errorIndice;
    private boolean indiceConsultado;

    EvaluarProcedencia(ArchivosRevision archivos, RepositorioRevisiones revisiones, ObjectMapper json,
                       RegistroEvaluaciones registro, Entrega entrega, PerfilVerificacion perfil) {
        this.archivos = archivos;
        this.revisiones = revisiones;
        this.json = json;
        this.registro = registro;
        this.entrega = entrega;
        this.perfil = perfil;
    }

    void evaluar(EvaluarConstruccion base, JsonNode declaracion, String producto,
                 List<Resultado> resultados, Map<String, String> evidencias) {
        this.base = base;
        this.trabajo = base.registroTrabajo();
        this.resultados = resultados;
        this.evidencias = evidencias;
        JsonNode definicion = declaracion.at("/predicate/buildDefinition");
        if (perfil.exige(EMISION)) resultados.add(emision(declaracion, producto));
        if (perfil.exige(PROCESO)) resultados.add(proceso(definicion));
        if (perfil.exige(DEPENDENCIAS)) resultados.add(dependencias(definicion.path("resolvedDependencies")));
        if (perfil.exige(ACOMPANANTES)) resultados.add(acompanantes(producto));
        if (perfil.exige(PERMANENCIA)) resultados.add(permanencia(producto));
    }

    private boolean preparar(Medicion medida, Resultado.Control... previos) {
        if (!base.preparar(medida, true)) return false;
        for (Resultado.Control previo : previos) {
            if (!acreditado(resultados, previo)) {
                medida.paso(1, INDETERMINADA, "Se requiere acreditar " + previo.id + " para esta revisión.",
                    "FALTA_REFERENCIA", ARCHIVO);
                return false;
            }
        }
        return true;
    }

    private Resultado emision(JsonNode declaracion, String producto) {
        Medicion medida = registro.medir(EMISION, 3);
        if (preparar(medida, PAREJA, HUELLA)) {
            Emision evento = trabajo.emision;
            if (evento == null || evento.trabajo == null || evento.instante == null || evento.emisor == null
                    || evento.mecanismo == null || trabajo.recibidaEn == null) {
                medida.paso(2, INDETERMINADA, "Falta el evento de generación o su referencia de recepción.",
                    "SIN_EVENTO", ARCHIVO);
            } else {
                String invocacion = declaracion.at("/predicate/runDetails/metadata/invocationId").asText();
                try {
                    medida.comprobar(2, entrega.id.equals(evento.trabajo) && invocacion.equals("urn:uuid:" + evento.trabajo)
                            && perfil.constructor.equals(evento.emisor) && "automatico/statement-v1".equals(evento.mecanismo)
                            && !Instant.parse(evento.instante).isBefore(Instant.parse(trabajo.recibidaEn)),
                        evento.mecanismo + " · " + evento.emisor + " · " + evento.trabajo + " · " + evento.instante,
                        "EMISION_AJENA", ARCHIVO);
                } catch (DateTimeParseException error) {
                    medida.paso(2, ERROR, "No se pudo interpretar la fecha de emisión.", "FECHA_EMISION", ARCHIVO);
                }
                String mensaje = evidencias.get(PROCEDENCIA);
                if (evento.sha256Mensaje == null || evento.sha256Producto == null || mensaje == null) {
                    medida.paso(3, INDETERMINADA, "Falta una huella del evento o la copia.", "SIN_HUELLA", ARCHIVO);
                } else {
                    medida.comprobar(3, entrega.nombre.equals(evento.producto) && producto.equals(evento.sha256Producto)
                            && mensaje.equals(evento.sha256Mensaje) && mensaje.equals(trabajo.sha256Procedencia),
                        evento.producto + " · " + evento.sha256Producto + " · mensaje emitido " + evento.sha256Mensaje
                            + " · recibido " + mensaje, "EMISION_DISTINTA", PROCEDENCIA);
                }
            }
        }
        return medida.concluir("El servicio generó automáticamente los bytes autenticados para este ZIP y trabajo.");
    }

    private Resultado proceso(JsonNode definicion) {
        Medicion medida = registro.medir(PROCESO, 3);
        if (preparar(medida, PAREJA, ORIGEN, METADATOS, RESOLUCION, PRODUCTO)) {
            if (!ConstruirEnServidor.BUILD_TYPE.equals(perfil.tipo) || !evidencias.containsKey(AUTORIZACION)
                    || trabajo.recibo == null || trabajo.recibo.ejecucion == null || trabajo.recibo.ejecucion.length == 0) {
                medida.paso(2, INDETERMINADA, "Se requiere el contrato local, la aprobación y el recibo por módulo.",
                    "SIN_CONTRATO", PERFIL);
            } else {
                try {
                    byte[] sobre = archivos.leerConstancia(entrega.id, AUTORIZACION, evidencias.get(AUTORIZACION));
                    String texto = json.readTree(sobre).path("documento").asText();
                    JsonNode politica = json.readTree(texto);
                    if (politica == null || !politica.isObject()) {
                        medida.paso(2, ERROR, "El registro de aprobación es ilegible.", "LECTURA_APROBACION", AUTORIZACION);
                        return medida.concluir("");
                    }
                    JsonNode proceso = definicion.path("internalParameters");
                    Modulo[] modulos = trabajo.recibo.ejecucion;
                    boolean autorizado = sha(texto).equals(perfil.parametros.path("authorizationSha256").asText())
                        && perfil.tipo.equals(definicion.path("buildType").asText())
                        && perfil.parametros.equals(definicion.path("externalParameters"))
                        && corresponde(politica, modulos);
                    medida.comprobar(2, autorizado, "Aprobación " + sha(texto) + " · " + modulos.length
                        + " módulos ejecutados · fuente " + trabajo.commitFuente, "PLAN_DISTINTO", AUTORIZACION);
                    medida.comprobar(3, describe(proceso, modulos), proceso.path("ejecutor").asText("Sin ejecutor")
                        + " · módulos descritos " + proceso.path("modulos").size() + " de " + modulos.length
                        + " · ejecución " + trabajo.trabajo, "PROCESO_DISTINTO", PROCEDENCIA);
                } catch (IOException error) {
                    medida.paso(2, ERROR, "Falló la consulta de la aprobación.", "LECTURA_APROBACION", AUTORIZACION);
                }
            }
        }
        return medida.concluir("La descripción identifica la fuente, la ejecución aislada y el plan autorizado por módulo.");
    }

    private static String sha(String valor) {
        return hex(digest().digest(valor.getBytes(StandardCharsets.UTF_8)));
    }

    private boolean corresponde(JsonNode politica, Modulo[] modulos) {
        JsonNode componentes = politica.path("componentes");
        boolean conjunto = componentes.isArray();
        if (modulos.length != (conjunto ? componentes.size() : 1)) return false;
        for (int i = 0; i < modulos.length; i++) {
            Modulo modulo = modulos[i];
            JsonNode autorizado = conjunto ? componentes.get(i) : politica;
            String imagen = conjunto ? politica.path("huellas").path(i).asText() : politica.path("imagen").asText();
            String salidas = conjunto ? autorizado.path("salidas").asText() : perfil.parametros.path("outputs").asText();
            if (modulo == null || !imagen.matches("sha256:[a-f0-9]{64}") || !imagen.equals(modulo.imagen) || !"none".equals(modulo.red)
                    || !autorizado.path("directorio").asText("").equals(modulo.directorio)
                    || !sha(autorizado.path("comando").asText()).equals(modulo.sha256Comando)
                    || !sha(salidas).equals(modulo.sha256Salidas)) return false;
        }
        return true;
    }

    private static boolean describe(JsonNode proceso, Modulo[] modulos) {
        JsonNode descripcion = proceso.path("modulos");
        if (!"docker/offline-v1".equals(proceso.path("ejecutor").asText())
                || !descripcion.isArray() || descripcion.size() != modulos.length) return false;
        for (int i = 0; i < modulos.length; i++) {
            JsonNode dato = descripcion.get(i);
            Modulo modulo = modulos[i];
            if (modulo == null || !java.util.Objects.equals(dato.path("directorio").asText(null), modulo.directorio)
                    || !dato.path("imagen").asText().equals(modulo.imagen)
                    || !dato.path("red").asText().equals(modulo.red)
                    || !dato.path("sha256Comando").asText().equals(modulo.sha256Comando)
                    || !dato.path("sha256Salidas").asText().equals(modulo.sha256Salidas)
                    || !java.util.Objects.equals(dato.path("plan").asText(null), modulo.plan)) return false;
        }
        return true;
    }

    private Resultado dependencias(JsonNode declarados) {
        Medicion medida = registro.medir(DEPENDENCIAS, 3);
        if (preparar(medida, PROCESO, RESOLUCION)) {
            if (!declarados.isArray()) {
                medida.paso(2, INDETERMINADA, "Falta la colección de dependencias declaradas.", "SIN_RECURSOS", PROCEDENCIA);
                return medida.concluir("");
            }
            Map<JsonNode, Integer> recursos = new HashMap<>();
            for (JsonNode recurso : declarados) {
                if (!recurso.path("digest").has("gitCommit")) recursos.merge(recurso, 1, Integer::sum);
            }
            int total = 0;
            int reutilizados = 0;
            boolean parcial = false;
            boolean coinciden = true;
            Modulo[] modulos = trabajo.recibo.ejecucion;
            for (int i = 0; i < modulos.length; i++) {
                Modulo modulo = modulos[i];
                String nombre = "modulo-" + (i + 1);
                coinciden &= consumir(recursos, nombre, "urn:docker:" + modulo.imagen, "sha256", modulo.imagen.substring(7));
                if (modulo.gestores == null || modulo.recursos == null || !Boolean.FALSE.equals(modulo.parcial)
                        || (modulo.gestores.length > 0 && (modulo.plan == null || !modulo.plan.matches("[a-f0-9]{64}")))) {
                    parcial = true;
                }
                if (modulo.recursos == null) continue;
                for (Recurso recurso : modulo.recursos) {
                    if (recurso == null || !recurso.identificable()) {
                        parcial = true;
                        continue;
                    }
                    total++;
                    if (recurso.reutilizado) reutilizados++;
                    coinciden &= consumir(recursos, nombre, recurso.uri, recurso.algoritmo, recurso.huella);
                }
            }
            if (parcial) {
                medida.paso(2, INDETERMINADA, "Registro de resolución parcial o ausente. Comprueba los límites de captura.",
                    "TRAZA_PARCIAL", ARCHIVO);
            } else {
                medida.paso(2, ACREDITADA, modulos.length + " imágenes · " + total + " recursos preparados · "
                    + reutilizados + " reutilizados. Alcance limitado a lo servido por el worker.", null, ARCHIVO);
            }
            if (!coinciden || (!parcial && !recursos.isEmpty())) {
                medida.paso(3, REFUTADA, "Descriptores observados " + (total + modulos.length)
                    + " · declarados aparte de Git " + (declarados.size() - 1)
                    + " · se encontraron diferencias frente a la captura.", "RECURSOS_DISTINTOS", PROCEDENCIA);
            } else if (parcial) {
                medida.paso(3, INDETERMINADA, "Los recursos observados coinciden. Falta completar la captura.",
                    "TRAZA_PARCIAL", ARCHIVO);
            } else {
                medida.paso(3, ACREDITADA, "Descriptores esperados " + (total + modulos.length)
                    + " · declarados aparte de Git " + (declarados.size() - 1) + " · correspondencia completa.",
                    null, PROCEDENCIA);
            }
        }
        return medida.concluir("Las imágenes y los recursos observados durante la preparación figuran en la procedencia.");
    }

    private boolean consumir(Map<JsonNode, Integer> recursos, String nombre, String uri, String algoritmo, String huella) {
        com.fasterxml.jackson.databind.node.ObjectNode descriptor = json.createObjectNode().put("name", nombre).put("uri", uri);
        descriptor.putObject("digest").put(algoritmo, huella);
        Integer cantidad = recursos.remove(descriptor);
        if (cantidad == null) return false;
        if (cantidad > 1) recursos.put(descriptor, cantidad - 1);
        return true;
    }

    private void consultarIndice() {
        if (indiceConsultado) return;
        indiceConsultado = true;
        try {
            indice = revisiones.publicacion(entrega.id).orElse(null);
            if (indice == null) return;
            byte[] datos = json.writeValueAsBytes(indice);
            java.nio.file.Path ruta = archivos.evidencia(entrega.id, INDICE);
            String huella = hex(digest().digest(datos));
            try {
                Files.write(ruta, datos, StandardOpenOption.CREATE_NEW);
            } catch (java.nio.file.FileAlreadyExistsException existente) {
                // La repetición sólo admite la misma constancia persistida.
                archivos.leerConstancia(entrega.id, INDICE, huella);
            }
            evidencias.put(INDICE, huella);
        } catch (IOException | DataAccessException error) {
            errorIndice = true;
        }
    }

    private boolean canal(Medicion medida) {
        consultarIndice();
        if (!preparar(medida, HUELLA, PRODUCTO)) return false;
        if (errorIndice || base.errorCanal()) {
            medida.paso(2, ERROR, "Se interrumpió la lectura del canal o del índice.", "LECTURA_CANAL", ARCHIVO);
        } else if (indice == null || !indice.hasNonNull("revision") || !indice.hasNonNull("sha256Producto")
                || !indice.hasNonNull("producto") || !indice.path("archivos").isArray()) {
            medida.paso(2, INDETERMINADA, "Falta el índice original del canal.", "SIN_INDICE", ARCHIVO);
        } else {
            return true;
        }
        return false;
    }

    private boolean mismaVersion(String producto) {
        return entrega.id.toString().equals(indice.path("revision").asText())
            && entrega.nombre.equals(indice.path("producto").asText())
            && producto.equals(indice.path("sha256Producto").asText());
    }

    private Resultado acompanantes(String producto) {
        Medicion medida = registro.medir(ACOMPANANTES, 4);
        if (canal(medida)) {
            if (!"individual".equals(indice.path("modalidad").asText())) {
                medida.paso(2, INDETERMINADA, "Se desconoce la convención de distribución.",
                    "MODALIDAD_DESCONOCIDA", INDICE);
            } else {
                JsonNode lista = indice.path("archivos");
                medida.comprobar(2, mismaVersion(producto) && lista.size() == 1,
                    "Revisión " + indice.path("revision").asText() + " · " + indice.path("producto").asText()
                        + " · acompañantes " + lista.size(), "ASOCIACION_AMBIGUA", INDICE);
                if (lista.size() == 1) {
                    JsonNode archivo = lista.get(0);
                    String ruta = "/verificaciones/" + entrega.id + "/evidencias/" + PROCEDENCIA;
                    if (!acreditado(resultados, DISPONIBILIDAD) || !archivo.hasNonNull("sha256")) {
                        medida.paso(3, INDETERMINADA, "Falta la referencia o la recuperación por el titular.",
                            "SIN_RESOLUCION", INDICE);
                    } else {
                        medida.comprobar(3, PROCEDENCIA.equals(archivo.path("nombre").asText())
                                && ruta.equals(archivo.path("ruta").asText())
                                && archivo.path("sha256").asText().equals(evidencias.get(PROCEDENCIA)),
                            archivo.path("ruta").asText() + " · " + archivo.path("sha256").asText(),
                            "ACOMPANANTE_AJENO", INDICE);
                    }
                }
                medida.paso(4, NO_APLICA, "Archivo individual. La agrupación JSON Lines queda fuera de esta modalidad.",
                    null, INDICE);
            }
        }
        return medida.concluir("La revisión y el nombre canónico resuelven un único acompañante para el producto.");
    }

    private Resultado permanencia(String producto) {
        Medicion medida = registro.medir(PERMANENCIA, 4);
        if (canal(medida)) {
            JsonNode version = indice.at("/archivos/0");
            String anterior = version.path("sha256").asText();
            if (!indice.hasNonNull("publicadaEn") || !anterior.matches("[a-f0-9]{64}") || base.lecturaCanal() == null) {
                medida.paso(2, INDETERMINADA, "Falta la constancia previa o el instante de lectura.",
                    "SIN_HISTORIAL", INDICE);
            } else {
                try {
                    Instant inicio = Instant.parse(indice.path("publicadaEn").asText());
                    String ruta = "/verificaciones/" + entrega.id + "/evidencias/" + PROCEDENCIA;
                    medida.comprobar(2, mismaVersion(producto) && inicio.isBefore(base.lecturaCanal())
                            && ruta.equals(version.path("ruta").asText()) && indice.path("archivos").size() == 1,
                        "Versión " + indice.path("revision").asText() + " · publicación " + inicio + " · lectura "
                            + base.lecturaCanal(), "VERSION_DISTINTA", INDICE);
                    String actual = evidencias.get(PROCEDENCIA);
                    medida.comprobar(3, anterior.equals(actual) && anterior.equals(trabajo.sha256Procedencia),
                        "Publicada " + anterior + " · lectura " + (actual == null ? "copia ausente o alterada" : actual),
                        "COPIA_SUSTITUIDA", INDICE);
                } catch (DateTimeParseException error) {
                    medida.paso(2, ERROR, "No se pudo interpretar la fecha de publicación.", "FECHA_PUBLICACION", INDICE);
                }
            }
            medida.paso(4, NO_APLICA, "El perfil de clave interna excluye un servicio independiente de transparencia.",
                null, PERFIL);
        }
        return medida.concluir("La versión publicada conservó sus bytes entre el registro privado y la lectura indicada.");
    }
}
