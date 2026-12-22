package ec.edu.uta.verificador.github.interfaces;

import com.fasterxml.jackson.databind.ObjectMapper;
import ec.edu.uta.verificador.cuentas.aplicacion.Acceder;
import ec.edu.uta.verificador.cuentas.dominio.Cuenta;
import ec.edu.uta.verificador.github.aplicacion.ConstruirEnServidor;
import ec.edu.uta.verificador.github.aplicacion.GithubRemoto;
import ec.edu.uta.verificador.github.aplicacion.IntegracionGithub;
import ec.edu.uta.verificador.github.aplicacion.RepositorioGithub;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.net.URI;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class GithubControllerTest {
    private final GithubRemoto github = mock(GithubRemoto.class);
    private final RepositorioGithub repo = mock(RepositorioGithub.class);
    private final ConstruirEnServidor constructor = mock(ConstruirEnServidor.class);
    private final Acceder acceso = mock(Acceder.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new GithubController(
        github, new IntegracionGithub(github, repo), repo, constructor, acceso)).build();

    @Test
    void oauthVinculaSesionYConsumeEstadoUnaSolaVez() throws Exception {
        when(github.habilitado()).thenReturn(true);
        when(github.interfaz()).thenReturn(URI.create("http://localhost:4200"));
        when(github.instalar()).thenReturn(URI.create("https://github.com/apps/verificador/installations/new"));
        when(github.autorizar(anyString(), anyString())).thenReturn(URI.create("https://github.com/login/oauth/authorize"));
        when(github.intercambio(eq("codigo"), anyString())).thenReturn("token-de-prueba");
        when(github.usuario("token-de-prueba")).thenReturn(new ObjectMapper().createObjectNode().put("id", 9).put("login", "david"));
        when(acceso.github(null, 9, "david", null)).thenReturn(new Cuenta(9, "david", 9L));
        MvcResult salida = mvc.perform(get("/api/github/autorizar")).andExpect(status().isSeeOther()).andReturn();
        ArgumentCaptor<String> estado = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> pkce = ArgumentCaptor.forClass(String.class);
        verify(github).autorizar(estado.capture(), pkce.capture());
        assertEquals(43, pkce.getValue().length());
        MockHttpSession sesion = (MockHttpSession) salida.getRequest().getSession(false);
        MvcResult callback = mvc.perform(get("/api/github/callback").session(sesion).param("state", estado.getValue()).param("code", "codigo"))
            .andExpect(redirectedUrl("http://localhost:4200/github")).andReturn();
        MockHttpSession autenticada = (MockHttpSession) callback.getRequest().getSession(false);
        mvc.perform(get("/api/github/estado").session(autenticada)).andExpect(jsonPath("$.usuario").value("david"));
        mvc.perform(get("/api/github/callback").session(autenticada).param("state", estado.getValue()).param("code", "codigo"))
            .andExpect(redirectedUrl("http://localhost:4200/github?conexion=cancelada"));
        verify(github, times(1)).intercambio(eq("codigo"), anyString());
        verify(acceso).github(null, 9, "david", null);
        mvc.perform(post("/api/github/desconectar").session(autenticada)).andExpect(status().isForbidden());
    }
}
