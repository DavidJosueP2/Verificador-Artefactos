package ec.edu.uta.verificador.github.aplicacion;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.MissingNode;
import ec.edu.uta.verificador.github.aplicacion.RepositorioComentariosPr.Publicacion;
import ec.edu.uta.verificador.github.dominio.Construccion;
import ec.edu.uta.verificador.github.dominio.ProyectoGithub;
import ec.edu.uta.verificador.verificacion.aplicacion.RevisarEntrega;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

@Service
class PublicarComentarioPr {
    private static final Logger LOG = LoggerFactory.getLogger(PublicarComentarioPr.class);
    private final RepositorioComentariosPr publicaciones;
    private final RepositorioGithub proyectos;
    private final GithubRemoto github;
    private final RevisarEntrega revisiones;
    private final ObjectMapper json;

    PublicarComentarioPr(RepositorioComentariosPr publicaciones, RepositorioGithub proyectos, GithubRemoto github,
                         RevisarEntrega revisiones, ObjectMapper json) {
        this.publicaciones = publicaciones;
        this.proyectos = proyectos;
        this.github = github;
        this.revisiones = revisiones;
        this.json = json;
    }

    @Scheduled(fixedDelay = 5000)
    void publicarPendiente() {
        if (github.habilitado()) publicaciones.reclamar().ifPresent(this::publicar);
    }

    private void publicar(Publicacion pendiente) {
        try {
            ProyectoGithub proyecto = proyectos.proyecto(pendiente.proyecto).orElse(null);
            if (proyecto != null && Construccion.revisionValida(pendiente.sha)) {
                String token = github.tokenInstalacion(proyecto);
                JsonNode remoto = github.repositorioInstalado(proyecto, token);
                if (remoto.path("id").asLong() != proyecto.repositorio) throw new IOException("El repositorio cambió.");
                github.actualizarComentarioPr(remoto.path("full_name").asText(), token, pendiente.pr, pendiente.sha, resumen(pendiente));
            }
        } catch (IOException | RuntimeException error) {
            LOG.warn("No se pudo publicar el comentario del PR #{} para la revisión {} ({}).",
                pendiente.pr, pendiente.revision, error.getClass().getSimpleName());
            publicaciones.finalizar(pendiente, true);
            return;
        }
        publicaciones.finalizar(pendiente, false);
    }

    private String resumen(Publicacion pendiente) {
        JsonNode informe = pendiente.entrega == null ? MissingNode.getInstance()
            : revisiones.consultar(pendiente.entrega).map(r -> json.<JsonNode>valueToTree(r.informe)).orElse(MissingNode.getInstance());
        StringBuilder cuerpo = new StringBuilder("**Consta Origen** · ")
            .append(veredicto(informe.path("decision").asText(), pendiente.conclusion))
            .append("\n\nCommit `").append(pendiente.sha, 0, 8).append('`');
        JsonNode controles = informe.path("controles");
        if (controles.isArray() && !controles.isEmpty()) {
            Set<String> vistos = new HashSet<>();
            Set<String> acreditados = new HashSet<>();
            for (JsonNode control : controles) {
                String id = control.path("id").asText();
                if (id.isEmpty()) continue;
                if (!vistos.add(id)) acreditados.remove(id);
                else if ("ACREDITADO".equals(control.path("estado").asText())) acreditados.add(id);
            }
            cuerpo.append(" · ").append(acreditados.size()).append(" de ").append(controles.size()).append(" controles acreditados");
        }
        return cuerpo.append("\n\n[Ver expediente](").append(github.expediente(pendiente.proyecto, pendiente.revision)).append(')').toString();
    }

    private static String veredicto(String decision, String conclusion) {
        if ("cancelled".equals(conclusion)) return "Revisión cancelada";
        if ("SATISFACE_PERFIL".equals(decision)) return "Satisface el perfil";
        if ("NO_SATISFACE_PERFIL".equals(decision)) return "No satisface el perfil";
        if (decision.isEmpty() && "failure".equals(conclusion)) return "Ejecución fallida";
        return "Resultado indeterminado";
    }
}
