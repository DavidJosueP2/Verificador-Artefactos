package ec.edu.uta.verificador.github.interfaces;

import com.fasterxml.jackson.databind.ObjectMapper;
import ec.edu.uta.verificador.github.aplicacion.GithubRemoto;
import ec.edu.uta.verificador.github.aplicacion.IntegracionGithub;
import ec.edu.uta.verificador.github.aplicacion.RepositorioGithub;
import ec.edu.uta.verificador.github.infraestructura.FirmaWebhook;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class WebhookGithubControllerTest {
    @Test
    void soloEncolaElWorkflowCompletadoConFirmaValidada() throws Exception {
        GithubRemoto remoto = mock(GithubRemoto.class);
        FirmaWebhook firma = mock(FirmaWebhook.class);
        RepositorioGithub repo = mock(RepositorioGithub.class);
        when(remoto.habilitado()).thenReturn(true);
        when(firma.valida(eq("valida-en-esta-prueba"), any(byte[].class))).thenReturn(true);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new WebhookGithubController(remoto, firma,
            new IntegracionGithub(remoto, repo), new ObjectMapper(),
            mock(ec.edu.uta.verificador.github.aplicacion.ConstruirEnServidor.class))).build();
        String evento = "{\"action\":\"completed\",\"installation\":{\"id\":10},\"repository\":{\"id\":20}," +
            "\"workflow_run\":{\"id\":70,\"workflow_id\":30,\"run_attempt\":2}}";
        String ruta = "/api/github/webhook";
        mvc.perform(post(ruta).content(evento).header("X-GitHub-Event", "workflow_run")).andExpect(status().isUnauthorized());
        verifyNoInteractions(repo);
        mvc.perform(post(ruta).content(evento).header("X-GitHub-Event", "workflow_run")
            .header("X-Hub-Signature-256", "valida-en-esta-prueba")).andExpect(status().isAccepted());
        verify(repo).encolar(10, 20, 30, 70, 2);
    }
}
