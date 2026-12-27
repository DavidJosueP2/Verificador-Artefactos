package ec.edu.uta.verificador.verificacion.infraestructura;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import ec.edu.uta.verificador.verificacion.aplicacion.ArchivosRevision;
import ec.edu.uta.verificador.verificacion.aplicacion.ContratoConstruccion;
import ec.edu.uta.verificador.verificacion.dominio.Entrega;
import ec.edu.uta.verificador.verificacion.dominio.RegistroConstruccion;
import ec.edu.uta.verificador.verificacion.dominio.Resultado;
import ec.edu.uta.verificador.verificacion.dominio.VerificacionControl.Estado;
import ec.edu.uta.verificador.verificacion.infraestructura.RegistroEvaluaciones.Medicion;

import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static ec.edu.uta.verificador.github.aplicacion.FirmaDeConstruccion.SBOM_WORKSPACE;
import static ec.edu.uta.verificador.verificacion.dominio.RegistroConstruccion.ARCHIVO;
import static ec.edu.uta.verificador.verificacion.dominio.Resultado.Control.*;
import static ec.edu.uta.verificador.verificacion.dominio.VerificacionControl.Estado.*;
import static ec.edu.uta.verificador.verificacion.infraestructura.DiscoEvidencias.PERFIL;
import static ec.edu.uta.verificador.verificacion.infraestructura.DiscoEvidencias.PROCEDENCIA;

/** Evalúa el contrato documentado, la atribución de los campos y la cobertura observada. */
final class EvaluarContratoConstruccion {
    private static final String CONTRATO = ContratoConstruccion.ARCHIVO;
    private static final String DEFINICION = "/predicate/buildDefinition";
    private final ArchivosRevision archivos;
    private final ObjectMapper json;
    private final RegistroEvaluaciones registro;
    private final Entrega entrega;
    private final PerfilVerificacion perfil;
    private EvaluarConstruccion construccion;
    private RegistroConstruccion trabajo;
    private JsonNode declaracion;
    private JsonNode contrato;
    private Estado estadoContrato;
    private String detalleContrato;
    private Boolean formaConocida;
    private List<Resultado> resultados;
    private Map<String, String> evidencias;

    EvaluarContratoConstruccion(ArchivosRevision archivos, ObjectMapper json, RegistroEvaluaciones registro,
                                Entrega entrega, PerfilVerificacion perfil) {
        this.archivos = archivos;
        this.json = json;
        this.registro = registro;
        this.entrega = entrega;
        this.perfil = perfil;
    }

    void evaluar(EvaluarConstruccion construccion, JsonNode declaracion, List<Resultado> resultados,
                 Map<String, String> evidencias) {
        this.construccion = construccion;
        this.trabajo = construccion.registroTrabajo();
        this.declaracion = declaracion;
        this.resultados = resultados;
        this.evidencias = evidencias;
        if (perfil.exige(CONTRATO_INICIO)) resultados.add(contratoInicio());
        if (perfil.exige(VALORES_INTERNOS)) resultados.add(valoresInternos());
        if (perfil.exige(AUTORIDAD_EMISION)) resultados.add(autoridadEmision());
        if (perfil.exige(TRANSPARENCIA_CAMPOS)) resultados.add(transparencia());
        if (perfil.exige(PRODUCTOS_SECUNDARIOS)) resultados.add(productosSecundarios());
        if (perfil.exige(AUTORIA_CAMPOS)) resultados.add(autoria());
        if (perfil.exige(COMPLETITUD)) resultados.add(completitud());
    }

