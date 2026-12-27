package ec.edu.uta.verificador.github.infraestructura;

import com.fasterxml.jackson.databind.JsonNode;
import ec.edu.uta.verificador.entornos.Requisitos;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import ec.edu.uta.verificador.github.aplicacion.GithubRemoto;
import ec.edu.uta.verificador.github.dominio.ProyectoGithub;
import org.apache.http.client.config.RequestConfig;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpUriRequest;
import org.apache.http.client.methods.RequestBuilder;
import org.apache.http.entity.ContentType;
import org.apache.http.entity.StringEntity;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClients;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

import javax.annotation.PreDestroy;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.Signature;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Component
class GithubHttp implements GithubRemoto {
    private static final String API = "https://api.github.com";
    private static final String CHECK = "EEASA / Verificación de artefactos";
    private static final String MARCA_COMENTARIO = "<!-- consta-origen:verificacion-pr -->\n";
    private static final long MAX_JSON = 5L * 1024 * 1024;
    private static final long MAX_ARCHIVO = 156L * 1024 * 1024;
    private final CloseableHttpClient cliente;
    private final ConfiguracionGithub config;
    private final ObjectMapper json;

    @Autowired
    GithubHttp(ConfiguracionGithub config, ObjectMapper json) {
        this(config, json, HttpClients.custom().disableRedirectHandling().disableCookieManagement()
            .setDefaultRequestConfig(RequestConfig.custom().setConnectTimeout(6000)
                .setConnectionRequestTimeout(6000).setSocketTimeout(25000).build()).build());
    }

    GithubHttp(ConfiguracionGithub config, ObjectMapper json, CloseableHttpClient cliente) {
        this.config = config;
        this.json = json;
        this.cliente = cliente;
    }

    @Override
    public boolean habilitado() {
        return config.habilitado();
    }

    @Override
    public URI interfaz() {
        return config.interfaz;
    }

    @Override
    public URI autorizar(String estado, String desafio) {
        return UriComponentsBuilder.fromHttpUrl("https://github.com/login/oauth/authorize")
            .queryParam("client_id", config.clientId).queryParam("redirect_uri", config.callback)
            .queryParam("state", estado).queryParam("code_challenge", desafio).queryParam("code_challenge_method", "S256")
            .build().encode().toUri();
    }

    @Override
    public URI instalar() {
        return URI.create("https://github.com/apps/" + config.slug + "/installations/new");
    }

    @Override
    public URI administrarInstalacion(ProyectoGithub proyecto) throws IOException {
        JsonNode instalacion = get("/app/installations/" + proyecto.instalacion, jwt());
        String url = instalacion.path("html_url").asText();
        String ruta = "/settings/installations/" + proyecto.instalacion;
        if (instalacion.path("id").asLong() != proyecto.instalacion
                || !url.matches("https://github\\.com(?:/organizations/[a-zA-Z0-9-]+)?" + ruta)) {
            throw new IOException("GitHub no devolvió una ruta válida para esta instalación.");
        }
        return URI.create(url);
    }

    @Override
    public String intercambio(String codigo, String verificador) throws IOException {
        ObjectNode body = json.createObjectNode().put("client_id", config.clientId).put("client_secret", config.clientSecret)
            .put("code", codigo).put("code_verifier", verificador).put("redirect_uri", config.callback);
        RequestBuilder req = RequestBuilder.post("https://github.com/login/oauth/access_token")
            .setHeader("Accept", "application/json").setEntity(entidad(body));
        JsonNode respuesta = enviar(req.build());
        return token(respuesta.path("access_token").asText());
    }

    @Override
    public JsonNode usuario(String token) throws IOException {
        return get("/user", token);
    }

