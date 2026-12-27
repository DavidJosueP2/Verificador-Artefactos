package ec.edu.uta.verificador.verificacion.infraestructura;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import ec.edu.uta.verificador.github.aplicacion.RepositorioConstrucciones;
import ec.edu.uta.verificador.verificacion.aplicacion.ArchivosRevision;
import ec.edu.uta.verificador.verificacion.dominio.Entrega;
import ec.edu.uta.verificador.verificacion.dominio.RegistroConstruccion;
import ec.edu.uta.verificador.verificacion.dominio.Resultado;
import ec.edu.uta.verificador.verificacion.infraestructura.RegistroEvaluaciones.Medicion;

import org.springframework.dao.DataAccessException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.NoSuchFileException;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static ec.edu.uta.verificador.verificacion.dominio.RegistroConstruccion.ARCHIVO;
import static ec.edu.uta.verificador.verificacion.dominio.Resultado.Control.*;
import static ec.edu.uta.verificador.verificacion.dominio.VerificacionControl.Estado.*;
import static ec.edu.uta.verificador.verificacion.infraestructura.DiscoEvidencias.*;

/** Un evaluador por revisión. La referencia proviene del flujo privado y queda fijada al recibir el ZIP. */
final class EvaluarConstruccion {
    private final ArchivosRevision archivos;
    private final RepositorioConstrucciones construcciones;
    private final ObjectMapper json;
    private final RegistroEvaluaciones registro;
    private final Entrega entrega;
    private final PerfilVerificacion perfil;
    private RegistroConstruccion trabajo;
    private boolean errorLectura;
    private boolean autenticada;
    private Instant lecturaCanal;
    private boolean errorCanal;

    Instant lecturaCanal() { return lecturaCanal; }
    boolean errorCanal() { return errorCanal; }

    EvaluarConstruccion(ArchivosRevision archivos, RepositorioConstrucciones construcciones, ObjectMapper json,
                        RegistroEvaluaciones registro, Entrega entrega, PerfilVerificacion perfil) {
        this.archivos = archivos;
        this.construcciones = construcciones;
        this.json = json;
        this.registro = registro;
        this.entrega = entrega;
        this.perfil = perfil;
    }

    void evaluar(JsonNode declaracion, String huella, List<Resultado> resultados, Map<String, String> evidencias) {
        try {
            byte[] datos = archivos.leerConstancia(entrega.id, ARCHIVO, perfil.huellaRegistro);
            trabajo = json.readValue(datos, RegistroConstruccion.class);
            evidencias.put(ARCHIVO, perfil.huellaRegistro);
        } catch (NoSuchFileException ausente) {
            trabajo = null;
        } catch (IOException error) {
            errorLectura = true;
        }
        autenticada = acreditado(resultados, FIRMA) && acreditado(resultados, ESTRUCTURA)
            && acreditado(resultados, TIPO);
        JsonNode predicado = declaracion.path("predicate");
        JsonNode definicion = predicado.path("buildDefinition");
        JsonNode metadata = predicado.at("/runDetails/metadata");
        if (perfil.exige(ORIGEN)) resultados.add(origen(declaracion));
        if (perfil.exige(RESOLUCION)) resultados.add(resolucion(definicion));
        if (perfil.exige(METADATOS)) resultados.add(metadatos(metadata));
        if (perfil.exige(PRODUCTO)) resultados.add(producto(declaracion, huella, acreditado(resultados, ENVASE)));
        if (perfil.exige(DISPONIBILIDAD)) {
            resultados.add(disponibilidad(huella, evidencias, acreditado(resultados, HUELLA),
                metadata.path("invocationId").asText("")));
        }
    }

    RegistroConstruccion registroTrabajo() { return trabajo; }

    static boolean acreditado(List<Resultado> resultados, Resultado.Control control) {
        return resultados.stream().anyMatch(r -> r.id.equals(control.id) && r.estado == Resultado.Estado.ACREDITADO);
    }