    private void consultarContrato() {
        if (estadoContrato != null) return;
        if (trabajo == null || trabajo.sha256Contrato == null || trabajo.versionContrato == null) {
            estadoContrato = INDETERMINADA;
            detalleContrato = "Falta la referencia versionada del contrato de la ejecución.";
            return;
        }
        if (!ContratoConstruccion.VERSION.equals(trabajo.versionContrato)) {
            estadoContrato = INDETERMINADA;
            detalleContrato = "No está disponible la edición " + trabajo.versionContrato + " del contrato.";
            return;
        }
        try {
            byte[] bytes = archivos.leerConstancia(entrega.id, CONTRATO, trabajo.sha256Contrato);
            if (!Arrays.equals(bytes, ContratoConstruccion.documento())) {
                estadoContrato = REFUTADA;
                detalleContrato = "La copia fijada difiere de la edición publicada del contrato.";
                evidencias.put(CONTRATO, trabajo.sha256Contrato);
                return;
            }
            contrato = json.readTree(bytes);
            evidencias.put(CONTRATO, trabajo.sha256Contrato);
            if (contrato == null || !contrato.isObject()) throw new IOException("Contrato ilegible.");
            boolean corresponde = trabajo.versionContrato.equals(contrato.path("version").asText())
                && perfil.tipo.equals(contrato.path("buildType").asText())
                && perfil.constructor.equals(contrato.path("builder").asText())
                && ("/verificaciones" + ContratoConstruccion.RUTA).equals(contrato.path("ruta").asText());
            estadoContrato = corresponde ? ACREDITADA : REFUTADA;
            detalleContrato = "Tipo " + contrato.path("buildType").asText() + " · edición "
                + trabajo.versionContrato + " · SHA-256 " + trabajo.sha256Contrato;
        } catch (NoSuchFileException error) {
            estadoContrato = INDETERMINADA;
            detalleContrato = "Falta la copia del contrato fijado en la emisión.";
        } catch (ArchivosRevision.HuellaDistinta error) {
            estadoContrato = REFUTADA;
            detalleContrato = "La huella del contrato conservado difiere del registro de emisión.";
        } catch (IOException error) {
            estadoContrato = ERROR;
            detalleContrato = "No se pudo consultar el contrato de construcción.";
        }
    }

    private boolean preparar(Medicion medida) {
        consultarContrato();
        if (!construccion.preparar(medida, true)) return false;
        medida.paso(2, estadoContrato, detalleContrato, estadoContrato == ACREDITADA ? null : "CONTRATO_NO_ACREDITADO",
            evidencias.containsKey(CONTRATO) ? CONTRATO : ARCHIVO);
        return estadoContrato == ACREDITADA;
    }

    private JsonNode esquema() {
        return contrato.path("esquemaDeclaracion");
    }

    private boolean formaConocida() {
        if (formaConocida == null) formaConocida = EsquemaProcedencia.coincide(declaracion, esquema(), false);
        return formaConocida;
    }

    private JsonNode esquemaParametro(String nombre) {
        return esquema().at("/properties/predicate/properties/buildDefinition/properties/" + nombre);
    }

    private JsonNode definicion() {
        return declaracion.at(DEFINICION);
    }

    private Resultado contratoInicio() {
        Medicion medida = registro.medir(CONTRATO_INICIO, 4);
        if (preparar(medida)) {
            JsonNode inicio = contrato.path("inicio");
            boolean documentado = contrato.path("descripcion").isTextual()
                && !contrato.path("descripcion").asText().isEmpty()
                && inicio.path("operaciones").isArray() && inicio.path("operaciones").size() > 0
                && !inicio.path("entrada").asText().isEmpty()
                && inicio.path("maxComponentes").asInt() == 12
                && "/api/constructor/{id}/resultado".equals(inicio.path("canalResultado").asText())
                && EsquemaProcedencia.coincide(contrato.at("/ejemplo/declaracion"), esquema(), true);
            medida.comprobar(3, documentado, "Esquemas, instrucciones de inicio, entrada y ejemplo de la edición "
                + contrato.path("version").asText() + " · resolución local " + contrato.path("ruta").asText(),
                "DOCUMENTACION_INSUFICIENTE", CONTRATO);
            JsonNode externos = definicion().path("externalParameters");
            JsonNode internos = definicion().path("internalParameters");
            Set<String> colisiones = nombres(externos);
            colisiones.retainAll(nombres(internos));
            if (!perfil.tipo.equals(definicion().path("buildType").asText()) || !colisiones.isEmpty()
                    || !EsquemaProcedencia.coincide(externos, esquemaParametro("externalParameters"), true)
                    || !EsquemaProcedencia.coincide(internos, esquemaParametro("internalParameters"), true)
                    || !externos.equals(perfil.parametros)) {
                medida.paso(4, REFUTADA, "La entrada declarada contradice los esquemas o los valores autorizados. Colisiones "
                    + colisiones, "INTERFAZ_DISTINTA", PROCEDENCIA);
            } else {
                contrastes(medida, 4, "Parámetros externos autorizados y esquema interno compatible, sin colisiones.",
                    INVOCACION, PARAMETROS, PROCESO);
            }
        }
        return medida.concluir("El tipo de construcción tiene una definición versionada que explica la puesta en marcha y sus entradas.");
    }

