package ec.edu.uta.verificador.github.aplicacion;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import ec.edu.uta.verificador.github.dominio.EjecucionGithub;
import ec.edu.uta.verificador.github.dominio.ProyectoGithub;
import ec.edu.uta.verificador.verificacion.aplicacion.VistaRevision;
import ec.edu.uta.verificador.verificacion.dominio.ContextoConfianza;
import ec.edu.uta.verificador.verificacion.dominio.Estado;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.Optional;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ProcesarCompilacionGithubTest {
    private static final String SHA = "99887ebf4812b4f8123162c923d4059f19032f77";
    private static final String REPO = "equipo/prueba";
    private final ObjectMapper json = new ObjectMapper();
    private final GithubRemoto github = mock(GithubRemoto.class);
    private final RepositorioGithub repositorio = mock(RepositorioGithub.class);
    private final PrepararArtefactoGithub artefactos = mock(PrepararArtefactoGithub.class);
    private final ProcesarCompilacionGithub worker = new ProcesarCompilacionGithub(github, repositorio, artefactos, json);
    private final ProyectoGithub proyecto = new ProyectoGithub(UUID.randomUUID(), 50, 10, 20, REPO, "Prueba",
        30, "eeasa-entrega-{intento}", true);

    @Test
    void elPrCreaCheckDelCommitYEntregaSoloElArtefactoDelIntento() throws Exception {
        EjecucionGithub job = job(EjecucionGithub.Estado.PENDIENTE, null, null);
        importarDatos(job);
        ObjectNode intento = run("pull_request", "feature");
        ObjectNode pr = intento.putArray("pull_requests").addObject().put("number", 24);
        pr.putObject("head").put("sha", SHA).putObject("repo").put("id", 20);
        pr.putObject("base").put("ref", "main").putObject("repo").put("id", 20);
        when(github.intento(REPO, "token", job.run, job.intento)).thenReturn(intento);
        worker.procesar(job);
        verify(github).iniciarCheck(REPO, "token", SHA, job.proyecto, job.id);
        verify(github).descargar(eq(REPO), eq("token"), eq(82L), any());
        verify(repositorio).registrarCheck(job.id, SHA, 90);
        verify(repositorio).registrarOrigen(job.id, "feature", SHA, 24, "main");
        ArgumentCaptor<ContextoConfianza> perfil = ArgumentCaptor.forClass(ContextoConfianza.class);
        verify(artefactos).importar(eq(job.id), any(), perfil.capture());
        assertEquals("", perfil.getValue().identidad);
        verify(repositorio).esperarRevision(job.id, job.id);
    }

    @Test
    void elPushConfiableDerivaLaPoliticaDeLaRevisionConsultada() throws Exception {
        EjecucionGithub job = job(EjecucionGithub.Estado.PENDIENTE, null, null);
        importarDatos(job);
        when(github.intento(REPO, "token", job.run, job.intento)).thenReturn(run("push", "main"));
        when(github.workflows("token", REPO)).thenReturn(Collections.singletonList(
            json.createObjectNode().put("id", 30).put("ruta", ".github/workflows/verificar.yml")));
        worker.procesar(job);
        ArgumentCaptor<ContextoConfianza> perfil = ArgumentCaptor.forClass(ContextoConfianza.class);
        verify(artefactos).importar(eq(job.id), any(), perfil.capture());
        assertEquals(SHA, perfil.getValue().parametros.get("revision"));
        assertEquals("https://github.com/equipo/prueba/.github/workflows/verificar.yml@refs/heads/main",
            perfil.getValue().identidad);
    }

    @Test
    void resultadoIncompletoNoSePublicaComoExito() {
        UUID entrega = UUID.randomUUID();
        EjecucionGithub job = job(EjecucionGithub.Estado.ESPERA_REVISION, entrega, null);
        when(repositorio.proyecto(proyecto.id)).thenReturn(Optional.of(proyecto));
        ObjectNode informe = json.createObjectNode().put("decision", "NO_DETERMINADA");
        informe.putArray("controles").addObject().put("id", "CV-B14.2").put("estado", "INDETERMINADO");
        when(artefactos.consultar(entrega)).thenReturn(Optional.of(new VistaRevision(entrega, "entrega.zip", 1,
            Estado.COMPLETADA, Instant.now(), Instant.now(), informe, null)));
        worker.procesar(job);
        verify(repositorio).prepararPublicacion(eq(job.id), eq("neutral"), contains("CV-B14.2"));
    }

    @Test
    void publicaConclusionEnElCheckYaRegistrado() throws Exception {
        EjecucionGithub job = job(EjecucionGithub.Estado.PUBLICAR, null, "failure");
        importarDatos(job);
        worker.procesar(job);
        verify(github).completarCheck(REPO, "token", 90, "failure", "Resumen de prueba", job.proyecto, job.id);
        verify(repositorio).terminar(job.id);
    }

    private void importarDatos(EjecucionGithub job) throws Exception {
        when(repositorio.proyecto(proyecto.id)).thenReturn(Optional.of(proyecto));
        when(github.tokenInstalacion(proyecto)).thenReturn("token");
        when(github.repositorioInstalado(proyecto, "token")).thenReturn(
            json.createObjectNode().put("id", 20).put("full_name", REPO).put("default_branch", "main"));
        when(github.iniciarCheck(REPO, "token", SHA, job.proyecto, job.id)).thenReturn(90L);
        when(github.pulls(REPO, "token", SHA)).thenReturn(Collections.emptyList());
        when(github.artefactos(REPO, "token", 70)).thenReturn(Arrays.asList(
            json.createObjectNode().put("id", 81).put("name", "eeasa-entrega-1").put("expired", false).put("created_at", "2026-01-01T00:03:00Z"),
            json.createObjectNode().put("id", 82).put("name", "eeasa-entrega-2").put("expired", false).put("created_at", "2026-01-01T00:04:00Z")));
        when(artefactos.consultar(job.id)).thenReturn(Optional.empty());
    }

    private EjecucionGithub job(EjecucionGithub.Estado estado, UUID entrega, String conclusion) {
        return new EjecucionGithub(UUID.randomUUID(), proyecto.id, 70, 2, 30, "eeasa-entrega-2", estado,
            entrega, estado == EjecucionGithub.Estado.PENDIENTE ? null : SHA,
            estado == EjecucionGithub.Estado.PENDIENTE ? null : 90L, conclusion, "Resumen de prueba", 0,
            java.time.Instant.parse("2026-01-01T00:02:00Z"), null, null, null);
    }

    private ObjectNode run(String evento, String rama) {
        ObjectNode r = json.createObjectNode().put("id", 70).put("run_attempt", 2).put("workflow_id", 30)
            .put("head_sha", SHA).put("head_branch", rama).put("event", evento)
            .put("status", "completed").put("conclusion", "success").put("run_started_at", "2026-01-01T00:02:00Z");
        r.putObject("repository").put("id", 20);
        r.putObject("head_repository").put("id", 20);
        return r;
    }
}