    @Override
    public List<JsonNode> repositorios(String token) throws IOException {
        List<JsonNode> salida = new ArrayList<>();
        for (JsonNode instalacion : paginas("/user/installations", "installations", token)) {
            long id = instalacion.path("id").asLong();
            if (id <= 0 || instalacion.path("suspended_at").isTextual()) continue;
            for (JsonNode repositorio : paginas("/user/installations/" + id + "/repositories", "repositories", token)) {
                ObjectNode elemento = json.createObjectNode().put("id", repositorio.path("id").asLong())
                    .put("instalacion", id).put("nombre", repositorio.path("full_name").asText())
                    .put("privado", repositorio.path("private").asBoolean())
                    .put("administra", repositorio.path("permissions").path("admin").asBoolean(true));
                salida.add(elemento);
            }
        }
        return salida;
    }

    @Override
    public List<JsonNode> workflows(String token, String repo) throws IOException {
        List<JsonNode> salida = new ArrayList<>();
        for (JsonNode wf : paginas(ruta(repo) + "/actions/workflows", "workflows", token)) {
            if ("active".equals(wf.path("state").asText())) {
                salida.add(json.createObjectNode().put("id", wf.path("id").asLong())
                    .put("nombre", wf.path("name").asText()).put("ruta", wf.path("path").asText()));
            }
        }
        return salida;
    }

    @Override
    public boolean administra(String token, String repo) throws IOException {
        return get(ruta(repo), token).path("permissions").path("admin").asBoolean();
    }

    @Override
    public String tokenInstalacion(ProyectoGithub proyecto) throws IOException {
        ObjectNode body = json.createObjectNode();
        body.putArray("repository_ids").add(proyecto.repositorio);
        JsonNode respuesta = enviar(api("POST", "/app/installations/" + proyecto.instalacion + "/access_tokens", jwt(), body));
        return token(respuesta.path("token").asText());
    }

    @Override
    public JsonNode repositorioInstalado(ProyectoGithub proyecto, String token) throws IOException {
        for (JsonNode repo : paginas("/installation/repositories", "repositories", token)) {
            if (repo.path("id").asLong() == proyecto.repositorio) {
                return get(ruta(repo.path("full_name").asText()), token);
            }
        }
        throw new IOException("La instalación ya no tiene acceso al repositorio.");
    }

    @Override
    public JsonNode requisitos(String repositorio, String token) throws IOException {
        String base = ruta(repositorio) + "/git/";
        JsonNode arbol = get(base + "trees/HEAD?recursive=1", token);
        Requisitos resultado = new Requisitos(json);
        resultado.datos.put("parcial",arbol.path("truncated").asBoolean());
        resultado.datos.put("arbolParcial",arbol.path("truncated").asBoolean());
        List<JsonNode> archivos = new ArrayList<>();
        for (JsonNode nodo : arbol.path("tree")) {
            String tipo = nodo.path("type").asText();
            if ("tree".equals(tipo) || "blob".equals(tipo)) resultado.registrar(nodo.path("path").asText(), "tree".equals(tipo));
            if ("blob".equals(nodo.path("type").asText()) && resultado.admite(nodo.path("path").asText()))
                archivos.add(nodo);
        }
        archivos.sort(java.util.Comparator.comparingInt(n -> n.path("path").asText().length()));
        int leidos = 0;
        for (JsonNode nodo : archivos) {
            String sha = nodo.path("sha").asText();
            if (leidos >= 36 || nodo.path("size").asLong() > 128*1024 || !sha.matches("[0-9a-f]{40}")) {
                resultado.datos.put("parcial",true);
                continue;
            }
            leidos++;
            try {
                JsonNode blob = get(base+"blobs/"+sha,token);
                if (!"base64".equals(blob.path("encoding").asText())) {
                    resultado.datos.put("parcial",true);
                    continue;
                }
                String texto = new String(Base64.getMimeDecoder().decode(blob.path("content").asText()),
                    java.nio.charset.StandardCharsets.UTF_8);
                resultado.leer(nodo.path("path").asText(), texto);
            } catch (IOException | IllegalArgumentException error) {
                resultado.datos.put("parcial",true);
            }
        }
        return resultado.datos;
    }