    private Resultado valoresInternos() {
        Medicion medida = registro.medir(VALORES_INTERNOS, 4);
        if (preparar(medida)) {
            JsonNode clasificacion = contrato.path("clasificacion");
            JsonNode externos = definicion().path("externalParameters");
            JsonNode internos = definicion().path("internalParameters");
            boolean clasificados = nombres(externos).equals(nombres(clasificacion.path("externos")))
                && nombres(internos).equals(nombres(clasificacion.path("internos")))
                && !clasificacion.path("configuracionEnFuente").asText().isEmpty()
                && !clasificacion.path("valoresOperativos").asText().isEmpty();
            medida.comprobar(3, clasificados, "Entradas clasificadas: " + externos.size() + " externas y "
                + internos.size() + " internas. Configuración de construcción incluida en la fuente Git.",
                "CLASIFICACION_DISTINTA", CONTRATO);
            if (trabajo.recibo == null || trabajo.recibo.ejecucion == null || trabajo.recibo.ejecucion.length == 0) {
                medida.paso(4, INDETERMINADA, "Falta el registro de módulos para justificar sus valores.",
                    "SIN_EJECUCION", ARCHIVO);
            } else {
                boolean coherente = clasificacion.at("/constantes/ejecutor").asText().equals(internos.path("ejecutor").asText());
                boolean incompleto = false;
                for (RegistroConstruccion.Modulo modulo : trabajo.recibo.ejecucion) {
                    if (modulo == null || modulo.gestores == null) {
                        incompleto = true;
                        continue;
                    }
                    coherente &= clasificacion.at("/constantes/red").asText().equals(modulo.red)
                        && (modulo.gestores.length == 0 ? modulo.plan == null
                            : modulo.plan != null && modulo.plan.matches("[a-f0-9]{64}"));
                }
                if (!coherente) {
                    medida.paso(4, REFUTADA, "La red, el ejecutor o el plan registrado contradicen las categorías documentadas.",
                        "VALORES_INTERNOS_DISTINTOS", ARCHIVO);
                } else if (incompleto) {
                    medida.paso(4, INDETERMINADA, "Falta identificar los gestores de algún módulo.", "PLAN_INCOMPLETO", ARCHIVO);
                } else {
                    contrastes(medida, 4, "Constantes de plataforma y planes vinculados a los módulos: "
                        + trabajo.recibo.ejecucion.length + ".", CONTRATO_INICIO, PROCESO, RESOLUCION, INVOCACION);
                }
            }
        }
        return medida.concluir("Los valores internos, constantes y referencias implícitas están clasificados y contrastados.");
    }

