package ec.edu.uta.verificador.github.aplicacion;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.MissingNode;
import ec.edu.uta.verificador.github.dominio.EjecucionGithub;
import ec.edu.uta.verificador.github.dominio.ProyectoGithub;
import ec.edu.uta.verificador.verificacion.aplicacion.VistaRevision;
import ec.edu.uta.verificador.verificacion.dominio.ContextoConfianza;
import ec.edu.uta.verificador.verificacion.dominio.Estado;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.zip.ZipException;

@Service
class ProcesarCompilacionGithub {
    private static final Logger LOG = LoggerFactory.getLogger(ProcesarCompilacionGithub.class);
    private final GithubRemoto github;
    private final RepositorioGithub repositorio;
    private final PrepararArtefactoGithub artefactos;
    private final ObjectMapper json;

    ProcesarCompilacionGithub(GithubRemoto github, RepositorioGithub repositorio,
                              PrepararArtefactoGithub artefactos, ObjectMapper json) {
        this.github = github;
        this.repositorio = repositorio;
        this.artefactos = artefactos;
        this.json = json;
    }

    @Scheduled(fixedDelayString = "${verificador.github.demora:2000}")
    void procesar() {
        if (!github.habilitado()) return;
        repositorio.reclamar().ifPresent(this::procesar);
    }

    void procesar(EjecucionGithub trabajo) {
        ProyectoGithub p = repositorio.proyecto(trabajo.proyecto).orElseThrow(IllegalStateException::new);
        if (!p.activo && trabajo.check == null) {
            repositorio.fallar(trabajo.id, "El proyecto fue pausado antes de empezar la revisión.");
            return;
        }
        try {
            if (!p.activo && trabajo.estado != EjecucionGithub.Estado.PUBLICAR) {
                repositorio.prepararPublicacion(trabajo.id, "cancelled", "El proyecto fue pausado.");
            } else if (trabajo.estado == EjecucionGithub.Estado.ESPERA_REVISION) {
                recogerResultado(trabajo);
            } else {
                String token = github.tokenInstalacion(p);
                JsonNode informacion = github.repositorioInstalado(p, token);
                if (informacion.path("id").asLong() != p.repositorio) throw new IOException("El repositorio ya no coincide.");
                String repo = informacion.path("full_name").asText();
                if (trabajo.estado == EjecucionGithub.Estado.PUBLICAR) {
                    github.completarCheck(repo, token, trabajo.check, trabajo.conclusion, trabajo.resumen, trabajo.proyecto, trabajo.id);
                    repositorio.terminar(trabajo.id);
                } else {
                    importar(trabajo, p, repo, token, informacion.path("default_branch").asText());
                }
            }
        } catch (IOException | RuntimeException error) {
            // Evitar registrar URLs de descarga, tokens o datos de evidencias.
            LOG.warn("Error en la ejecución GitHub {} ({}).", trabajo.id, error.getClass().getSimpleName());
            if (trabajo.errores < 4) repositorio.reintentar(trabajo.id, trabajo.errores + 1);
            else if (trabajo.check != null && trabajo.estado != EjecucionGithub.Estado.PUBLICAR) {
                repositorio.prepararPublicacion(trabajo.id, "action_required",
                    "El servicio local no pudo obtener o verificar las evidencias. Revisa la conexión y ejecuta nuevamente el workflow.");
            } else repositorio.fallar(trabajo.id, "Se agotaron los reintentos. Comprueba la instalación, permisos y conectividad.");
        }
    }

    private void importar(EjecucionGithub t, ProyectoGithub p, String repo, String token, String ramaPredeterminada)
            throws IOException {
        JsonNode run = github.intento(repo, token, t.run, t.intento);
        if (run.path("id").asLong() != t.run || run.path("run_attempt").asInt() != t.intento
                || run.path("workflow_id").asLong() != t.workflow || run.path("repository").path("id").asLong() != p.repositorio
                || !"completed".equals(run.path("status").asText())) {
            throw new IOException("El intento consultado no coincide con el evento autorizado.");
        }
        String sha = run.path("head_sha").asText();
        if (!sha.matches("[0-9a-f]{40}")) throw new IOException("El commit de la compilación no es válido.");
        JsonNode pr = solicitudPull(p, repo, token, run, sha);
        String commit = pr.path("head").path("sha").asText(sha);
        int numero = pr.path("number").asInt();
        repositorio.registrarOrigen(t.id, ramaRegistrable(run.path("head_branch").asText()), sha,
            numero > 0 ? numero : null, numero > 0 ? ramaRegistrable(pr.path("base").path("ref").asText()) : null);
        if (t.check == null) {
            long check = github.iniciarCheck(repo, token, commit, t.proyecto, t.id);
            repositorio.registrarCheck(t.id, commit, check);
        }
        if (!"success".equals(run.path("conclusion").asText())) {
            repositorio.prepararPublicacion(t.id, "neutral", "El intento de compilación no produjo un resultado exitoso para revisar.");
            return;
        }
        if (artefactos.consultar(t.id).isPresent()) {
            repositorio.esperarRevision(t.id, t.id);
            return;
        }
        Instant inicio = Instant.parse(run.path("run_started_at").asText());
        List<JsonNode> candidatos = github.artefactos(repo, token, t.run).stream()
            .filter(a -> t.artefacto.equals(a.path("name").asText()) && !a.path("expired").asBoolean(true))
            .filter(a -> a.path("created_at").isTextual() && !Instant.parse(a.path("created_at").asText()).isBefore(inicio))
            .collect(Collectors.toList());
        if (candidatos.size() != 1 || candidatos.get(0).path("id").asLong() <= 0) {
            repositorio.prepararPublicacion(t.id, "action_required",
                "No hay un artefacto vigente e inequívoco para este intento con el nombre configurado.");
            return;
        }
        Path descarga = Files.createTempFile("github-artefacto-", ".zip");
        try {
            github.descargar(repo, token, candidatos.get(0).path("id").asLong(), descarga);
            ContextoConfianza confianza = perfil(p, repo, token, ramaPredeterminada, run);
            artefactos.importar(t.id, descarga, confianza);
            repositorio.esperarRevision(t.id, t.id);
        } catch (IllegalArgumentException | ZipException forma) {
            repositorio.prepararPublicacion(t.id, "action_required",
                "El artefacto de Actions no coincide con el contrato. Publica una entrega y sus evidencias opcionales en la raíz.");
        } finally {
            Files.deleteIfExists(descarga);
        }
    }

