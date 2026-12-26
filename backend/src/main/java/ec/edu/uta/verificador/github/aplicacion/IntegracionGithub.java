package ec.edu.uta.verificador.github.aplicacion;

import com.fasterxml.jackson.databind.JsonNode;
import ec.edu.uta.verificador.github.dominio.ProyectoGithub;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

@Service
public class IntegracionGithub {
    private final GithubRemoto github;
    private final RepositorioGithub repositorio;

    public IntegracionGithub(GithubRemoto github, RepositorioGithub repositorio) {
        this.github = github;
        this.repositorio = repositorio;
    }

    public List<JsonNode> workflows(String token, long instalacion, long id) throws IOException {
        JsonNode repo = permitido(token, instalacion, id);
        return github.workflows(token, repo.path("nombre").asText());
    }

    public ProyectoGithub vincular(long usuario, String token, long instalacion, long id, String nombre,
                                    long workflow, String artefacto, String rutaIcono) throws IOException {
        JsonNode repo = permitido(token, instalacion, id);
        String referencia = repo.path("nombre").asText();
        if (!github.workflows(token, referencia).stream().anyMatch(w -> w.path("id").asLong() == workflow)) {
            throw new IllegalArgumentException("El workflow activo seleccionado no pertenece al repositorio.");
        }
        return repositorio.guardar(new ProyectoGithub(UUID.randomUUID(), usuario, instalacion, id,
            referencia, nombre, workflow, artefacto, true, null, null, rutaIcono));
    }

    public ProyectoGithub vincularServidor(long usuario, String token, long instalacion, long id, String nombre,
                                            String comando, String salidas, String rutaIcono, String entorno, ProyectoGithub.Componente[] componentes) throws IOException {
        JsonNode repo = permitido(token, instalacion, id);
        return repositorio.guardar(new ProyectoGithub(UUID.randomUUID(), usuario, instalacion, id,
            repo.path("nombre").asText(), nombre, 0, "eeasa-entrega-{intento}", true, comando, salidas, rutaIcono, entorno, componentes));
    }

    public JsonNode detectar(String token, long instalacion, long id) throws IOException {
        JsonNode repo = permitido(token,instalacion,id);
        return github.requisitos(repo.path("nombre").asText(), token);
    }

    private JsonNode permitido(String token, long instalacion, long id) throws IOException {
        JsonNode repo = github.repositorios(token).stream()
            .filter(r -> r.path("instalacion").asLong() == instalacion && r.path("id").asLong() == id)
            .filter(r -> r.path("administra").asBoolean())
            .findFirst().orElseThrow(() ->
                new SecurityException("La cuenta necesita permiso de administración en ese repositorio instalado."));
        if (!github.administra(token, repo.path("nombre").asText())) {
            throw new SecurityException("La cuenta necesita permiso de administración en ese repositorio instalado.");
        }
        return repo;
    }

    public void evento(String tipo, JsonNode datos) {
        String accion = datos.path("action").asText();
        long instalacion = datos.path("installation").path("id").asLong();
        if (instalacion <= 0) return;
        if ("installation".equals(tipo) && ("deleted".equals(accion) || "suspend".equals(accion))) {
            repositorio.desactivarInstalacion(instalacion);
            return;
        }
        if ("installation_repositories".equals(tipo) && "removed".equals(accion)) {
            for (JsonNode r : datos.path("repositories_removed")) {
                repositorio.desactivarRepositorio(instalacion, r.path("id").asLong());
            }
            return;
        }
        if (!"workflow_run".equals(tipo) || !"completed".equals(accion)) return;
        JsonNode run = datos.path("workflow_run");
        long repos = datos.path("repository").path("id").asLong();
        long workflow = run.path("workflow_id").asLong();
        long id = run.path("id").asLong();
        int intento = run.path("run_attempt").asInt();
        if (repos > 0 && workflow > 0 && id > 0 && intento > 0) {
            repositorio.encolar(instalacion, repos, workflow, id, intento);
        }
    }
}