    @Override
    public byte[] leerIcono(String repositorio, String archivo, String token) throws IOException {
        HttpUriRequest req = RequestBuilder.copy(api("GET", ruta(repositorio) + "/contents/" + archivo, token, null))
            .setHeader("Accept", "application/vnd.github.raw+json")
            .setConfig(RequestConfig.custom().setConnectTimeout(4000).setConnectionRequestTimeout(4000).setSocketTimeout(5000).build())
            .build();
        try (CloseableHttpResponse respuesta = cliente.execute(req);
             ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            if (respuesta.getStatusLine().getStatusCode() == 404) return new byte[0];
            exigirExito(respuesta);
            copiar(respuesta, bytes, 128 * 1024L, 5);
            return bytes.toByteArray();
        }
    }

    @Override
    public JsonNode intento(String repo, String token, long run, int intento) throws IOException {
        return get(ruta(repo) + "/actions/runs/" + run + "/attempts/" + intento, token);
    }

    @Override
    public JsonNode pull(String repo, String token, int numero) throws IOException {
        return get(ruta(repo) + "/pulls/" + numero, token);
    }

    @Override
    public JsonNode pullsRecientes(String repo, String token) throws IOException {
        return get(ruta(repo) + "/pulls?state=all&sort=updated&direction=desc&per_page=50", token);
    }

    @Override
    public List<JsonNode> pulls(String repo, String token, String sha) throws IOException {
        return paginas(ruta(repo) + "/commits/" + sha + "/pulls", "", token);
    }

    @Override
    public List<JsonNode> artefactos(String repo, String token, long run) throws IOException {
        return paginas(ruta(repo) + "/actions/runs/" + run + "/artifacts", "artifacts", token);
    }

    @Override
    public void descargar(String repo, String token, long artefacto, Path destino) throws IOException {
        descargar(ruta(repo) + "/actions/artifacts/" + artefacto + "/zip", token, destino, false);
    }

    @Override
    public String revisionRama(String repo, String token, String rama) throws IOException {
        return get(ruta(repo) + "/commits/" + URLEncoder.encode(rama, "UTF-8"), token).path("sha").asText();
    }

    @Override
    public void descargarFuente(String repo, String token, String commit, Path destino) throws IOException {
        if (!commit.matches("[0-9a-f]{40}")) throw new IllegalArgumentException("Revisión inválida.");
        descargar(ruta(repo) + "/zipball/" + commit, token, destino, true);
    }

    private void descargar(String ruta, String token, Path destino, boolean fuente) throws IOException {
        URI descarga;
        try (CloseableHttpResponse respuesta = cliente.execute(api("GET", ruta, token, null))) {
            if (respuesta.getStatusLine().getStatusCode() != 302 || respuesta.getFirstHeader("Location") == null) {
                throw new IOException("GitHub no entregó la URL temporal del artefacto.");
            }
            descarga = URI.create(respuesta.getFirstHeader("Location").getValue());
            if (fuente ? !destinoFuente(descarga) : !destinoAdmitido(descarga))
                throw new IOException("GitHub indicó un destino de descarga no admitido.");
        }
        // La URL temporal autoriza la descarga. El token de instalación se queda en api.github.com.
        try (CloseableHttpResponse respuesta = cliente.execute(RequestBuilder.get(descarga).build());
             OutputStream salida = Files.newOutputStream(destino)) {
            exigirExito(respuesta);
            copiar(respuesta, salida, MAX_ARCHIVO, 120);
        }
    }

    private static boolean destinoFuente(URI uri) {
        return "https".equals(uri.getScheme()) && "codeload.github.com".equalsIgnoreCase(uri.getHost())
            && uri.getUserInfo() == null && uri.getFragment() == null && (uri.getPort() == -1 || uri.getPort() == 443);
    }

