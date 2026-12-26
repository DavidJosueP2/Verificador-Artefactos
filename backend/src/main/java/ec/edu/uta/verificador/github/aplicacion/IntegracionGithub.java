package ec.edu.uta.verificador.github.aplicacion;

import com.fasterxml.jackson.databind.JsonNode;
import ec.edu.uta.verificador.github.dominio.ProyectoGithub;
import ec.edu.uta.verificador.github.dominio.PullRequestGithub;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class IntegracionGithub {
    private final GithubRemoto github;
    private final RepositorioGithub repositorio;
    private final Map<String, PullConsultado> pulls = new LinkedHashMap<String, PullConsultado>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, PullConsultado> anterior) {
            return size() > 128;
        }
    };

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

    public PullRequestGithub consultarPull(ProyectoGithub proyecto, int numero) throws IOException {
        return consultarPulls(proyecto, Collections.singletonList(numero)).stream().findFirst()
            .orElseThrow(() -> new IOException("No se pudieron consultar los datos del pull request."));
    }

    public List<PullRequestGithub> consultarPulls(ProyectoGithub proyecto, List<Integer> numeros) {
        Map<Integer, PullRequestGithub> resultado = new LinkedHashMap<>();
        List<Integer> pendientes = new ArrayList<>();
        synchronized (pulls) {
            for (int numero : numeros) {
                PullConsultado anterior = pulls.get(clavePull(proyecto, numero));
                if (anterior != null && anterior.vence.isAfter(Instant.now())) {
                    resultado.put(numero, anterior.datos);
                } else {
                    pendientes.add(numero);
                }
            }
        }
        if (pendientes.isEmpty()) return new ArrayList<>(resultado.values());

        String token;
        String nombre;
        try {
            token = github.tokenInstalacion(proyecto);
            JsonNode repo = github.repositorioInstalado(proyecto, token);
            nombre = repo.path("full_name").asText();
            if (repo.path("id").asLong() != proyecto.repositorio || nombre.isEmpty()) {
                throw new IOException("GitHub devolvió otro repositorio.");
            }
        } catch (IOException error) {
            return new ArrayList<>(resultado.values());
        }

        if (pendientes.size() > 1) {
            // Una página de GitHub resuelve la mayoría de los PR recientes.
            try {
                JsonNode recientes = github.pullsRecientes(nombre, token);
                if (recientes != null && recientes.isArray()) {
                    for (JsonNode pr : recientes) {
                        int numero = pr.path("number").asInt();
                        if (!pendientes.contains(numero)) continue;
                        try {
                            resultado.put(numero, registrarPull(proyecto, numero, nombre, pr));
                        } catch (IOException incompleto) {
                            // La consulta individual permite recuperar los datos que falten.
                        }
                    }
                }
            } catch (IOException error) {
                // Se conservan los datos disponibles y se consultan por número los restantes.
            }
        }
        for (int numero : pendientes) {
            if (resultado.containsKey(numero)) continue;
            try {
                resultado.put(numero, registrarPull(proyecto, numero, nombre, github.pull(nombre, token, numero)));
            } catch (IOException error) {
                // Una incidencia de GitHub no impide mostrar los demás pull requests.
            }
        }
        return new ArrayList<>(resultado.values());
    }

    private static String clavePull(ProyectoGithub proyecto, int numero) {
        return proyecto.id + ":" + proyecto.instalacion + ":" + proyecto.repositorio + ":" + numero;
    }

    private PullRequestGithub registrarPull(ProyectoGithub proyecto, int numero, String nombre, JsonNode pr)
            throws IOException {
        String titulo = pr.path("title").asText("").trim();
        if (pr.path("number").asInt() != numero || titulo.isEmpty()
                || pr.path("base").path("repo").path("id").asLong() != proyecto.repositorio) {
            throw new IOException("GitHub devolvió otro pull request o sus datos están incompletos.");
        }
        JsonNode usuario = pr.path("user");
        String autor = usuario.path("login").asText(null);
        PullRequestGithub datos = new PullRequestGithub(numero, titulo, autor,
            urlGithub(usuario.path("avatar_url").asText(null), "avatars[0-9]*\\.githubusercontent\\.com"),
            urlGithub(usuario.path("html_url").asText(null), "github\\.com"), nombre);
        synchronized (pulls) {
            pulls.put(clavePull(proyecto, numero), new PullConsultado(datos));
        }
        return datos;
    }

    private static String urlGithub(String valor, String dominio) {
        if (valor == null) return null;
        try {
            URI uri = URI.create(valor);
            String host = uri.getHost();
            return "https".equals(uri.getScheme()) && uri.getUserInfo() == null && host != null
                && host.matches(dominio) ? valor : null;
        } catch (IllegalArgumentException invalida) {
            return null;
        }
    }

    private static final class PullConsultado {
        final PullRequestGithub datos;
        final Instant vence = Instant.now().plusSeconds(90);

        PullConsultado(PullRequestGithub datos) {
            this.datos = datos;
        }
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