    private Resultado autoridadEmision() {
        Medicion medida = registro.medir(AUTORIDAD_EMISION, 4);
        if (preparar(medida)) {
            RegistroConstruccion.Emision evento = trabajo.emision;
            JsonNode autoridad = contrato.path("autoridad");
            if (evento == null || evento.autoridad == null || evento.canal == null || evento.trabajo == null) {
                medida.paso(3, INDETERMINADA, "Falta el registro de autoridad y canal de emisión.",
                    "SIN_AUTORIDAD_EMISION", ARCHIVO);
            } else {
                medida.comprobar(3, entrega.id.equals(evento.trabajo)
                        && contrato.path("builder").asText().equals(evento.emisor)
                        && autoridad.path("emisor").asText().equals(evento.autoridad)
                        && autoridad.path("canal").asText().equals(evento.canal)
                        && !autoridad.path("perimetro").asText().isEmpty(),
                    evento.autoridad + " · " + evento.canal + " · " + evento.emisor + " · trabajo " + evento.trabajo,
                    "AUTORIDAD_DISTINTA", ARCHIVO);
            }
            if (trabajo.recibo == null || trabajo.recibo.trabajo == null || trabajo.idFuente == null) {
                medida.paso(4, INDETERMINADA, "Falta la referencia del receptor o de la fuente de la plataforma.",
                    "SIN_RECEPCION_AUTORIZADA", ARCHIVO);
            } else if (!entrega.id.equals(trabajo.recibo.trabajo) || trabajo.repositorio != trabajo.idFuente) {
                medida.paso(4, REFUTADA, "El recibo o la identidad de fuente pertenece a otra ejecución.",
                    "RECEPCION_AJENA", ARCHIVO);
            } else {
                contrastes(medida, 4, "Emisión autenticada y datos cotejados con la cola, producto y recibo del worker.",
                    EMISION, ORIGEN, RESOLUCION, PRODUCTO);
            }
        }
        return medida.concluir("El servicio generó la procedencia a partir de la recepción autenticada y los datos de plataforma.");
    }

    private Resultado transparencia() {
        Medicion medida = registro.medir(TRANSPARENCIA_CAMPOS, 4);
        if (preparar(medida)) {
            JsonNode campos = contrato.path("campos");
            boolean documentado = campos.isObject() && !campos.isEmpty()
                && contrato.at("/extensiones/admitidas").isArray()
                && !contrato.at("/extensiones/politica").asText().isEmpty()
                && formaConocida();
            for (JsonNode campo : campos) {
                documentado &= !campo.path("origen").asText().isEmpty()
                    && !campo.path("autoridad").asText().isEmpty()
                    && !campo.path("significado").asText().isEmpty();
            }
            medida.comprobar(3, documentado, "Campos documentados " + campos.size()
                + " · extensiones admitidas " + contrato.at("/extensiones/admitidas").size(),
                "ORIGEN_SIN_DOCUMENTAR", CONTRATO);
            if (trabajo.origenCampos == null) {
                medida.paso(4, INDETERMINADA, "Falta el registro de origen de los campos del mensaje.",
                    "SIN_ORIGEN_CAMPOS", ARCHIVO);
            } else {
                Set<String> presentes = camposPresentes();
                Set<String> faltantes = new LinkedHashSet<>(presentes);
                faltantes.removeAll(trabajo.origenCampos.keySet());
                Set<String> distintos = new LinkedHashSet<>();
                for (Map.Entry<String, String> observado : trabajo.origenCampos.entrySet()) {
                    if (!presentes.contains(observado.getKey())
                            || !campos.path(observado.getKey()).path("origen").asText().equals(observado.getValue())) {
                        distintos.add(observado.getKey());
                    }
                }
                if (!distintos.isEmpty()) {
                    medida.paso(4, REFUTADA, "Orígenes contradictorios " + distintos, "ORIGEN_DISTINTO", ARCHIVO);
                } else if (!faltantes.isEmpty()) {
                    medida.paso(4, INDETERMINADA, "Campos sin origen registrado " + faltantes, "ORIGEN_PARCIAL", ARCHIVO);
                } else {
                    contrastes(medida, 4, "Origen grabado para los " + presentes.size()
                        + " grupos de campos presentes, de acuerdo con la documentación.", AUTORIDAD_EMISION);
                }
            }
        }
        return medida.concluir("La documentación distingue los orígenes y corresponde a los campos registrados al emitir.");
    }

