package ec.edu.uta.verificador.github.aplicacion;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import ec.edu.uta.verificador.github.dominio.Construccion;
import ec.edu.uta.verificador.github.dominio.ProyectoGithub;
import ec.edu.uta.verificador.verificacion.aplicacion.ArchivosRevision;
import ec.edu.uta.verificador.verificacion.aplicacion.EvaluadorEntrega;
import ec.edu.uta.verificador.verificacion.aplicacion.RepositorioRevisiones;
import ec.edu.uta.verificador.verificacion.aplicacion.RevisarEntrega;
import ec.edu.uta.verificador.verificacion.aplicacion.VistaRevision;
import ec.edu.uta.verificador.verificacion.dominio.ContextoConfianza;
import ec.edu.uta.verificador.verificacion.dominio.Entrega;
import ec.edu.uta.verificador.verificacion.dominio.Estado;
import ec.edu.uta.verificador.verificacion.dominio.Resultado;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.io.InputStream;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

class ConstruirEnServidorTest {
    private static final String SHA = "0123456789abcdef0123456789abcdef01234567";
    private final ObjectMapper json = new ObjectMapper();
    private final RepositorioConstrucciones cola = mock(RepositorioConstrucciones.class);
    private final RepositorioGithub proyectos = mock(RepositorioGithub.class);
    private final ArchivosRevision archivos = mock(ArchivosRevision.class);
    private final RepositorioRevisiones informes = mock(RepositorioRevisiones.class);
    private final GithubRemoto github = mock(GithubRemoto.class);
    private final RevisarEntrega revisiones = new RevisarEntrega(
        informes, archivos, mock(EvaluadorEntrega.class));
    private final ConstruirEnServidor servicio = new ConstruirEnServidor(
        cola, proyectos, github, revisiones, json);
    private final ProyectoGithub proyecto = new ProyectoGithub(UUID.randomUUID(), 1, 2, 3, "eeasa/portal",
        "Portal", 0, "eeasa-entrega-{intento}", true, "npm run build", "dist/portal");

    @Test
    void encolaElCommitDelPrInternoYDescartaFuentesDeOtroRepositorio() {
        ObjectNode evento = json.createObjectNode().put("action", "synchronize").put("number", 8);
        evento.putObject("installation").put("id", 2);
        evento.putObject("repository").put("id", 3);
        ObjectNode pr = evento.putObject("pull_request");
        pr.putObject("base").put("ref", "main");
        ObjectNode head = pr.putObject("head").put("sha", SHA).put("ref", "cambio");

        ObjectNode origen = head.putObject("repo").put("id", 7);
        servicio.pullRequest(evento);
        verifyNoInteractions(cola);

        origen.put("id", 3);
        when(cola.proyectoServidor(2, 3)).thenReturn(Optional.of(proyecto));
        servicio.pullRequest(evento);

        verify(cola).encolar(proyecto, "pr-8-" + SHA, SHA, "refs/heads/cambio", 8, "main");
    }