    private JsonNode solicitudPull(ProyectoGithub p, String repo, String token, JsonNode run, String sha) throws IOException {
        if (!"pull_request".equals(run.path("event").asText())) return MissingNode.getInstance();
        // En el evento y en la API se conserva el commit del intento. El PR pudo avanzar entretanto.
        for (JsonNode pr : run.path("pull_requests")) {
            if (pr.path("base").path("repo").path("id").asLong() == p.repositorio
                    && coincide(run, pr, sha)) return pr;
        }
        for (JsonNode pr : github.pulls(repo, token, sha)) {
            if (pr.path("base").path("repo").path("id").asLong() == p.repositorio
                    && coincide(run, pr, sha)) return pr;
        }
        return MissingNode.getInstance();
    }

    private static String ramaRegistrable(String rama) {
        return rama.isEmpty() || rama.length() > 255 || rama.chars().anyMatch(Character::isISOControl) ? null : rama;
    }

    private static boolean coincide(JsonNode run, JsonNode pr, String sha) {
        JsonNode head = pr.path("head");
        String commit = head.path("sha").asText();
        return commit.matches("[0-9a-f]{40}") &&
            head.path("repo").path("id").asLong(-1) == run.path("head_repository").path("id").asLong(-2) &&
            (sha.equals(commit) || sha.equals(pr.path("merge_commit_sha").asText()));
    }

    private ContextoConfianza perfil(ProyectoGithub p, String repo, String token, String rama, JsonNode run)
            throws IOException {
        if (rama.isEmpty() || !"push".equals(run.path("event").asText())
                || !rama.equals(run.path("head_branch").asText())
                || run.path("head_repository").path("id").asLong() != p.repositorio) {
            return ContextoConfianza.preliminar();
        }
        String ruta = github.workflows(token, repo).stream().filter(w -> w.path("id").asLong() == run.path("workflow_id").asLong())
            .map(w -> w.path("ruta").asText()).findFirst().orElse("");
        if (!ruta.matches("\\.github/workflows/[a-zA-Z0-9_.-]+\\.ya?ml")) return ContextoConfianza.preliminar();
        String workflow = "https://github.com/" + repo + "/" + ruta;
        String ref = "refs/heads/" + rama;
        Map<String, String> parametros = new LinkedHashMap<>();
        parametros.put("repository", repo);
        parametros.put("ref", ref);
        parametros.put("revision", run.path("head_sha").asText());
        return new ContextoConfianza(workflow + "@" + ref, "https://token.actions.githubusercontent.com",
            workflow + "#github-actions", workflow + "#entrega-war-angular-v1", parametros);
    }

    private void recogerResultado(EjecucionGithub t) throws IOException {
        VistaRevision r = artefactos.consultar(t.entrega).orElseThrow(() -> new IOException("No se encontró el expediente."));
        if (r.estado == Estado.EN_COLA || r.estado == Estado.EN_EJECUCION) {
            repositorio.esperar(t.id);
            return;
        }
        if (r.estado == Estado.FALLIDA || r.informe == null) {
            repositorio.prepararPublicacion(t.id, "action_required", "La revisión local falló antes de generar el informe.");
            return;
        }
        JsonNode informe = json.valueToTree(r.informe);
        String decision = informe.path("decision").asText();
        String resultado = "neutral";
        if ("SATISFACE_PERFIL".equals(decision)) resultado = "success";
        if ("NO_SATISFACE_PERFIL".equals(decision)) resultado = "failure";
        StringBuilder resumen = new StringBuilder("**").append(decision).append("**\n\n")
            .append("Perfil de verificación de la tesis. El resultado se limita al artefacto y la evidencia del intento.\n\n")
            .append("| Control | Estado |\n|---|---|\n");
        for (JsonNode control : informe.path("controles")) {
            String id = control.path("id").asText();
            String estado = control.path("estado").asText();
            if (id.matches("[A-Z0-9.-]+") && estado.matches("[A-Z_]+")) {
                resumen.append("| ").append(id).append(" | ").append(estado).append(" |\n");
            }
            if ("ERROR".equals(estado) && !"failure".equals(resultado)) resultado = "action_required";
        }
        repositorio.prepararPublicacion(t.id, resultado, resumen.toString());
    }
}