    private Resultado productosSecundarios() {
        Medicion medida = registro.medir(PRODUCTOS_SECUNDARIOS, 4);
        if (preparar(medida)) {
            JsonNode criterio = contrato.path("productosSecundarios").path(SBOM_WORKSPACE);
            boolean previsto = !criterio.path("finalidad").asText().isEmpty()
                && !criterio.path("reconstruccion").asText().isEmpty()
                && "sha256".equals(criterio.path("algoritmo").asText())
                && "antes-del-comando".equals(criterio.path("momento").asText());
            medida.comprobar(3, previsto, "Producto previsto: " + SBOM_WORKSPACE
                + " · " + criterio.path("finalidad").asText() + " · " + criterio.path("reconstruccion").asText(),
                "PRODUCTO_SIN_JUSTIFICACION", CONTRATO);
            JsonNode secundarios = declaracion.at("/predicate/runDetails/byproducts");
            String observada = evidencias.get(SBOM_WORKSPACE);
            String worker = trabajo.recibo == null ? null : trabajo.recibo.sha256SbomWorkspace;
            String momento = trabajo.recibo == null ? null : trabajo.recibo.momentoSbom;
            if (secundarios.isArray() && (secundarios.size() > 1 || secundarios.size() == 1
                    && !SBOM_WORKSPACE.equals(secundarios.at("/0/name").asText()))) {
                medida.paso(4, REFUTADA, "Existe un producto secundario distinto de la evidencia prevista.",
                    "PRODUCTO_SECUNDARIO_AJENO", PROCEDENCIA);
            } else if (trabajo.recibo != null && trabajo.recibo.trabajo != null
                    && !entrega.id.equals(trabajo.recibo.trabajo)) {
                medida.paso(4, REFUTADA, "El recibo del SBOM pertenece a otro trabajo.",
                    "RECIBO_SBOM_AJENO", ARCHIVO);
            } else if (worker != null && (!secundarios.isArray() || secundarios.size() == 0
                    || !worker.equals(secundarios.at("/0/digest/sha256").asText())
                    || trabajo.sha256SbomWorkspace != null && !worker.equals(trabajo.sha256SbomWorkspace)
                    || observada != null && !worker.equals(observada)
                    || momento != null && !criterio.path("momento").asText().equals(momento))) {
                medida.paso(4, REFUTADA, "El descriptor, el momento o la huella difiere del recibido del worker.",
                    "PRODUCTO_SECUNDARIO_DISTINTO", ARCHIVO);
            } else if (worker == null || trabajo.recibo.trabajo == null || trabajo.sha256SbomWorkspace == null || observada == null || momento == null) {
                medida.paso(4, INDETERMINADA, "Falta el SBOM o su constancia contemporánea de preparación y recepción.",
                    "SIN_REFERENCIA_SBOM", ARCHIVO);
            } else {
                Estado estadoEmision = estadoContraste(EMISION.id);
                medida.paso(4, estadoEmision, SBOM_WORKSPACE + " · " + momento + " · SHA-256 " + observada
                    + " · coincide con el recibo y el descriptor firmado. Emisión " + estadoEmision,
                    estadoEmision == ACREDITADA ? null : "EMISION_NO_ACREDITADA", SBOM_WORKSPACE);
            }
        }
        return medida.concluir("El producto secundario conservado tiene finalidad documentada y un vínculo verificable con la ejecución.");
    }

    private Resultado autoria() {
        Medicion medida = registro.medir(AUTORIA_CAMPOS, 4);
        if (preparar(medida)) {
            if (!formaConocida()) {
                medida.paso(3, REFUTADA, "Hay campos o valores fuera de la representación documentada.",
                    "CAMPO_NO_ADMITIDO", PROCEDENCIA);
            } else {
                contrastes(medida, 3, "Representación conocida, evento autorizado y origen documentado.",
                    AUTORIDAD_EMISION, TRANSPARENCIA_CAMPOS);
            }
            Set<String> controles = new LinkedHashSet<>();
            boolean definidos = true;
            for (String ruta : camposPresentes()) {
                JsonNode referencias = contrato.path("campos").path(ruta).path("contrastes");
                if (!referencias.isArray() || referencias.isEmpty()) definidos = false;
                for (JsonNode referencia : referencias) controles.add(referencia.asText());
            }
            if (!definidos || controles.isEmpty()) {
                medida.paso(4, INDETERMINADA, "Falta el contraste previsto de uno o más campos.", "SIN_CONTRASTE_CAMPO", CONTRATO);
            } else {
                contrastes(medida, 4, "Contrastes previstos para " + camposPresentes().size()
                    + " grupos de campos: " + controles + ".", controles);
            }
        }
        return medida.concluir("Los campos emitidos tienen atribución y contraste bajo el contrato documentado del servicio.");
    }