    boolean preparar(Medicion medida, boolean exigeFirma) {
        if (errorLectura) {
            medida.paso(1, ERROR, "No se pudo verificar el registro de construcción.", "REGISTRO_LECTURA", PERFIL);
        } else if (trabajo == null || trabajo.trabajo == null || trabajo.proyecto == null) {
            medida.paso(1, INDETERMINADA, "Falta el registro del trabajo o su proyecto.", "SIN_REGISTRO", PERFIL);
        } else if (!entrega.id.equals(trabajo.trabajo)) {
            medida.paso(1, REFUTADA, "El registro pertenece a otro trabajo (" + trabajo.trabajo + ").",
                "TRABAJO_AJENO", ARCHIVO);
        } else if (exigeFirma && !autenticada) {
            medida.paso(1, INDETERMINADA, "Se requiere un Statement Build v1 autenticado.", "SIN_AUTENTICACION", PROCEDENCIA);
        } else {
            medida.paso(1, ACREDITADA, "Proyecto " + trabajo.proyecto + " · trabajo " + trabajo.trabajo, null, ARCHIVO);
            return true;
        }
        return false;
    }

    private String parametro(String clave) {
        return perfil.parametros == null ? "" : perfil.parametros.path(clave).asText("");
    }

    private Resultado origen(JsonNode declaracion) {
        Medicion medida = registro.medir(ORIGEN, 3);
        if (preparar(medida, true)) {
            String esperado = parametro("repository");
            if (esperado.isEmpty() || perfil.constructor.isEmpty() || trabajo.repositorio <= 0) {
                medida.paso(2, INDETERMINADA, "Falta la asociación autorizada del proyecto.", "SIN_POLITICA", PERFIL);
            } else if (trabajo.idFuente == null || trabajo.nombreFuente == null) {
                medida.paso(2, INDETERMINADA, "Falta la identidad de la instalación al descargar.", "SIN_ORIGEN", ARCHIVO);
            } else {
                medida.comprobar(2, trabajo.idFuente == trabajo.repositorio && esperado.equals(trabajo.nombreFuente),
                    "Autorizado " + esperado + " (" + trabajo.repositorio + "). Descargado " + trabajo.nombreFuente
                        + " (" + trabajo.idFuente + ").", "ORIGEN_DISTINTO", ARCHIVO);
                String constructor = declaracion.at("/predicate/runDetails/builder/id").asText();
                String repo = declaracion.at("/predicate/buildDefinition/externalParameters/repository").asText();
                String nombre = declaracion.at("/subject/0/name").asText();
                medida.comprobar(3, entrega.nombre.equals(nombre) && esperado.equals(repo) && perfil.constructor.equals(constructor),
                    nombre + " · " + repo + " · " + constructor + ". Se autorizó " + esperado + " con " + perfil.constructor + ".",
                    "PAREJA_ORIGEN_DISTINTA", PROCEDENCIA);
            }
        }
        return medida.concluir("El ZIP declara el repositorio canónico y el constructor autorizados para el proyecto.");
    }