    static boolean destinoAdmitido(URI uri) {
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        return "https".equals(uri.getScheme()) && uri.getUserInfo() == null && uri.getFragment() == null
            && (uri.getPort() == -1 || uri.getPort() == 443)
            && (host.endsWith(".blob.core.windows.net") || host.endsWith(".actions.githubusercontent.com")
                || host.equals("objects.githubusercontent.com"));
    }

    @Override
    public long iniciarCheck(String repo, String token, String sha, UUID proyecto, UUID ejecucion) throws IOException {
        String id = "eeasa-" + ejecucion;
        String checks = ruta(repo) + "/commits/" + sha + "/check-runs?app_id=" + config.appId +
            "&check_name=" + URLEncoder.encode(CHECK, "UTF-8") + "&filter=all";
        for (JsonNode anterior : paginas(checks, "check_runs", token)) {
            if (id.equals(anterior.path("external_id").asText())) return anterior.path("id").asLong();
        }
        ObjectNode body = json.createObjectNode().put("name", CHECK).put("head_sha", sha)
            .put("external_id", id).put("status", "in_progress").put("details_url", expediente(proyecto, ejecucion).toString());
        body.putObject("output").put("title", "Revisión en curso").put("summary", "Preparando las evidencias de la compilación.");
        long check = enviar(api("POST", ruta(repo) + "/check-runs", token, body)).path("id").asLong();
        if (check <= 0) throw new IOException("El check no tiene un identificador válido.");
        return check;
    }

    @Override
    public void completarCheck(String repo, String token, long check, String conclusion, String resumen,
                               UUID proyecto, UUID ejecucion) throws IOException {
        ObjectNode body = json.createObjectNode().put("status", "completed").put("conclusion", conclusion)
            .put("details_url", expediente(proyecto, ejecucion).toString());
        body.putObject("output").put("title", "Resultado de verificación").put("summary", resumen);
        enviar(api("PATCH", ruta(repo) + "/check-runs/" + check, token, body));
    }

    @Override
    public void actualizarComentarioPr(String repo, String token, int pr, String sha, String cuerpo) throws IOException {
        String repositorio = ruta(repo);
        JsonNode actual = pull(repo, token, pr);
        if (actual.path("number").asInt() != pr) throw new IOException("GitHub devolvió otro pull request.");
        if (!"open".equals(actual.path("state").asText()) || !sha.equals(actual.path("head").path("sha").asText())) return;

        String rutaComentarios = repositorio + "/issues/" + pr + "/comments";
        String contenido = MARCA_COMENTARIO + cuerpo;
        ObjectNode entrada = json.createObjectNode().put("body", contenido);
        for (JsonNode comentario : paginas(rutaComentarios, "", token)) {
            String anterior = comentario.path("body").asText();
            if (!anterior.startsWith(MARCA_COMENTARIO) || !autorComentario(comentario)) continue;
            long id = comentario.path("id").asLong();
            if (id <= 0) throw new IOException("GitHub no devolvió el identificador del comentario.");
            if (!contenido.equals(anterior)) enviar(api("PATCH", repositorio + "/issues/comments/" + id, token, entrada));
            return;
        }
        enviar(api("POST", rutaComentarios, token, entrada));
    }

    private boolean autorComentario(JsonNode comentario) {
        JsonNode usuario = comentario.path("user");
        if (!"Bot".equals(usuario.path("type").asText())) return false;
        String app = comentario.path("performed_via_github_app").path("id").asText();
        return app.isEmpty() ? (config.slug + "[bot]").equalsIgnoreCase(usuario.path("login").asText()) : config.appId.equals(app);
    }

