package ec.edu.uta.verificador.github.aplicacion;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import ec.edu.uta.verificador.github.dominio.Construccion;
import ec.edu.uta.verificador.github.dominio.ProyectoGithub;
import ec.edu.uta.verificador.verificacion.aplicacion.RevisarEntrega;
import ec.edu.uta.verificador.verificacion.aplicacion.VistaRevision;
import ec.edu.uta.verificador.verificacion.dominio.ContextoConfianza;
import ec.edu.uta.verificador.verificacion.dominio.Estado;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class ConstruirEnServidor {
    private final RepositorioConstrucciones cola;
    private final RepositorioGithub proyectos;
    private final GithubRemoto github;
    private final RevisarEntrega revisiones;
    private final ObjectMapper json;

    public ConstruirEnServidor(RepositorioConstrucciones cola, RepositorioGithub proyectos, GithubRemoto github,
                               RevisarEntrega revisiones, ObjectMapper json) {
        this.cola = cola;
        this.proyectos = proyectos;
        this.github = github;
        this.revisiones = revisiones;
        this.json = json;
    }

    public Optional<Long> propietario(UUID id) {
        return cola.propietario(id);
    }

    public List<Construccion> listar(UUID id, long usuario) throws IOException {
        propio(id, usuario);
        return cola.listar(id);
    }

    public Optional<Construccion> buscar(UUID proyecto, UUID revision, long usuario) throws IOException {
        propio(proyecto, usuario);
        return cola.buscar(proyecto, revision);
    }

    public void iniciar(UUID id, long usuario, String tokenUsuario) throws IOException {
        ProyectoGithub proyecto = propio(id, usuario);
        if (!proyecto.activo || proyecto.comando == null) throw new IllegalArgumentException("Activa la compilación en servidor.");
        String token = github.tokenInstalacion(proyecto);
        JsonNode repo = github.repositorioInstalado(proyecto, token);
        String nombre = repo.path("full_name").asText();
        if (repo.path("id").asLong() != proyecto.repositorio || !github.administra(tokenUsuario, nombre))
            throw new SecurityException("Tu cuenta ya no administra el repositorio.");
        String rama = repo.path("default_branch").asText();
        if (rama.isEmpty() || rama.length() > 238) throw new IOException("No se pudo determinar la rama predeterminada.");
        String revision = github.revisionRama(nombre, token, rama);
        if (!Construccion.revisionValida(revision)) throw new IOException("No se obtuvo una revisión concreta.");
        cola.encolar(proyecto, "manual-" + UUID.randomUUID(), revision, "refs/heads/" + rama, null);
    }

    public void pullRequest(JsonNode payload) {
        String accion = payload.path("action").asText();
        if (!"opened".equals(accion) && !"reopened".equals(accion) && !"synchronize".equals(accion)) return;
        long instalacion = payload.path("installation").path("id").asLong();
        long repo = payload.path("repository").path("id").asLong();
        int numero = payload.path("number").asInt();
        JsonNode head = payload.path("pull_request").path("head");
        String sha = head.path("sha").asText();
        String rama = head.path("ref").asText();
        if (instalacion <= 0 || repo <= 0 || numero <= 0 || head.path("repo").path("id").asLong() != repo
                || !Construccion.revisionValida(sha) || rama.isEmpty() || rama.length() > 238) return;
        cola.proyectoServidor(instalacion, repo).ifPresent(p ->
            cola.encolar(p, "pr-" + numero + "-" + sha, sha, "refs/heads/" + rama, numero));
    }

    public Optional<Construccion> reclamar() {
        return cola.reclamar();
    }

    public Path fuente(UUID id, UUID reclamo) throws IOException {
        Construccion c = cola.autorizar(id, reclamo).orElseThrow(FileNotFoundException::new);
        ProyectoGithub p = proyectos.proyecto(c.proyecto).orElseThrow(FileNotFoundException::new);
        String token = github.tokenInstalacion(p);
        JsonNode repo = github.repositorioInstalado(p, token);
        if (repo.path("id").asLong() != p.repositorio) throw new IOException("Repositorio fuera de la instalación.");
        Path archivo = Files.createTempFile("fuente-eeasa-", ".zip");
        try {
            github.descargarFuente(repo.path("full_name").asText(), token, c.revision, archivo);
            return archivo;
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(archivo);
            throw e;
        }
    }

    public void resultado(UUID id, UUID reclamo, InputStream zip, String huella, String bitacora) throws IOException {
        Construccion c = cola.autorizar(id, reclamo).orElseThrow(FileNotFoundException::new);
        if (zip != null && (huella == null || !huella.matches("[0-9a-f]{64}"))) {
            throw new IllegalArgumentException("Huella de entrega inválida.");
        }
        if (!cola.recibir(id, reclamo)) throw new FileNotFoundException();
        String log = limitar(bitacora, 26000);
        if (zip == null) {
            cola.fallar(id, "El comando falló o no produjo las salidas configuradas.", log);
            return;
        }
        try {
            ProyectoGithub p = proyectos.proyecto(c.proyecto).orElseThrow(FileNotFoundException::new);
            byte[] procedencia = json.writeValueAsBytes(procedencia(c, p, huella));
            revisiones.recibirGithub(id, "entrega.zip", zip, new ByteArrayInputStream(procedencia), null, ContextoConfianza.preliminar());
            cola.guardarEntrega(id, id, log);
        } catch (IOException | RuntimeException e) {
            cola.fallar(id, "La entrega no se pudo registrar para verificación.", log);
            throw e;
        }
    }

    private ObjectNode procedencia(Construccion c, ProyectoGithub p, String huella) {
        ObjectNode statement = json.createObjectNode().put("_type", "https://in-toto.io/Statement/v1")
            .put("predicateType", "https://slsa.dev/provenance/v1");
        statement.putArray("subject").addObject().put("name", "entrega.zip").putObject("digest").put("sha256", huella);
        ObjectNode predicado = statement.putObject("predicate");
        ObjectNode definicion = predicado.putObject("buildDefinition")
            .put("buildType", "urn:eeasa:constructor-contenedor:v1");
        definicion.putObject("externalParameters").put("repository", p.nombreRepositorio)
            .put("revision", c.revision).put("ref", c.referencia).put("command", c.comando).put("outputs", c.salidas);
        definicion.putArray("resolvedDependencies").addObject().put("uri", "git+https://github.com/" + p.nombreRepositorio)
            .putObject("digest").put("gitCommit", c.revision);
        ObjectNode ejecucion = predicado.putObject("runDetails");
        ejecucion.putObject("builder").put("id", "urn:eeasa:constructor-local");
        ejecucion.putObject("metadata").put("invocationId", "urn:uuid:" + c.id);
        return statement;
    }

    @Scheduled(fixedDelay = 5000)
    void actualizar() {
        cola.caducar();
        for (Construccion c : cola.revisar()) {
            revisiones.consultar(c.entrega).ifPresent(revision -> {
                if (revision.estado == Estado.COMPLETADA) cola.completar(c.id);
                if (revision.estado == Estado.FALLIDA) cola.fallar(c.id, "Falló la verificación de la entrega.", null);
            });
        }
        if (!github.habilitado()) return;
        for (Construccion c : cola.notificar()) {
            try {
                notificar(c);
            } catch (IOException | RuntimeException e) {
                cola.posponerCheck(c.id);
            }
        }
    }

    private void notificar(Construccion c) throws IOException {
        ProyectoGithub p = proyectos.proyecto(c.proyecto).orElseThrow(FileNotFoundException::new);
        String token = github.tokenInstalacion(p);
        JsonNode repositorio = github.repositorioInstalado(p, token);
        if (repositorio.path("id").asLong() != p.repositorio) throw new IOException("El repositorio de publicación cambió.");
        String repo = repositorio.path("full_name").asText();
        long check = c.check == null ? github.iniciarCheck(repo, token, c.revision, c.proyecto, c.id) : c.check;
        if (c.check == null) cola.guardarCheck(c.id, check);
        if (!c.terminada()) return;
        if (c.estado == Construccion.Estado.FALLIDA) {
            github.completarCheck(repo, token, check, "failure", c.mensaje, c.proyecto, c.id);
        } else {
            VistaRevision r = revisiones.consultar(c.entrega).orElseThrow(FileNotFoundException::new);
            JsonNode informe = json.valueToTree(r.informe);
            String decision = informe.path("decision").asText("NO_DETERMINADA");
            String conclusion = "SATISFACE_PERFIL".equals(decision) ? "success"
                : "NO_SATISFACE_PERFIL".equals(decision) ? "failure" : "neutral";
            StringBuilder resumen = new StringBuilder("Construcción y verificación en el servidor. **")
                .append(decision).append("**\n\n| Control | Resultado |\n|---|---|\n");
            for (JsonNode control : informe.path("controles")) {
                String codigo = control.path("id").asText();
                String estado = control.path("estado").asText();
                if (codigo.matches("[A-Z0-9.-]+") && estado.matches("[A-Z_]+"))
                    resumen.append("| ").append(codigo).append(" | ").append(estado).append(" |\n");
            }
            github.completarCheck(repo, token, check, conclusion, resumen.toString(), c.proyecto, c.id);
        }
        cola.confirmarCheck(c.id);
    }

    private ProyectoGithub propio(UUID id, long usuario) throws IOException {
        return proyectos.proyecto(id).filter(p -> p.usuario == usuario).orElseThrow(FileNotFoundException::new);
    }

    static String limitar(String texto, int limite) {
        if (texto == null) return null;
        String sinNulos = texto.replace("\0", "");
        return sinNulos.length() <= limite ? sinNulos : sinNulos.substring(sinNulos.length() - limite);
    }
}