    private Resultado resolucion(JsonNode definicion) {
        Medicion medida = registro.medir(RESOLUCION, 4, perfil.exige(DEPENDENCIAS) ? "1.1.0" : "1.0.0");
        if (preparar(medida, true)) {
            JsonNode parametros = definicion.path("externalParameters");
            String repo = parametros.path("repository").asText();
            String revision = parametros.path("revision").asText();
            if (trabajo.nombreFuente == null || trabajo.revision == null || trabajo.commitFuente == null) {
                medida.paso(2, INDETERMINADA, "Falta el repositorio, la revisión solicitada o el commit del ZIP de fuente.",
                    "SIN_RESOLUCION_HISTORICA", ARCHIVO);
            } else {
                medida.comprobar(2, perfil.tipo.equals(definicion.path("buildType").asText())
                        && trabajo.nombreFuente.equals(repo) && trabajo.revision.equals(revision)
                        && trabajo.revision.equals(trabajo.commitFuente),
                    "Solicitud " + trabajo.nombreFuente + "@" + trabajo.revision + ". ZIP de GitHub " + trabajo.commitFuente
                        + ". Parámetro " + repo + "@" + revision + ".", "FUENTE_DISTINTA", ARCHIVO);
                JsonNode recursos = definicion.path("resolvedDependencies");
                if (perfil.exige(DEPENDENCIAS) && recursos.isArray()) {
                    com.fasterxml.jackson.databind.node.ArrayNode fuentes = json.createArrayNode();
                    for (JsonNode recurso : recursos) {
                        if (recurso.path("uri").asText().startsWith("git+") || recurso.path("digest").has("gitCommit")) {
                            fuentes.add(recurso);
                        }
                    }
                    recursos = fuentes;
                }
                if (!recursos.isArray() || recursos.size() == 0) {
                    medida.paso(3, INDETERMINADA, "Falta la dependencia de la fuente principal.", "SIN_DEPENDENCIA", PROCEDENCIA);
                } else {
                    String uri = recursos.at("/0/uri").asText();
                    String commit = recursos.at("/0/digest/gitCommit").asText();
                    String esperada = "git+https://github.com/" + trabajo.nombreFuente;
                    medida.comprobar(3, recursos.size() == 1 && esperada.equals(uri) && trabajo.commitFuente.equals(commit),
                        "Recursos " + recursos.size() + " · " + uri + "@" + commit + ". Esperado " + esperada + "@"
                            + trabajo.commitFuente + ".", "RESOLUCION_DISTINTA_O_AMBIGUA", PROCEDENCIA);
                }
            }
            if (trabajo.recibo == null || trabajo.sha256Fuente == null || trabajo.recibo.sha256Fuente == null) {
                medida.paso(4, INDETERMINADA, "Falta una huella de transferencia de la fuente.", "SIN_RECIBO_FUENTE", ARCHIVO);
            } else {
                medida.comprobar(4, entrega.id.equals(trabajo.recibo.trabajo)
                        && trabajo.sha256Fuente.equals(trabajo.recibo.sha256Fuente),
                    "Servidor " + trabajo.sha256Fuente + " · worker " + trabajo.recibo.sha256Fuente + " · "
                        + trabajo.recibo.trabajo, "TRANSFERENCIA_DISTINTA", ARCHIVO);
            }
        }
        return medida.concluir("La URI y el commit identifican la fuente recibida por el worker.");
    }

    private Resultado metadatos(JsonNode metadata) {
        Medicion medida = registro.medir(METADATOS, 3);
        if (preparar(medida, true)) {
            String id = metadata.path("invocationId").asText("");
            String esperado = "urn:uuid:" + trabajo.trabajo;
            if (!metadata.hasNonNull("invocationId")) {
                medida.paso(2, INDETERMINADA, "Falta invocationId en la ejecución.", "SIN_INVOCACION", PROCEDENCIA);
            } else {
                medida.comprobar(2, esperado.equals(id), "Recibido " + id + ". Esperado " + esperado
                    + " según la clave primaria local.", "INVOCACION_DISTINTA", PROCEDENCIA);
            }
            fechas(metadata, medida);
        }
        return medida.concluir("La invocación identifica el trabajo dentro del registro local.");
    }