    private List<JsonNode> paginas(String path, String campo, String token) throws IOException {
        List<JsonNode> salida = new ArrayList<>();
        for (int pagina = 1; pagina <= 40; pagina++) {
            JsonNode cuerpo = get(path + (path.contains("?") ? "&" : "?") + "per_page=100&page=" + pagina, token);
            JsonNode items = campo.isEmpty() ? cuerpo : cuerpo.path(campo);
            if (!items.isArray()) throw new IOException("La respuesta paginada de GitHub es inesperada.");
            Iterator<JsonNode> cursor = items.elements();
            cursor.forEachRemaining(salida::add);
            if (items.size() < 100) return salida;
        }
        throw new IOException("La lista supera el máximo de paginación del servicio local.");
    }

    private JsonNode get(String ruta, String token) throws IOException {
        return enviar(api("GET", ruta, token, null));
    }

    private HttpUriRequest api(String metodo, String ruta, String token, JsonNode body) {
        RequestBuilder req = RequestBuilder.create(metodo).setUri(API + ruta)
            .setHeader("Accept", "application/vnd.github+json").setHeader("X-GitHub-Api-Version", "2022-11-28")
            .setHeader("Authorization", "Bearer " + token).setHeader("User-Agent", "Verificador-EEASA");
        if (body != null) req.setEntity(entidad(body));
        return req.build();
    }

    private static StringEntity entidad(JsonNode body) {
        return new StringEntity(body.toString(), ContentType.APPLICATION_JSON);
    }

    private JsonNode enviar(HttpUriRequest request) throws IOException {
        try (CloseableHttpResponse respuesta = cliente.execute(request);
             ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            exigirExito(respuesta);
            copiar(respuesta, bytes, MAX_JSON, 30);
            return json.readTree(bytes.toByteArray());
        }
    }

    private static void copiar(CloseableHttpResponse respuesta, OutputStream salida, long maximo, long segundos)
            throws IOException {
        if (respuesta.getEntity() == null || respuesta.getEntity().getContentLength() > maximo) {
            throw new IOException("Respuesta de GitHub vacía o demasiado grande.");
        }
        long vence = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(segundos);
        try (InputStream datos = respuesta.getEntity().getContent()) {
            byte[] bloque = new byte[65536];
            long total = 0;
            int n;
            while ((n = datos.read(bloque)) != -1) {
                total += n;
                if (total > maximo || System.nanoTime() > vence) throw new IOException("Respuesta fuera de límites.");
                salida.write(bloque, 0, n);
            }
        }
    }

    private static void exigirExito(CloseableHttpResponse r) throws IOException {
        int status = r.getStatusLine().getStatusCode();
        if (status < 200 || status >= 300) throw new IOException("GitHub respondió HTTP " + status + ".");
    }

    private static String token(String valor) throws IOException {
        if (valor.isEmpty() || valor.length() > 4096 || valor.matches("(?s).*\\s.*")) {
            throw new IOException("GitHub no devolvió un token utilizable.");
        }
        return valor;
    }

    private static String ruta(String repo) {
        if (!repo.matches("[a-zA-Z0-9_-]+/[a-zA-Z0-9_.-]+")) throw new IllegalArgumentException("Repositorio inválido.");
        return "/repos/" + repo;
    }

    private String jwt() throws IOException {
        try {
            long ahora = Instant.now().getEpochSecond();
            String header = base64(json.createObjectNode().put("alg", "RS256").put("typ", "JWT").toString());
            String claims = base64(json.createObjectNode().put("iss", config.clientId)
                .put("iat", ahora - 30).put("exp", ahora + 480).toString());
            String mensaje = header + "." + claims;
            Signature firma = Signature.getInstance("SHA256withRSA");
            firma.initSign(config.llave);
            firma.update(mensaje.getBytes(StandardCharsets.US_ASCII));
            return mensaje + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(firma.sign());
        } catch (Exception ex) {
            throw new IOException("No se pudo autenticar la GitHub App.", ex);
        }
    }

    private static String base64(String json) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }

    @PreDestroy
    void cerrar() throws IOException {
        cliente.close();
    }
}
