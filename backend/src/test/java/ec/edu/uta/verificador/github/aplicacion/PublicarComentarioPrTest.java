package ec.edu.uta.verificador.github.aplicacion;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import ec.edu.uta.verificador.github.aplicacion.RepositorioComentariosPr.Publicacion;
import ec.edu.uta.verificador.github.dominio.ProyectoGithub;
import ec.edu.uta.verificador.verificacion.aplicacion.ArchivosRevision;
import ec.edu.uta.verificador.verificacion.aplicacion.EvaluadorEntrega;
import ec.edu.uta.verificador.verificacion.aplicacion.RepositorioRevisiones;
import ec.edu.uta.verificador.verificacion.aplicacion.RevisarEntrega;
import ec.edu.uta.verificador.verificacion.aplicacion.VistaRevision;
import ec.edu.uta.verificador.verificacion.dominio.Estado;
import ec.edu.uta.verificador.verificacion.dominio.Resultado;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PublicarComentarioPrTest {
    private static final String SHA = "e5312ddef4f4b208902ce16a7b8edec78230e884";
    private static final String REPO = "equipo/proyecto";
    private final RepositorioComentariosPr cola = mock(RepositorioComentariosPr.class);
    private final RepositorioGithub proyectos = mock(RepositorioGithub.class);
    private final GithubRemoto github = mock(GithubRemoto.class);
    private final RepositorioRevisiones revisiones = mock(RepositorioRevisiones.class);
    private final ObjectMapper json = new ObjectMapper();
    private final PublicarComentarioPr servicio = new PublicarComentarioPr(cola, proyectos, github,
        new RevisarEntrega(revisiones, mock(ArchivosRevision.class), mock(EvaluadorEntrega.class)), json);
    private final ProyectoGithub proyecto = new ProyectoGithub(UUID.randomUUID(), 1, 2, 3, REPO, "Proyecto", 30, "entrega-{intento}", true);

    @Test
    void publicaUnResumenDeLaRevisionSinCopiarLaEvidencia() throws IOException {
        UUID entrega = UUID.randomUUID();
        Publicacion trabajo = preparar(entrega, "success");
        ObjectNode informe = json.createObjectNode().put("decision", "SATISFACE_PERFIL");
        ArrayNode controles = informe.putArray("controles");
        IntStream.range(0, 10).forEach(i -> controles.addObject().put("id", "prueba-" + i).put("estado", "ACREDITADO").put("detalle", "Ruta interna"));
        when(revisiones.consultar(entrega)).thenReturn(Optional.of(new VistaRevision(entrega, "entrega.zip", 1,
            Estado.COMPLETADA, Instant.now(), Instant.now(), informe, null)));

        servicio.publicarPendiente();

        verify(github).actualizarComentarioPr(REPO, "token", 25, SHA, "**Consta Origen** · Satisface el perfil\n\n" +
            "Commit `e5312dde` · 10 de 10 controles acreditados\n\n[Ver expediente](https://verificador.example/revision)");
        verify(cola).finalizar(trabajo, false);
    }

    @Test
    void conservaElEnlaceDeLaRevisionYLaDecisionDelPerfilInterno() throws IOException {
        UUID entrega = UUID.randomUUID();
        Publicacion trabajo = preparar(entrega, "neutral");
        ObjectNode informe = json.createObjectNode().put("decision", "NO_DETERMINADA");
        ArrayNode controles = informe.putArray("controles");
        for (Resultado.Control control : Resultado.Control.values()) {
            controles.addObject().put("id", control.id).put("estado", "CV-B09.1".equals(control.id) ? "ERROR" : "ACREDITADO");
        }
        when(revisiones.consultar(entrega)).thenReturn(Optional.of(new VistaRevision(entrega, "entrega.zip", 1,
            Estado.COMPLETADA, Instant.now(), Instant.now(), informe, null)));
        servicio.publicarPendiente();
        verify(github).actualizarComentarioPr(REPO, "token", 25, SHA, "**Consta Origen** · Resultado indeterminado\n\n" +
            "Commit `e5312dde` · 14 de 15 controles acreditados\n\n[Ver expediente](https://verificador.example/revision)");
        verify(github).expediente(proyecto.id, trabajo.revision);
    }

    @Test
    void reintentaElComentarioSiGitHubLoRechaza() throws IOException {
        Publicacion trabajo = preparar(null, "failure");
        doThrow(new IOException("GitHub respondió HTTP 403.")).when(github)
            .actualizarComentarioPr(eq(REPO), eq("token"), eq(25), eq(SHA), contains("Ejecución fallida"));

        servicio.publicarPendiente();

        verify(cola).finalizar(trabajo, true);
    }

    private Publicacion preparar(UUID entrega, String conclusion) throws IOException {
        Publicacion trabajo = new Publicacion(proyecto.id, 25, UUID.randomUUID(), SHA, entrega, conclusion, UUID.randomUUID());
        when(github.habilitado()).thenReturn(true);
        when(cola.reclamar()).thenReturn(Optional.of(trabajo));
        when(proyectos.proyecto(proyecto.id)).thenReturn(Optional.of(proyecto));
        when(github.tokenInstalacion(proyecto)).thenReturn("token");
        when(github.repositorioInstalado(proyecto, "token")).thenReturn(json.createObjectNode().put("id", 3).put("full_name", REPO));
        when(github.expediente(proyecto.id, trabajo.revision)).thenReturn(URI.create("https://verificador.example/revision"));
        return trabajo;
    }
}