    private void fechas(JsonNode metadata, Medicion medida) {
        boolean inicio = metadata.has("startedOn");
        boolean fin = metadata.has("finishedOn");
        if (!inicio && !fin) {
            medida.paso(3, NO_APLICA, "El Statement omite las dos fechas opcionales.", null, PROCEDENCIA);
            return;
        }
        if (inicio && trabajo.iniciadaEn == null || fin && trabajo.recibidaEn == null) {
            medida.paso(3, INDETERMINADA, "Falta la referencia temporal del constructor.", "SIN_EVENTO", ARCHIVO);
            return;
        }
        String desde = metadata.path("startedOn").asText("ausente");
        String hasta = metadata.path("finishedOn").asText("ausente");
        try {
            boolean coincide = (!inicio || Instant.parse(desde).equals(Instant.parse(trabajo.iniciadaEn)))
                && (!fin || Instant.parse(hasta).equals(Instant.parse(trabajo.recibidaEn)))
                && (!inicio || !fin || !Instant.parse(hasta).isBefore(Instant.parse(desde)));
            medida.comprobar(3, coincide, "Declaración " + desde + " / " + hasta + ". Registro "
                + trabajo.iniciadaEn + " / " + trabajo.recibidaEn + ".", "FECHAS_DISTINTAS", ARCHIVO);
        } catch (DateTimeParseException error) {
            medida.paso(3, REFUTADA, "Fecha de ejecución inválida.", "FECHA_INVALIDA", PROCEDENCIA);
        }
    }

    private Resultado producto(JsonNode declaracion, String huella, boolean inventariado) {
        Medicion medida = registro.medir(PRODUCTO, 4);
        if (preparar(medida, true)) {
            JsonNode sujetos = declaracion.path("subject");
            String invocacion = declaracion.at("/predicate/runDetails/metadata/invocationId").asText("");
            String sujeto = sujetos.at("/0/name").asText();
            if (invocacion.isEmpty() || trabajo.recibo == null || trabajo.recibo.trabajo == null) {
                medida.paso(2, INDETERMINADA, "Falta la invocación o el recibo de empaquetado.", "SIN_EMISION", ARCHIVO);
            } else {
                medida.comprobar(2, sujetos.size() == 1 && entrega.nombre.equals(sujeto)
                        && entrega.nombre.equals(trabajo.producto) && entrega.id.equals(trabajo.entrega)
                        && trabajo.trabajo.equals(trabajo.recibo.trabajo) && invocacion.equals("urn:uuid:" + trabajo.trabajo),
                    "Sujetos " + sujetos.size() + " · " + sujeto + " · " + invocacion + ". Worker "
                        + trabajo.recibo.trabajo, "PRODUCTO_AJENO_O_AMBIGUO", ARCHIVO);
                String declarada = sujetos.at("/0/digest/sha256").asText();
                medida.comprobar(3, huella.equalsIgnoreCase(declarada) && huella.equals(trabajo.sha256Producto)
                        && huella.equals(trabajo.recibo.sha256Producto),
                    "Declarado " + declarada + " · emitido " + trabajo.recibo.sha256Producto + " · observado " + huella,
                    "PRODUCTO_DISTINTO", PROCEDENCIA);
            }
            verificarSalidas(medida, inventariado);
        }
        return medida.concluir("El trabajo emitió el ZIP y se observaron todas las rutas de salida autorizadas.");
    }

    private void verificarSalidas(Medicion medida, boolean inventariado) {
        String salidas = parametro("outputs");
        if (salidas.isEmpty() || trabajo.recibo == null || trabajo.recibo.sha256Salidas == null || !inventariado) {
            medida.paso(4, INDETERMINADA, "Se requieren salidas autorizadas, recibo e inventario legible.",
                "SIN_BASE_DE_SALIDAS", PERFIL);
            return;
        }
        String[] raices = salidas.split("\n");
        String huella = hex(digest().digest(salidas.getBytes(StandardCharsets.UTF_8)));
        try {
            JsonNode inventario = json.readTree(archivos.evidencia(entrega.id, ARCHIVO_INVENTARIO).toFile());
            Set<String> cubiertas = new HashSet<>();
            boolean univocas = true;
            for (JsonNode archivo : inventario) {
                String ruta = archivo.path("ruta").asText();
                int coincidencias = 0;
                for (String raiz : raices) {
                    if (ruta.equals(raiz) || ruta.startsWith(raiz + "/")) {
                        cubiertas.add(raiz);
                        coincidencias++;
                    }
                }
                if (coincidencias != 1) univocas = false;
            }
            medida.comprobar(4, univocas && cubiertas.size() == raices.length && huella.equals(trabajo.recibo.sha256Salidas),
                "Raíces cubiertas " + cubiertas.size() + " de " + raices.length + " (" + String.join(", ", raices)
                    + "). Archivos " + inventario.size() + ". Asignación única " + (univocas ? "sí" : "no")
                    + ". SHA-256 de rutas " + huella + " · worker " + trabajo.recibo.sha256Salidas,
                "SALIDAS_DISTINTAS", ARCHIVO_INVENTARIO);
        } catch (IOException error) {
            medida.paso(4, ERROR, "Se interrumpió la lectura del inventario.", "INVENTARIO_LECTURA", ARCHIVO_INVENTARIO);
        }
    }

