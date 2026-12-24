package ec.edu.uta.verificador.verificacion.interfaces;

import com.fasterxml.jackson.databind.ObjectMapper;
import ec.edu.uta.verificador.cuentas.dominio.Cuenta;
import ec.edu.uta.verificador.cuentas.interfaces.SesionCuenta;
import ec.edu.uta.verificador.github.aplicacion.ConstruirEnServidor;
import ec.edu.uta.verificador.github.aplicacion.GithubRemoto;
import ec.edu.uta.verificador.github.aplicacion.RepositorioGithub;
import ec.edu.uta.verificador.verificacion.aplicacion.ArchivosRevision;
import ec.edu.uta.verificador.verificacion.aplicacion.EvaluadorEntrega;
import ec.edu.uta.verificador.verificacion.aplicacion.RepositorioRevisiones;
import ec.edu.uta.verificador.verificacion.aplicacion.RevisarEntrega;
import ec.edu.uta.verificador.verificacion.aplicacion.VistaRevision;
import ec.edu.uta.verificador.verificacion.dominio.Entrega;
import ec.edu.uta.verificador.verificacion.dominio.Estado;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class DescargarArtefactoTest {
    private final UUID id = UUID.randomUUID();
    private final String ruta = "/api/verificaciones/" + id + "/artefacto";
    private final ObjectMapper json = new ObjectMapper();
    private final RepositorioRevisiones revisiones = mock(RepositorioRevisiones.class);
    private final ArchivosRevision archivos = mock(ArchivosRevision.class);
    private final ConstruirEnServidor constructor = mock(ConstruirEnServidor.class);
    private final MockMvc mvc;
    private final String huella = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";

    DescargarArtefactoTest() throws IOException {
        RevisarEntrega servicio = new RevisarEntrega(revisiones, archivos, mock(EvaluadorEntrega.class));
        mvc = MockMvcBuilders.standaloneSetup(new VerificacionesController(servicio, archivos, json,
            mock(RepositorioGithub.class), constructor, mock(GithubRemoto.class),
            new EspecificacionesControles(json), new LectorInventario(json))).build();
    }

    @Test
    void laCuentaVinculadaRecibeLosBytesDelReporteComoAdjunto() throws Exception {
        informar(Estado.COMPLETADA);
        when(constructor.propietario(id)).thenReturn(Optional.of(75L));
        byte[] binario = {0, 30, -1};
        when(archivos.abrirProductoVerificado(any(Entrega.class), eq(3L), eq(huella)))
            .thenReturn(new ByteArrayInputStream(binario));

        mvc.perform(get(ruta).session(sesion(75L)))
            .andExpect(status().isOk())
            .andExpect(header().string("Content-Disposition", "attachment; filename=\"entrega.zip\""))
            .andExpect(header().string("Content-Type", "application/octet-stream"))
            .andExpect(header().string("Content-Length", "3"))
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(header().string("X-Content-Type-Options", "nosniff"))
            .andExpect(content().bytes(binario));

        ArgumentCaptor<Entrega> entrega = ArgumentCaptor.forClass(Entrega.class);
        verify(archivos).abrirProductoVerificado(entrega.capture(), eq(3L), eq(huella));
        assertEquals(id, entrega.getValue().id);
    }

    @Test
    void sinSesionSinPropietarioONoVinculadoNoHayDescarga() throws Exception {
        when(constructor.propietario(id)).thenReturn(Optional.of(75L));
        mvc.perform(get(ruta)).andExpect(status().isNotFound());
        mvc.perform(get(ruta).session(sesion(76L))).andExpect(status().isNotFound());
        when(constructor.propietario(id)).thenReturn(Optional.empty());
        mvc.perform(get(ruta).session(sesion(75L))).andExpect(status().isNotFound());
        verifyNoInteractions(archivos);
    }

    @Test
    void unaRevisionPendienteOUnaCopiaAlteradaNoSeEnviaComoAdjunto() throws Exception {
        when(constructor.propietario(id)).thenReturn(Optional.of(75L));
        informar(Estado.EN_EJECUCION);
        mvc.perform(get(ruta).session(sesion(75L))).andExpect(status().isNotFound());
        verifyNoInteractions(archivos);

        informar(Estado.COMPLETADA);
        when(archivos.abrirProductoVerificado(any(Entrega.class), eq(3L), eq(huella))).thenThrow(new IOException());
        mvc.perform(get(ruta).session(sesion(75L)))
            .andExpect(status().isConflict())
            .andExpect(header().doesNotExist("Content-Disposition"));
    }

    private void informar(Estado estado) {
        when(revisiones.consultar(id)).thenReturn(Optional.of(new VistaRevision(id, "entrega.zip", 3,
            estado, Instant.EPOCH, Instant.EPOCH, json.createObjectNode().put("sha256", huella), null)));
    }

    private static MockHttpSession sesion(long github) {
        return (MockHttpSession) SesionCuenta.iniciar(new MockHttpServletRequest(), new Cuenta(1L, "cuenta", github));
    }
}
