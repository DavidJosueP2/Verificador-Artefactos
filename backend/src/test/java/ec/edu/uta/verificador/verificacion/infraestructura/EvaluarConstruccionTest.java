package ec.edu.uta.verificador.verificacion.infraestructura;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import ec.edu.uta.verificador.github.aplicacion.RepositorioConstrucciones;
import ec.edu.uta.verificador.verificacion.dominio.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static ec.edu.uta.verificador.verificacion.dominio.Resultado.Control.*;
import static ec.edu.uta.verificador.verificacion.dominio.Resultado.Estado.*;
import static ec.edu.uta.verificador.verificacion.infraestructura.DiscoEvidencias.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Casos sintéticos posteriores a la autenticación. CanalConstructorTest cubre la firma real. */
class EvaluarConstruccionTest {
    @TempDir Path temporal;
    private final ObjectMapper json = new ObjectMapper();
    private final Entrega entrega = new Entrega(UUID.randomUUID(), "entrega.zip");
    private final RegistroConstruccion trabajo = new RegistroConstruccion();
    private final RepositorioConstrucciones cola = mock(RepositorioConstrucciones.class);
    private final ObjectNode declaracion = json.createObjectNode();
    private final ObjectNode predicado = declaracion.putObject("predicate");
    private final ObjectNode definicion = predicado.putObject("buildDefinition");
    private final ObjectNode detalles = predicado.putObject("runDetails");
    private final ObjectNode metadata = detalles.putObject("metadata");
    private final Map<String, String> politica = new HashMap<>();
    private final String huella = String.join("", Collections.nCopies(64, "a"));
    private DiscoEvidencias disco;
    private Path archivo;
    private boolean autenticada = true;
    private boolean preparar = true;