    private Resultado disponibilidad(String huella, Map<String, String> evidencias, boolean sujetoValido,
                                     String invocacion) {
        Medicion medida = registro.medir(DISPONIBILIDAD, 4);
        if (preparar(medida, false)) {
            if (trabajo.entrega == null || trabajo.sha256Procedencia == null || trabajo.sha256Producto == null) {
                medida.paso(2, INDETERMINADA, "Falta la referencia original del expediente.", "SIN_REFERENCIA", ARCHIVO);
            } else {
                boolean invocacionAjena = autenticada && !invocacion.isEmpty() && !invocacion.equals("urn:uuid:" + trabajo.trabajo);
                boolean corresponde = entrega.id.equals(trabajo.entrega) && entrega.nombre.equals(trabajo.producto)
                    && huella.equals(trabajo.sha256Producto) && !invocacionAjena;
                medida.comprobar(2, corresponde, "Revisión " + trabajo.entrega + " · " + trabajo.producto + " · "
                    + trabajo.sha256Producto + ". Invocación " + invocacion, "REFERENCIA_AJENA", ARCHIVO);
                if (corresponde) recuperar(medida, evidencias, sujetoValido && !invocacion.isEmpty());
            }
        }
        return medida.concluir("El canal del propietario recuperó la procedencia exacta para su publicación junto al ZIP.");
    }

    private void recuperar(Medicion medida, Map<String, String> evidencias, boolean sujetoValido) {
        try {
            if (!construcciones.propietario(entrega.id).isPresent()) {
                medida.paso(3, INDETERMINADA, "Falta el destinatario del expediente.", "SIN_TITULAR", ARCHIVO);
                return;
            }
            byte[] copia = archivos.leerConstancia(entrega.id, PROCEDENCIA, trabajo.sha256Procedencia);
            lecturaCanal = Instant.now();
            medida.paso(3, ACREDITADA, "Canal del propietario · " + entrega.id + "/evidencias/" + PROCEDENCIA
                + " · " + copia.length + " bytes · SHA-256 " + trabajo.sha256Procedencia, null, PROCEDENCIA);
            if (!autenticada || !sujetoValido) {
                medida.paso(4, INDETERMINADA, "Falta el vínculo autenticado del sujeto con el ZIP.",
                    "SIN_SUJETO_AUTENTICADO", PROCEDENCIA);
            } else {
                medida.comprobar(4, trabajo.sha256Procedencia.equals(evidencias.get(PROCEDENCIA)),
                    "El informe vincula el producto y la procedencia en la misma publicación local. Huella del índice "
                        + evidencias.get(PROCEDENCIA), "INDICE_DISTINTO", PROCEDENCIA);
            }
        } catch (NoSuchFileException | ArchivosRevision.HuellaDistinta error) {
            lecturaCanal = Instant.now();
            evidencias.remove(PROCEDENCIA);
            medida.paso(3, REFUTADA, "Falta la copia comprometida o difiere de la huella de recepción.",
                "COPIA_NO_DISPONIBLE", ARCHIVO);
        } catch (IOException | DataAccessException error) {
            errorCanal = true;
            medida.paso(3, ERROR, "Se interrumpió la consulta del canal del propietario.", "CANAL_LECTURA", ARCHIVO);
        }
    }
}