    private Resultado completitud() {
        Medicion medida = registro.medir(COMPLETITUD, 4);
        if (preparar(medida)) {
            Set<String> omitidos = new LinkedHashSet<>();
            contrato.path("campos").fields().forEachRemaining(campo -> {
                boolean esperado;
                switch (campo.getValue().path("condicion").asText()) {
                    case "si-hay-inicio": esperado = trabajo.iniciadaEn != null; break;
                    case "si-hay-recepcion": esperado = trabajo.recibidaEn != null; break;
                    case "si-hay-sbom": esperado = trabajo.sha256SbomWorkspace != null
                        || trabajo.recibo != null && trabajo.recibo.sha256SbomWorkspace != null; break;
                    default: esperado = true;
                }
                if (esperado && declaracion.at(campo.getKey()).isMissingNode()) omitidos.add(campo.getKey());
            });
            boolean completa = omitidos.isEmpty() && EsquemaProcedencia.coincide(declaracion, esquema(), true);
            medida.comprobar(3, completa, completa ? "Las categorías y los campos previstos para esta ejecución están representados."
                : "Campos previstos omitidos o estructura incompleta: " + omitidos, "COBERTURA_INCOMPLETA", PROCEDENCIA);
            if (trabajo.recibo == null || trabajo.recibo.ejecucion == null || trabajo.iniciadaEn == null
                    || trabajo.recibidaEn == null || trabajo.sha256SbomWorkspace == null) {
                medida.paso(4, INDETERMINADA, "Faltan observaciones contemporáneas de módulos, tiempos o SBOM.",
                    "SIN_REFERENCIA_COBERTURA", ARCHIVO);
            } else {
                contrastes(medida, 4, "Cobertura de fuente, salida, parámetros, ejecución, recursos y producto secundario observables.",
                    RESOLUCION, PRODUCTO, INVOCACION, PROCESO, DEPENDENCIAS, METADATOS, PRODUCTOS_SECUNDARIOS);
            }
        }
        return medida.concluir("La declaración cubre las categorías observadas y exigidas por el contrato local.");
    }

    private Set<String> camposPresentes() {
        Set<String> presentes = new LinkedHashSet<>();
        contrato.path("campos").fieldNames().forEachRemaining(ruta -> {
            if (!declaracion.at(ruta).isMissingNode()) presentes.add(ruta);
        });
        return presentes;
    }

    private static Set<String> nombres(JsonNode objeto) {
        Set<String> nombres = new LinkedHashSet<>();
        objeto.fieldNames().forEachRemaining(nombres::add);
        return nombres;
    }

    private void contrastes(Medicion medida, int paso, String favorable, Resultado.Control... controles) {
        Set<String> ids = new LinkedHashSet<>();
        for (Resultado.Control c : controles) ids.add(c.id);
        contrastes(medida, paso, favorable, ids);
    }

    private Estado estadoContraste(String id) {
        Resultado previo = resultados.stream().filter(r -> id.equals(r.id)).findFirst().orElse(null);
        if (previo == null) return INDETERMINADA;
        switch (previo.estado) {
            case ACREDITADO: return ACREDITADA;
            case REFUTADO: return REFUTADA;
            case ERROR: return ERROR;
            default: return INDETERMINADA;
        }
    }

    private void contrastes(Medicion medida, int paso, String favorable, Set<String> controles) {
        Estado estado = ACREDITADA;
        Set<String> pendientes = new LinkedHashSet<>();
        for (String id : controles) {
            Estado previo = estadoContraste(id);
            if (previo != ACREDITADA) {
                pendientes.add(id);
                if (previo == REFUTADA) estado = REFUTADA;
                else if (estado != REFUTADA && previo == ERROR) estado = ERROR;
                else if (estado == ACREDITADA) estado = INDETERMINADA;
            }
        }
        medida.paso(paso, estado, pendientes.isEmpty() ? favorable : "Contrastes pendientes o contradictorios " + pendientes,
            pendientes.isEmpty() ? null : "CONTRASTE_NO_ACREDITADO", ARCHIVO);
    }
}