    @BeforeEach
    void sintetico() throws Exception {
        disco = spy(new DiscoEvidencias(temporal.toString(), json));
        Files.createDirectory(disco.carpeta(entrega.id));
        archivo = disco.evidencia(entrega.id, RegistroConstruccion.ARCHIVO);
        trabajo.trabajo = entrega.id;
        trabajo.proyecto = UUID.randomUUID();
        trabajo.entrega = entrega.id;
        trabajo.producto = entrega.nombre;
        trabajo.repositorio = 12;
        trabajo.idFuente = 12L;
        trabajo.nombreFuente = "prueba/portal";
        trabajo.revision = huella.substring(0, 40);
        trabajo.commitFuente = trabajo.revision;
        trabajo.sha256Fuente = huella;
        trabajo.sha256Producto = huella;
        trabajo.iniciadaEn = "2026-01-01T10:00:00Z";
        trabajo.recibidaEn = "2026-01-01T10:01:00Z";
        trabajo.recibo = new RegistroConstruccion.Recibo();
        trabajo.recibo.trabajo = entrega.id;
        trabajo.recibo.sha256Producto = huella;
        trabajo.recibo.sha256Fuente = huella;
        trabajo.recibo.sha256Salidas = hex(digest().digest("dist".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        politica.put("repository", trabajo.nombreFuente);
        politica.put("outputs", "dist");
        declaracion.putArray("subject").addObject().put("name", entrega.nombre).putObject("digest").put("sha256", huella);
        detalles.putObject("builder").put("id", "urn:constructor");
        metadata.put("invocationId", "urn:uuid:" + entrega.id);
        definicion.put("buildType", "urn:tipo").putObject("externalParameters")
            .put("repository", trabajo.nombreFuente).put("revision", trabajo.revision).put("ref", "refs/heads/main");
        definicion.putArray("resolvedDependencies").addObject().put("uri", "git+https://github.com/prueba/portal")
            .putObject("digest").put("gitCommit", trabajo.revision);
        json.writeValue(disco.evidencia(entrega.id, ARCHIVO_INVENTARIO).toFile(),
            Collections.singletonList(Collections.singletonMap("ruta", "dist/web.js")));
        when(cola.propietario(entrega.id)).thenReturn(Optional.of(75L));
    }

    private Informe evaluar() throws Exception {
        Path procedencia = disco.evidencia(entrega.id, PROCEDENCIA);
        if (preparar) {
            json.writeValue(procedencia.toFile(), declaracion);
            trabajo.sha256Procedencia = sha256(procedencia);
            json.writeValue(archivo.toFile(), trabajo);
        }
        ContextoConfianza contexto = new ContextoConfianza("", "", "urn:constructor", "urn:tipo",
            politica, huella).conRegistro(Files.isRegularFile(archivo) ? sha256(archivo) : huella);
        PerfilVerificacion perfil = new PerfilVerificacion(json, "", "", "", "", "").para(contexto, json);
        List<Resultado> resultados = new ArrayList<>();
        for (Resultado.Control control : Informe.obligatorios(PerfilVerificacion.VERSION_INTERNA)) {
            resultados.add(new Resultado(control, control == FIRMA && !autenticada ? INDETERMINADO : ACREDITADO, "Base sintética"));
        }
        RegistroEvaluaciones registro = new RegistroEvaluaciones(entrega, huella);
        Map<String, String> archivos = new HashMap<>();
        if (Files.exists(procedencia)) archivos.put(PROCEDENCIA, sha256(procedencia));
        new EvaluarConstruccion(disco, cola, json, registro, entrega, perfil).evaluar(declaracion, huella, resultados, archivos);
        return new Informe(perfil.version(), huella, resultados, archivos, registro.evaluaciones);
    }

    private void comprobar(Resultado.Control control, Resultado.Estado esperado) throws Exception {
        Informe informe = evaluar();
        EvaluacionControl dato = informe.evaluaciones().stream().filter(e -> control.id.equals(e.id)).findFirst().get();
        assertEquals(esperado, dato.estado, dato.detalle);
        assertEquals(esperado, informe.controles.stream().filter(c -> c.id.equals(control.id)).findFirst().get().estado);
    }

    @Test void cadaVersionExigeSuConjuntoCompletoSinDuplicados() throws Exception {
        List<Resultado> controles = new ArrayList<>(evaluar().controles);
        assertEquals(15, controles.size());
        assertEquals(Informe.Decision.SATISFACE_PERFIL, decidir(Informe.SPRING_V2, controles));
        controles.remove(14);
        assertEquals(Informe.Decision.NO_DETERMINADA, decidir(Informe.INTERNO_V2, controles));
        controles.add(controles.get(0));
        assertEquals(Informe.Decision.NO_DETERMINADA, decidir(Informe.INTERNO_V2, controles));
        controles = new ArrayList<>(controles.subList(0, 10));
        assertEquals(Informe.Decision.SATISFACE_PERFIL, decidir(PerfilVerificacion.VERSION_INTERNA, controles));
        assertEquals(Informe.Decision.NO_DETERMINADA, decidir(Informe.INTERNO_V2, controles));
        controles.add(controles.get(0));
        assertEquals(Informe.Decision.NO_DETERMINADA, decidir(PerfilVerificacion.VERSION_INTERNA, controles));
        controles.set(0, new Resultado(ENVASE, REFUTADO, "Contradicción sintética"));
        assertEquals(Informe.Decision.NO_SATISFACE_PERFIL, decidir(Informe.INTERNO_V2, controles));
    }

    private Informe.Decision decidir(String version, List<Resultado> controles) {
        return new Informe(version, huella, controles, Collections.emptyMap()).decision;
    }

    @Test void ningunPasoObligatorioSePuedeOmitir() {
        RegistroEvaluaciones registro = new RegistroEvaluaciones(entrega, huella);
        RegistroEvaluaciones.Medicion medida = registro.medir(METADATOS, 3);
        medida.comprobar(1, true, "Caso sintético", null, null);
        medida.paso(3, VerificacionControl.Estado.NO_APLICA, "Sin fechas", null, null);
        assertEquals(INDETERMINADO, medida.concluir("Favorable").estado);
    }

    @Test void favorableYFechasOpcionales() throws Exception {
        Informe informe = evaluar();
        assertEquals(Informe.Decision.SATISFACE_PERFIL, informe.decision);
        assertEquals(VerificacionControl.Estado.NO_APLICA, informe.evaluaciones().get(2).verificaciones.get(2).estado);
        metadata.put("startedOn", trabajo.iniciadaEn).put("finishedOn", trabajo.recibidaEn);
        comprobar(METADATOS, ACREDITADO);
    }

    @Test void politicaDeOrigenYConstructorSonNecesarios() throws Exception {
        detalles.with("builder").put("id", "urn:otro");
        comprobar(ORIGEN, REFUTADO);
        detalles.with("builder").put("id", "urn:constructor");
        definicion.with("externalParameters").put("repository", "otro/portal");
        comprobar(ORIGEN, REFUTADO);
        politica.remove("repository");
        comprobar(ORIGEN, INDETERMINADO);
    }

    @Test void mismaRamaConOtraResolucionORecibo() throws Exception {
        trabajo.commitFuente = String.join("", Collections.nCopies(40, "b"));
        comprobar(RESOLUCION, REFUTADO);
        trabajo.commitFuente = trabajo.revision;
        ((ObjectNode) definicion.at("/resolvedDependencies/0")).put("uri", "git+https://github.com/otro/portal");
        comprobar(RESOLUCION, REFUTADO);
        ((ObjectNode) definicion.at("/resolvedDependencies/0")).put("uri", "git+https://github.com/prueba/portal");
        trabajo.recibo.sha256Fuente = "otra";
        comprobar(RESOLUCION, REFUTADO);
        trabajo.recibo.sha256Fuente = huella;
        definicion.withArray("resolvedDependencies").add(definicion.at("/resolvedDependencies/0").deepCopy());
        comprobar(RESOLUCION, REFUTADO);
        definicion.remove("resolvedDependencies");
        comprobar(RESOLUCION, INDETERMINADO);
    }

    @Test void otraInvocacionAunqueElProductoSeaIdentico() throws Exception {
        metadata.put("invocationId", "urn:uuid:" + UUID.randomUUID());
        comprobar(METADATOS, REFUTADO);
        comprobar(PRODUCTO, REFUTADO);
        comprobar(DISPONIBILIDAD, REFUTADO);
        metadata.put("invocationId", "invalido");
        comprobar(METADATOS, REFUTADO);
        metadata.remove("invocationId");
        comprobar(METADATOS, INDETERMINADO);
        metadata.put("invocationId", "urn:uuid:" + entrega.id).put("startedOn", trabajo.recibidaEn);
        comprobar(METADATOS, REFUTADO);
    }

    @Test void salidasYSujetoExigenRegistroPropio() throws Exception {
        trabajo.recibo.trabajo = UUID.randomUUID();
        comprobar(PRODUCTO, REFUTADO);
        trabajo.recibo.trabajo = entrega.id;
        trabajo.recibo.sha256Producto = "alterado";
        comprobar(PRODUCTO, REFUTADO);
        trabajo.recibo.sha256Producto = huella;
        politica.remove("outputs");
        comprobar(PRODUCTO, INDETERMINADO);
        politica.put("outputs", "dist");
        declaracion.withArray("subject").add(declaracion.at("/subject/0").deepCopy());
        comprobar(PRODUCTO, REFUTADO);
    }

    @Test void elInventarioPuedeRefutarUnaSalidaAunConRecibo() throws Exception {
        Path inventario = disco.evidencia(entrega.id, ARCHIVO_INVENTARIO);
        json.writeValue(inventario.toFile(), Collections.singletonList(Collections.singletonMap("ruta", "dist-otro/web.js")));
        comprobar(PRODUCTO, REFUTADO);
        Files.delete(inventario);
        comprobar(PRODUCTO, ERROR);
    }

    @Test void faltanElCommitDeDescargaYElReciboDeUnWorkerAnterior() throws Exception {
        trabajo.commitFuente = null;
        comprobar(RESOLUCION, INDETERMINADO);
        trabajo.recibo = null;
        comprobar(PRODUCTO, INDETERMINADO);
    }

    @Test void canalDistingueOtraRevisionAusenciaAlteracionYFallo() throws Exception {
        trabajo.entrega = UUID.randomUUID();
        comprobar(DISPONIBILIDAD, REFUTADO);
        trabajo.entrega = entrega.id;
        when(cola.propietario(entrega.id)).thenReturn(Optional.empty());
        comprobar(DISPONIBILIDAD, INDETERMINADO);
        when(cola.propietario(entrega.id)).thenReturn(Optional.of(75L));
        preparar = false;
        Path ruta = disco.evidencia(entrega.id, PROCEDENCIA);
        Files.write(ruta, new byte[]{9});
        comprobar(DISPONIBILIDAD, REFUTADO);
        Files.delete(ruta);
        comprobar(DISPONIBILIDAD, REFUTADO);
        doThrow(new IOException()).when(disco).leerConstancia(eq(entrega.id), eq(PROCEDENCIA), anyString());
        comprobar(DISPONIBILIDAD, ERROR);
    }

    @Test void erroresYPrecondicionesDeLosCincoControles() throws Exception {
        autenticada = false;
        assertTrue(evaluar().evaluaciones().stream().allMatch(e -> e.estado == INDETERMINADO));
        autenticada = true;
        preparar = false;
        Files.delete(archivo);
        assertTrue(evaluar().evaluaciones().stream().allMatch(e -> e.estado == INDETERMINADO));
        doThrow(new IOException()).when(disco).leerConstancia(eq(entrega.id), eq(RegistroConstruccion.ARCHIVO), anyString());
        Informe informe = evaluar();
        assertTrue(informe.evaluaciones().stream().allMatch(e -> e.estado == ERROR));
        assertEquals(Informe.Decision.NO_DETERMINADA, informe.decision);
    }
}
