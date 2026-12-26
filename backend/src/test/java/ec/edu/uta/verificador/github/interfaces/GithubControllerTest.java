package ec.edu.uta.verificador.github.interfaces;

import com.fasterxml.jackson.databind.ObjectMapper;
import ec.edu.uta.verificador.autorizaciones.PoliticasFirma;
import ec.edu.uta.verificador.cuentas.aplicacion.Acceder;
import ec.edu.uta.verificador.cuentas.dominio.Cuenta;
import ec.edu.uta.verificador.cuentas.interfaces.SesionCuenta;
import ec.edu.uta.verificador.github.aplicacion.ConstruirEnServidor;
import ec.edu.uta.verificador.github.aplicacion.GithubRemoto;
import ec.edu.uta.verificador.github.aplicacion.IntegracionGithub;
import ec.edu.uta.verificador.github.aplicacion.IconosProyectos;
import ec.edu.uta.verificador.github.aplicacion.RepositorioConstrucciones;
import ec.edu.uta.verificador.github.aplicacion.RepositorioGithub;
import ec.edu.uta.verificador.github.dominio.Construccion;
import ec.edu.uta.verificador.github.dominio.EjecucionGithub;
import ec.edu.uta.verificador.github.dominio.ProyectoGithub;
import ec.edu.uta.verificador.verificacion.aplicacion.ArchivosRevision;
import ec.edu.uta.verificador.verificacion.aplicacion.EvaluadorEntrega;
import ec.edu.uta.verificador.verificacion.aplicacion.RepositorioRevisiones;
import ec.edu.uta.verificador.verificacion.aplicacion.RevisarEntrega;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class GithubControllerTest {
    private final GithubRemoto github = mock(GithubRemoto.class);
    private final RepositorioGithub repo = mock(RepositorioGithub.class);
    private final ConstruirEnServidor constructor = mock(ConstruirEnServidor.class);
    private final PoliticasFirma politicas = mock(PoliticasFirma.class);
    private final Acceder acceso = mock(Acceder.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new GithubController(
        github, new IntegracionGithub(github, repo), repo, constructor, acceso, new IconosProyectos(github), politicas, mock(ec.edu.uta.verificador.entornos.CatalogoEntornos.class))).build();

    @Test
    void oauthVinculaSesionYConsumeEstadoUnaSolaVez() throws Exception {
        when(github.habilitado()).thenReturn(true);
        when(github.interfaz()).thenReturn(URI.create("http://localhost:4200"));
        when(github.instalar()).thenReturn(URI.create("https://github.com/apps/verificador/installations/new"));
        when(github.autorizar(anyString(), anyString())).thenReturn(URI.create("https://github.com/login/oauth/authorize"));
        when(github.intercambio(eq("codigo"), anyString())).thenReturn("token-de-prueba");
        when(github.usuario("token-de-prueba")).thenReturn(new ObjectMapper().createObjectNode().put("id", 9).put("login", "david"));
        when(acceso.github(null, 9, "david", null)).thenReturn(new Cuenta(9, "david", 9L));
        String expediente = "/proyectos/123/revisiones/456/evidencias";
        MvcResult salida = mvc.perform(get("/api/github/autorizar").param("volver", expediente))
            .andExpect(status().isSeeOther()).andReturn();
        ArgumentCaptor<String> estado = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> pkce = ArgumentCaptor.forClass(String.class);
        verify(github).autorizar(estado.capture(), pkce.capture());
        assertEquals(43, pkce.getValue().length());
        MockHttpSession sesion = (MockHttpSession) salida.getRequest().getSession(false);
        MvcResult callback = mvc.perform(get("/api/github/callback").session(sesion).param("state", estado.getValue()).param("code", "codigo"))
            .andExpect(redirectedUrl("http://localhost:4200" + expediente)).andReturn();
        MockHttpSession autenticada = (MockHttpSession) callback.getRequest().getSession(false);
        mvc.perform(get("/api/github/estado").session(autenticada)).andExpect(jsonPath("$.usuario").value("david"));
        mvc.perform(get("/api/github/callback").session(autenticada).param("state", estado.getValue()).param("code", "codigo"))
            .andExpect(redirectedUrl("http://localhost:4200/proyectos?conexion=cancelada"));
        verify(github, times(1)).intercambio(eq("codigo"), anyString());
        verify(acceso).github(null, 9, "david", null);
        mvc.perform(post("/api/github/desconectar").session(autenticada)).andExpect(status().isForbidden());
    }

    @Test
    void enlaceDelCheckNoPermiteConsultarRevisionesDeOtraCuenta() throws Exception {
        UUID proyecto = UUID.randomUUID();
        UUID revision = UUID.randomUUID();
        when(github.habilitado()).thenReturn(true);
        when(repo.proyecto(proyecto)).thenReturn(Optional.of(new ProyectoGithub(
            proyecto, 9, 10, 20, "eeasa/portal", "Portal", 30, "eeasa-entrega-{intento}", true)));
        RepositorioConstrucciones construcciones = mock(RepositorioConstrucciones.class);
        RevisarEntrega entregas = new RevisarEntrega(mock(RepositorioRevisiones.class),
            mock(ArchivosRevision.class), mock(EvaluadorEntrega.class));
        ConstruirEnServidor construir = new ConstruirEnServidor(construcciones, repo, github,
            entregas, new ObjectMapper());
        MockMvc api = MockMvcBuilders.standaloneSetup(new GithubController(
            github, new IntegracionGithub(github, repo), repo, construir, acceso, new IconosProyectos(github), politicas, mock(ec.edu.uta.verificador.entornos.CatalogoEntornos.class))).build();
        MockHttpSession otraCuenta = sesion(new Cuenta(50, "otra-cuenta", 50L));
        String ruta = "/api/github/proyectos/" + proyecto + "/revisiones/" + revision;

        api.perform(get(ruta)).andExpect(status().isUnauthorized());
        api.perform(get(ruta).session(otraCuenta)).andExpect(status().isNotFound());
        verifyNoInteractions(construcciones);
        verify(repo, never()).ejecucion(proyecto, revision);
    }

    @Test
    void consultaElTituloYAutorDelPullVinculadoALaRevision() throws Exception {
        UUID id = UUID.randomUUID();
        UUID revision = UUID.randomUUID();
        UUID ejecucion = UUID.randomUUID();
        UUID manual = UUID.randomUUID();
        ProyectoGithub proyecto = new ProyectoGithub(id, 9, 10, 20, "eeasa/portal", "Portal",
            30, "eeasa-entrega-{intento}", true);
        MockHttpSession titular = sesion(new Cuenta(51, "Titular", 9L));
        when(repo.proyecto(id)).thenReturn(Optional.of(proyecto));
        when(constructor.buscar(id, revision, 9L)).thenReturn(Optional.of(new Construccion(
            revision, id, "abc", "refs/heads/prueba", 27, "build", "dist", Construccion.Estado.COMPLETADA,
            null, Instant.now(), null, null, null, null)));
        when(constructor.buscar(id, manual, 9L)).thenReturn(Optional.of(new Construccion(
            manual, id, "abc", "refs/heads/main", null, "build", "dist", Construccion.Estado.COMPLETADA,
            null, Instant.now(), null, null, null, null)));
        when(constructor.buscar(id, ejecucion, 9L)).thenReturn(Optional.empty());
        when(repo.ejecucion(id, ejecucion)).thenReturn(Optional.of(new EjecucionGithub(
            ejecucion, id, 70, 1, 30, "entrega", EjecucionGithub.Estado.TERMINADA, null,
            null, null, "success", null, 0, Instant.now(), null, null, 27)));
        when(github.habilitado()).thenReturn(true);
        when(github.tokenInstalacion(proyecto)).thenReturn("token");
        ObjectMapper json = new ObjectMapper();
        when(github.repositorioInstalado(proyecto, "token")).thenReturn(
            json.readTree("{\"id\":20,\"full_name\":\"eeasa/portal\"}"));
        when(github.pull("eeasa/portal", "token", 27)).thenReturn(json.readTree(
            "{\"number\":27,\"title\":\"Prueba de los controles\",\"base\":{\"repo\":{\"id\":20}}," +
            "\"user\":{\"login\":\"responsable\",\"avatar_url\":\"https://avatars.githubusercontent.com/u/123\"," +
            "\"html_url\":\"https://github.com/responsable\"}}"));

        String ruta = "/api/github/proyectos/" + id + "/revisiones/";
        mvc.perform(get(ruta + revision + "/pull-request")).andExpect(status().isUnauthorized());
        mvc.perform(get(ruta + revision + "/pull-request").session(sesion(new Cuenta(52, "Otra cuenta", 8L))))
            .andExpect(status().isNotFound());
        verifyNoInteractions(github);

        mvc.perform(get(ruta + manual + "/pull-request").session(titular)).andExpect(status().isNoContent());
        mvc.perform(get(ruta + revision + "/pull-request").session(titular))
            .andExpect(status().isOk()).andExpect(jsonPath("$.numero").value(27))
            .andExpect(jsonPath("$.titulo").value("Prueba de los controles"))
            .andExpect(jsonPath("$.autor").value("responsable"))
            .andExpect(jsonPath("$.avatar").value("https://avatars.githubusercontent.com/u/123"))
            .andExpect(jsonPath("$.perfil").value("https://github.com/responsable"));
        mvc.perform(get(ruta + ejecucion).session(titular))
            .andExpect(status().isOk()).andExpect(jsonPath("$.pr").value(27));
        mvc.perform(get(ruta + ejecucion + "/pull-request").session(titular))
            .andExpect(status().isOk()).andExpect(jsonPath("$.titulo").value("Prueba de los controles"));
        verify(github, times(1)).pull("eeasa/portal", "token", 27);
    }

    @Test
    void consultaEnLoteLosPullsRegistradosYReutilizaLosDatos() throws Exception {
        UUID id = UUID.randomUUID();
        ProyectoGithub proyecto = new ProyectoGithub(id, 9, 10, 20, "eeasa/portal", "Portal",
            30, "eeasa-entrega-{intento}", true);
        MockHttpSession titular = sesion(new Cuenta(51, "Titular", 9L));
        when(repo.proyecto(id)).thenReturn(Optional.of(proyecto));
        when(repo.pullsRegistrados(id, Arrays.asList(27, 28, 99))).thenReturn(Arrays.asList(27, 28));
        when(github.habilitado()).thenReturn(true);
        when(github.tokenInstalacion(proyecto)).thenReturn("token");
        ObjectMapper json = new ObjectMapper();
        when(github.repositorioInstalado(proyecto, "token")).thenReturn(
            json.readTree("{\"id\":20,\"full_name\":\"eeasa/portal\"}"));
        when(github.pullsRecientes("eeasa/portal", "token")).thenReturn(json.readTree(
            "[{\"number\":27,\"title\":\"PR reciente\",\"base\":{\"repo\":{\"id\":20}},\"user\":{\"login\":\"ana\"}}," +
            "{\"number\":99,\"title\":\"PR ajeno al historial\",\"base\":{\"repo\":{\"id\":20}}}]"));
        when(github.pull("eeasa/portal", "token", 28)).thenReturn(json.readTree(
            "{\"number\":28,\"title\":\"PR anterior\",\"base\":{\"repo\":{\"id\":20}},\"user\":{\"login\":\"luis\"}}"));

        String ruta = "/api/github/proyectos/" + id + "/pull-requests/datos";
        mvc.perform(get(ruta).param("numeros", "27,28,99")).andExpect(status().isUnauthorized());
        mvc.perform(get(ruta).param("numeros", "27,28,99").session(sesion(new Cuenta(52, "Otra", 8L))))
            .andExpect(status().isNotFound());
        verifyNoInteractions(github);

        for (int intento = 0; intento < 2; intento++) {
            mvc.perform(get(ruta).param("numeros", "27,28,99").session(titular))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].titulo").value("PR reciente"))
                .andExpect(jsonPath("$[0].autor").value("ana"))
                .andExpect(jsonPath("$[1].titulo").value("PR anterior"))
                .andExpect(jsonPath("$[1].numero").value(28));
        }
        verify(github, times(1)).tokenInstalacion(proyecto);
        verify(github, times(1)).pullsRecientes("eeasa/portal", "token");
        verify(github, times(1)).pull("eeasa/portal", "token", 28);
        verify(github, never()).pull("eeasa/portal", "token", 27);
        verify(github, never()).pull("eeasa/portal", "token", 99);
    }

    @Test
    void administraLaInstalacionDelProyectoParaSuTitular() throws Exception {
        UUID id = UUID.randomUUID();
        ProyectoGithub proyecto = new ProyectoGithub(id, 9, 10, 20, "eeasa/portal", "Portal",
            30, "eeasa-entrega-{intento}", true);
        URI destino = URI.create("https://github.com/organizations/eeasa/settings/installations/10");
        when(repo.proyecto(id)).thenReturn(Optional.of(proyecto));
        when(github.habilitado()).thenReturn(true);
        when(github.administrarInstalacion(proyecto)).thenReturn(destino);

        String ruta = "/api/github/proyectos/" + id + "/instalacion";
        mvc.perform(get(ruta)).andExpect(status().isUnauthorized());
        mvc.perform(get(ruta).session(sesion(new Cuenta(8, "Otra cuenta", 8L))))
            .andExpect(status().isNotFound());
        verifyNoInteractions(github);
        mvc.perform(get(ruta).session(sesion(new Cuenta(9, "Cuenta titular", 9L))))
            .andExpect(status().isSeeOther()).andExpect(redirectedUrl(destino.toString()));
    }

    @Test
    void accesoConCorreoPuedeConsultarProyectosSinTokenDeGithub() throws Exception {
        UUID id = UUID.randomUUID();
        ProyectoGithub proyecto = new ProyectoGithub(id, 9, 10, 20, "eeasa/portal", "Portal",
            30, "eeasa-entrega-{intento}", true);
        when(repo.proyectos(9L)).thenReturn(Collections.singletonList(new ec.edu.uta.verificador.github.aplicacion.ResumenProyecto(proyecto, null)));
        when(repo.proyecto(id)).thenReturn(Optional.of(proyecto));
        when(github.habilitado()).thenReturn(true);
        when(github.instalar()).thenReturn(URI.create("https://github.com/apps/verificador/installations/new"));
        MockHttpSession cuenta = sesion(new Cuenta(51, "Cuenta con correo", 9L));

        mvc.perform(get("/api/github/proyectos").session(cuenta))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(id.toString()));
        mvc.perform(get("/api/github/proyectos/{id}", id).session(cuenta))
            .andExpect(status().isOk()).andExpect(jsonPath("$.nombre").value("Portal"));
        mvc.perform(get("/api/github/estado").session(cuenta))
            .andExpect(jsonPath("$.vinculada").value(true));
        mvc.perform(get("/api/github/repositorios").session(cuenta)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/github/proyectos").session(sesion(new Cuenta(52, "Cuenta nueva", null))))
            .andExpect(status().isOk()).andExpect(content().json("[]"));
    }

    @Test
    void cancelarAccesoConGithubRegresaAlLoginConElExpedientePendiente() throws Exception {
        when(github.habilitado()).thenReturn(true);
        when(github.interfaz()).thenReturn(URI.create("http://localhost:4200"));
        when(github.autorizar(anyString(), anyString())).thenReturn(URI.create("https://github.com/login/oauth/authorize"));
        MvcResult intento = mvc.perform(get("/api/github/autorizar")
            .param("modo", "acceso").param("volver", "/proyectos/123/revisiones/456"))
            .andExpect(status().isSeeOther()).andReturn();
        mvc.perform(get("/api/github/callback").session((MockHttpSession) intento.getRequest().getSession(false)))
            .andExpect(redirectedUrl("http://localhost:4200/acceso?conexion=cancelada&volver=%2Fproyectos%2F123%2Frevisiones%2F456"));
    }

    @Test
    void iconoDelRepositorioUsaElArchivoDelProyectoYSuPermiso() throws Exception {
        UUID id = UUID.randomUUID();
        String ruta = "web/identidad.svg";
        ProyectoGithub proyecto = new ProyectoGithub(id, 9, 10, 20, "eeasa/portal", "Portal",
            30, "eeasa-entrega-{intento}", true, null, null, ruta);
        when(repo.proyecto(id)).thenReturn(Optional.of(proyecto));
        when(github.habilitado()).thenReturn(true);
        when(github.tokenInstalacion(proyecto)).thenReturn("token");
        byte[] svg = "<svg xmlns=\"http://www.w3.org/2000/svg\"/>".getBytes(StandardCharsets.UTF_8);
        when(github.leerIcono("eeasa/portal", ruta, "token")).thenReturn(svg);

        mvc.perform(get("/api/github/proyectos/{id}/icono", id)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/github/proyectos/{id}/icono", id).session(sesion(new Cuenta(4, "Otra", 5L))))
            .andExpect(status().isNotFound());
        verify(github, never()).tokenInstalacion(proyecto);

        MockHttpSession titular = sesion(new Cuenta(51, "Titular", 9L));
        mvc.perform(get("/api/github/proyectos/{id}/icono", id).session(titular))
            .andExpect(status().isOk())
            .andExpect(content().contentType("image/svg+xml"))
            .andExpect(header().string("X-Content-Type-Options", "nosniff"))
            .andExpect(content().bytes(svg));
        mvc.perform(get("/api/github/proyectos/{id}/icono", id).session(titular)).andExpect(status().isOk());
        verify(github, times(1)).leerIcono("eeasa/portal", ruta, "token");
    }

    @Test
    void autorizarExigeTitularSesionGithubAccionExplicitaYAdministradorEnCadaPaso() throws Exception {
        UUID id = UUID.randomUUID();
        ProyectoGithub p = new ProyectoGithub(id, 9, 10, 20, "org/proyecto", "Proyecto",
            0, "entrega-{intento}", true, "npm run build", "dist");
        when(repo.proyecto(id)).thenReturn(Optional.of(p));
        when(github.habilitado()).thenReturn(true);
        MockHttpSession titular = sesion(new Cuenta(51, "Titular", 9L));
        String ruta = "/api/github/proyectos/" + id + "/autorizacion";
        mvc.perform(get(ruta)).andExpect(status().isUnauthorized());
        mvc.perform(get(ruta).session(sesion(new Cuenta(22,"Otro",22L)))).andExpect(status().isNotFound());
        mvc.perform(post(ruta+"/preparar").session(titular).contentType("application/json").content("{}")
            .header("X-Verificador-Operacion","1")).andExpect(status().isUnauthorized());
        SesionGithub.guardar(titular, new SesionGithub.Usuario(9,"titular","token"));
        mvc.perform(post(ruta+"/preparar").session(titular).contentType("application/json").content("{}"))
            .andExpect(status().isForbidden());
        when(github.administra("token",p.nombreRepositorio)).thenReturn(true, false);
        mvc.perform(post(ruta+"/preparar").session(titular).contentType("application/json").content("{}")
            .header("X-Verificador-Operacion","1")).andExpect(status().isOk());
        mvc.perform(post(ruta+"/confirmar").session(titular).contentType("application/json").content("{}")
            .header("X-Verificador-Operacion","1")).andExpect(status().isForbidden());
        verify(politicas).gestionar(eq(p),eq("titular"),any(),eq(false));
        verifyNoMoreInteractions(politicas);
    }

    private static MockHttpSession sesion(Cuenta cuenta) {
        return (MockHttpSession) SesionCuenta.iniciar(new MockHttpServletRequest(), cuenta);
    }
}