    @Test
    void registraUnaEntregaDelServidorConProcedenciaPreliminar() throws Exception {
        UUID id = UUID.randomUUID();
        UUID reclamo = UUID.randomUUID();
        String huella = SHA + "0123456789abcdef01234567";
        Construccion c = new Construccion(id, proyecto.id, SHA, "refs/heads/cambio", 8,
            proyecto.comando, proyecto.salidas, Construccion.Estado.COMPILANDO, reclamo, Instant.now(),
            null, null, null, null);
        when(cola.autorizar(id, reclamo)).thenReturn(Optional.of(c));
        when(cola.recibir(id, reclamo)).thenReturn(true);
        when(proyectos.proyecto(proyecto.id)).thenReturn(Optional.of(proyecto));

        InputStream entrega = new ByteArrayInputStream(new byte[] {1});
        servicio.resultado(id, reclamo, entrega, huella, "Compilación terminada");

        ArgumentCaptor<InputStream> procedencia = ArgumentCaptor.forClass(InputStream.class);
        ArgumentCaptor<ContextoConfianza> confianza = ArgumentCaptor.forClass(ContextoConfianza.class);
        ArgumentCaptor<Entrega> evidencia = ArgumentCaptor.forClass(Entrega.class);
        verify(archivos).recibir(evidencia.capture(), same(entrega), procedencia.capture(),
            isNull(), confianza.capture());
        assertEquals(id, evidencia.getValue().id);
        assertEquals(huella, json.readTree(procedencia.getValue()).at("/subject/0/digest/sha256").asText());
        assertEquals("", confianza.getValue().identidad);
        ArgumentCaptor<String> registro = ArgumentCaptor.forClass(String.class);
        verify(cola).guardarEntrega(eq(id), eq(id), registro.capture());
        assertTrue(registro.getValue().startsWith("Compilación terminada\n"));
        assertTrue(registro.getValue().contains("Entrega preliminar sin firma interna"));
        assertTrue(registro.getValue().contains("autorización de firma"));
    }

    @Test
    void protegeElHistorialDeOtraCuenta() {
        when(proyectos.proyecto(proyecto.id)).thenReturn(Optional.of(proyecto));

        assertThrows(FileNotFoundException.class, () -> servicio.listar(proyecto.id, 17));
        verifyNoInteractions(cola);
    }

    @ParameterizedTest
    @CsvSource({"SATISFACE_PERFIL,success,ACREDITADO", "NO_SATISFACE_PERFIL,failure,REFUTADO",
        "NO_DETERMINADA,neutral,INDETERMINADO", "NO_DETERMINADA,neutral,ERROR", "NO_DETERMINADA,neutral,NO_APLICA"})
    void publicaEnElCheckLaDecisionYLosQuinceControlesDelExpediente(String decision, String conclusion,
                                                                   String estado) throws Exception {
        UUID id = UUID.randomUUID();
        Construccion c = new Construccion(id, proyecto.id, SHA, "refs/heads/equipo/cambio", 8,
            proyecto.comando, proyecto.salidas, Construccion.Estado.COMPLETADA, null, Instant.EPOCH,
            id, null, null, 23L);
        when(cola.notificar()).thenReturn(Collections.singletonList(c));
        when(proyectos.proyecto(proyecto.id)).thenReturn(Optional.of(proyecto));
        when(github.habilitado()).thenReturn(true);
        when(github.tokenInstalacion(proyecto)).thenReturn("token-de-prueba");
        when(github.repositorioInstalado(proyecto, "token-de-prueba"))
            .thenReturn(json.createObjectNode().put("id", proyecto.repositorio).put("full_name", proyecto.nombreRepositorio));
        ObjectNode informe = json.createObjectNode().put("decision", decision);
        ArrayNode controles = informe.putArray("controles");
        for (Resultado.Control control : Resultado.Control.values()) {
            controles.addObject().put("id", control.id).put("estado", control == Resultado.Control.DISPONIBILIDAD ? estado : "ACREDITADO");
        }
        when(informes.consultar(id)).thenReturn(Optional.of(new VistaRevision(
            id, "entrega.zip", 1, Estado.COMPLETADA,
            Instant.EPOCH, Instant.EPOCH, informe, null)));

        servicio.actualizar();

        ArgumentCaptor<String> resumen = ArgumentCaptor.forClass(String.class);
        verify(github).completarCheck(eq(proyecto.nombreRepositorio), eq("token-de-prueba"),
            eq(23L), eq(conclusion), resumen.capture(), eq(proyecto.id), eq(id));
        assertEquals(15, Arrays.stream(resumen.getValue().split("\n")).filter(fila -> fila.startsWith("| CV-")
            || fila.startsWith("| LOCAL-")).count());
        assertTrue(resumen.getValue().contains("| CV-B09.1 | " + estado + " |"));
        verify(cola).confirmarCheck(id);
    }
}
