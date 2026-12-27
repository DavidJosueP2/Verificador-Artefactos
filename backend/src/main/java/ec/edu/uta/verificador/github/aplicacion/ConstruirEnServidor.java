package ec.edu.uta.verificador.github.aplicacion;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import ec.edu.uta.verificador.github.dominio.Construccion;
import ec.edu.uta.verificador.verificacion.dominio.RegistroConstruccion;
import ec.edu.uta.verificador.github.dominio.ProyectoGithub;
import ec.edu.uta.verificador.verificacion.aplicacion.RevisarEntrega;
import ec.edu.uta.verificador.verificacion.aplicacion.ContratoConstruccion;
import ec.edu.uta.verificador.verificacion.aplicacion.VistaRevision;
import ec.edu.uta.verificador.verificacion.dominio.ContextoConfianza;
import ec.edu.uta.verificador.verificacion.dominio.Estado;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.zip.ZipFile;

@Service
public class ConstruirEnServidor {
    private static final int LIMITE_BITACORA = 270 * 1024;
    private static final Logger LOG = LoggerFactory.getLogger(ConstruirEnServidor.class);
    public static final String BUILDER_ID = "urn:eeasa:constructor-local";
    public static final String BUILD_TYPE = "urn:eeasa:constructor-contenedor:v1";
    private final RepositorioConstrucciones cola;
    private final RepositorioGithub proyectos;
    private final GithubRemoto github;
    private final RevisarEntrega revisiones;
    private final ObjectMapper json;
    private final FirmaDeConstruccion firmante;

    @Autowired
    public ConstruirEnServidor(RepositorioConstrucciones cola, RepositorioGithub proyectos, GithubRemoto github,
                               RevisarEntrega revisiones, ObjectMapper json, FirmaDeConstruccion firmante) {
        this.cola = cola;
        this.proyectos = proyectos;
        this.github = github;
        this.revisiones = revisiones;
        this.json = json;
        this.firmante = firmante;
    }

    public ConstruirEnServidor(RepositorioConstrucciones cola, RepositorioGithub proyectos, GithubRemoto github,
                               RevisarEntrega revisiones, ObjectMapper json) {
        this(cola, proyectos, github, revisiones, json, null);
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
        cola.encolar(proyecto, "manual-" + UUID.randomUUID(), revision, "refs/heads/" + rama, null, null);
    }

    public void pullRequest(JsonNode payload) {
        String accion = payload.path("action").asText();
        if (!"opened".equals(accion) && !"reopened".equals(accion) && !"synchronize".equals(accion)) return;
        long instalacion = payload.path("installation").path("id").asLong();
        long repo = payload.path("repository").path("id").asLong();
        int numero = payload.path("number").asInt();
        JsonNode pr = payload.path("pull_request");
        JsonNode head = pr.path("head");
        String sha = head.path("sha").asText();
        String rama = head.path("ref").asText();
        if (instalacion <= 0 || repo <= 0 || numero <= 0 || head.path("repo").path("id").asLong() != repo
                || !Construccion.revisionValida(sha) || rama.isEmpty() || rama.length() > 238) return;
        String destino = pr.path("base").path("ref").asText();
        String ramaDestino = destino.isEmpty() || destino.length() > 255 || destino.chars().anyMatch(Character::isISOControl)
            ? null : destino;
        cola.proyectoServidor(instalacion, repo).ifPresent(p ->
            cola.encolar(p, "pr-" + numero + "-" + sha, sha, "refs/heads/" + rama, numero, ramaDestino));
    }

    public Optional<Construccion> reclamar() {
        return cola.reclamar();
    }

    public void avanzar(UUID id, UUID reclamo, Construccion.Etapa etapa, String bitacora) throws IOException {
        if (!cola.avanzar(id, reclamo, etapa, limitar(bitacora, 16384))) throw new FileNotFoundException();
    }

    public Path fuente(UUID id, UUID reclamo) throws IOException {
        Construccion c = cola.autorizar(id, reclamo).orElseThrow(FileNotFoundException::new);
        ProyectoGithub p = proyectos.proyecto(c.proyecto).orElseThrow(FileNotFoundException::new);
        String token = github.tokenInstalacion(p);
        JsonNode repo = github.repositorioInstalado(p, token);
        if (repo.path("id").asLong() != p.repositorio) throw new IOException("Repositorio fuera de la instalación.");
        Path archivo = Files.createTempFile("fuente-eeasa-", ".zip");
        try {
            String nombre = repo.path("full_name").asText();
            github.descargarFuente(nombre, token, c.revision, archivo);
            String commit;
            try (ZipFile zip = new ZipFile(archivo.toFile())) {
                commit = zip.getComment();
            }
            try (InputStream entrada = Files.newInputStream(archivo)) {
                if (!cola.guardarFuente(id, reclamo, p.repositorio, nombre,
                        Construccion.revisionValida(commit) ? commit : null, sha256(entrada))) {
                    throw new IOException("El trabajo dejó de admitir esta descarga.");
                }
            }
            return archivo;
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(archivo);
            throw e;
        }
    }

    public void resultado(UUID id, UUID reclamo, InputStream zip, String huella, String bitacora) throws IOException {
        resultado(id, reclamo, zip, huella, bitacora, null);
    }

    public void resultado(UUID id, UUID reclamo, InputStream zip, String huella, String bitacora, byte[] sbom) throws IOException {
        resultado(id, reclamo, zip, huella, bitacora, sbom, null);
    }

    public void resultado(UUID id, UUID reclamo, InputStream zip, String huella, String bitacora,
                          byte[] sbom, RegistroConstruccion.Recibo recibo) throws IOException {
        Construccion c = cola.autorizar(id, reclamo).orElseThrow(FileNotFoundException::new);
        if (zip != null && (huella == null || !huella.matches("[0-9a-f]{64}"))) {
            throw new IllegalArgumentException("Huella de entrega inválida.");
        }
        if (!cola.recibir(id, reclamo)) throw new FileNotFoundException();
        String log = limitar(bitacora, LIMITE_BITACORA);
        if (zip == null) {
            cola.fallar(id, "El comando falló o no produjo las salidas configuradas.", log);
            return;
        }
        try {
            ProyectoGithub p = proyectos.proyecto(c.proyecto).orElseThrow(FileNotFoundException::new);
            ContextoConfianza confianza = firmante == null ? ContextoConfianza.preliminar() : firmante.confianza(c, p, recibo);
            if (confianza.huellaClave == null) {
                log = limitar((log == null ? "" : log) + "\nEntrega preliminar sin firma interna. " +
                    "Revisa la autorización de firma del proyecto, la rama y el recibo del constructor.", LIMITE_BITACORA);
            }
            Map<String, InputStream> evidencias = new LinkedHashMap<>();
            Map<String, String> origenCampos = new LinkedHashMap<>();
            String huellaSbom = sbom == null ? null : sha256(new ByteArrayInputStream(sbom));
            ObjectNode declaracion = procedencia(c, p, huella, huellaSbom, origenCampos);
            RegistroConstruccion registro = null;
            if (confianza.huellaClave != null) {
                ObjectNode parametros = (ObjectNode) declaracion.at("/predicate/buildDefinition/externalParameters");
                parametros.put("authorizationSha256", confianza.parametros.get("authorizationSha256"));
                parametros.put("image", confianza.parametros.get("image"));
                origenCampos.put("/predicate/buildDefinition/externalParameters/authorizationSha256", "politica-operador");
                origenCampos.put("/predicate/buildDefinition/externalParameters/image", "politica-operador");
                registro = cola.registro(id, reclamo).orElseThrow(FileNotFoundException::new);
                registro.repositorio = p.repositorio;
                registro.recibo = recibo;
                registro.sha256SbomWorkspace = huellaSbom;
                describirEjecucion(declaracion, recibo.ejecucion, origenCampos);
                byte[] contrato = ContratoConstruccion.documento();
                registro.sha256Contrato = sha256(new ByteArrayInputStream(contrato));
                registro.versionContrato = ContratoConstruccion.VERSION;
                registro.origenCampos = origenCampos;
                evidencias.put(ContratoConstruccion.ARCHIVO, new ByteArrayInputStream(contrato));
                registro.entrega = id;
                registro.producto = "entrega.zip";
                registro.sha256Producto = huella;
                ObjectNode metadata = (ObjectNode) declaracion.at("/predicate/runDetails/metadata");
                if (registro.iniciadaEn != null) {
                    metadata.put("startedOn", registro.iniciadaEn);
                    origenCampos.put("/predicate/runDetails/metadata/startedOn", "cola-autorizada");
                }
                if (registro.recibidaEn != null) {
                    metadata.put("finishedOn", registro.recibidaEn);
                    origenCampos.put("/predicate/runDetails/metadata/finishedOn", "cola-autorizada");
                }
            }
            byte[] procedencia = json.writeValueAsBytes(declaracion);
            if (sbom != null) evidencias.put(FirmaDeConstruccion.SBOM_WORKSPACE, new ByteArrayInputStream(sbom));
            if (registro != null) {
                registro.sha256Procedencia = sha256(new ByteArrayInputStream(procedencia));
                RegistroConstruccion.Emision evento = new RegistroConstruccion.Emision();
                evento.instante = java.time.Instant.now().toString();
                evento.trabajo = c.id;
                evento.emisor = BUILDER_ID;
                evento.mecanismo = "automatico/statement-v1";
                evento.autoridad = "servicio-constructor";
                evento.canal = "resultado-worker-autenticado";
                evento.producto = "entrega.zip";
                evento.sha256Producto = huella;
                evento.sha256Mensaje = registro.sha256Procedencia;
                registro.emision = evento;
                byte[] bytes = json.writeValueAsBytes(registro);
                confianza = confianza.conPublicacion(registro, sha256(new ByteArrayInputStream(bytes)));
                evidencias.put(RegistroConstruccion.ARCHIVO, new ByteArrayInputStream(bytes));
                try {
                    firmante.firmar(c, procedencia, confianza).forEach((nombre, datos) -> evidencias.put(nombre, new ByteArrayInputStream(datos)));
                } catch (IOException error) {
                    LOG.warn("No se pudo firmar la procedencia interna de la construcción {}", id, error);
                    log = limitar((log == null ? "" : log) + "\nCosign no produjo la firma interna de la procedencia.", LIMITE_BITACORA);
                }
            }
            if (evidencias.isEmpty()) {
                revisiones.recibirGithub(id, "entrega.zip", zip, new ByteArrayInputStream(procedencia), null, confianza);
            } else {
                revisiones.recibirGithub(id, "entrega.zip", zip, new ByteArrayInputStream(procedencia), null, confianza, evidencias);
            }
            cola.guardarEntrega(id, id, log);
        } catch (IOException | RuntimeException e) {
            cola.fallar(id, "La entrega no se pudo registrar para verificación.", log);
            throw e;
        }
    }

    private ObjectNode procedencia(Construccion c, ProyectoGithub p, String huella, String huellaSbom,
                                   Map<String, String> origen) {
        ObjectNode statement = json.createObjectNode().put("_type", "https://in-toto.io/Statement/v1")
            .put("predicateType", "https://slsa.dev/provenance/v1");
        origen.put("/_type", "contrato-servidor");
        origen.put("/predicateType", "contrato-servidor");
        statement.putArray("subject").addObject().put("name", "entrega.zip").putObject("digest").put("sha256", huella);
        origen.put("/subject/0/name", "contrato-servidor");
        origen.put("/subject/0/digest/sha256", "recepcion-producto");
        ObjectNode predicado = statement.putObject("predicate");
        ObjectNode definicion = predicado.putObject("buildDefinition")
            .put("buildType", BUILD_TYPE);
        origen.put("/predicate/buildDefinition/buildType", "contrato-servidor");
        definicion.putObject("externalParameters").put("repository", p.nombreRepositorio)
            .put("revision", c.revision).put("ref", c.referencia).put("command", c.comando).put("outputs", c.salidas);
        origen.put("/predicate/buildDefinition/externalParameters/repository", "proyecto-autorizado");
        for (String nombre : new String[]{"revision", "ref", "command", "outputs"}) {
            origen.put("/predicate/buildDefinition/externalParameters/" + nombre, "cola-autorizada");
        }
        definicion.putArray("resolvedDependencies").addObject().put("uri", "git+https://github.com/" + p.nombreRepositorio)
            .putObject("digest").put("gitCommit", c.revision);
        origen.put("/predicate/buildDefinition/resolvedDependencies", "fuente-cola");
        ObjectNode ejecucion = predicado.putObject("runDetails");
        ejecucion.putObject("builder").put("id", BUILDER_ID);
        ejecucion.putObject("metadata").put("invocationId", "urn:uuid:" + c.id);
        origen.put("/predicate/runDetails/builder/id", "contrato-servidor");
        origen.put("/predicate/runDetails/metadata/invocationId", "cola-autorizada");
        if (huellaSbom != null) {
            ejecucion.putArray("byproducts").addObject().put("name", FirmaDeConstruccion.SBOM_WORKSPACE)
                .putObject("digest").put("sha256", huellaSbom);
            origen.put("/predicate/runDetails/byproducts", "sbom-worker");
        }
        return statement;
    }

    private void describirEjecucion(ObjectNode declaracion, RegistroConstruccion.Modulo[] modulos,
                                    Map<String, String> origen) {
        if (modulos == null) return;
        ObjectNode definicion = (ObjectNode) declaracion.at("/predicate/buildDefinition");
        com.fasterxml.jackson.databind.node.ArrayNode recursos = definicion.withArray("resolvedDependencies");
        com.fasterxml.jackson.databind.node.ArrayNode proceso = definicion.putObject("internalParameters")
            .put("ejecutor", "docker/offline-v1").putArray("modulos");
        origen.put("/predicate/buildDefinition/internalParameters/ejecutor", "contrato-servidor");
        origen.put("/predicate/buildDefinition/internalParameters/modulos", "recibo-worker");
        origen.put("/predicate/buildDefinition/resolvedDependencies", "fuente-y-recibo-worker");
        for (int i = 0; i < modulos.length; i++) {
            RegistroConstruccion.Modulo modulo = modulos[i];
            if (modulo == null || modulo.imagen == null || !modulo.imagen.matches("sha256:[a-f0-9]{64}")) {
                throw new IllegalArgumentException("Falta la imagen de ejecución.");
            }
            proceso.addObject().put("directorio", modulo.directorio).put("imagen", modulo.imagen)
                .put("red", modulo.red).put("sha256Comando", modulo.sha256Comando)
                .put("sha256Salidas", modulo.sha256Salidas).put("plan", modulo.plan);
            String nombre = "modulo-" + (i + 1);
            recursos.addObject().put("name", nombre).put("uri", "urn:docker:" + modulo.imagen)
                .putObject("digest").put("sha256", modulo.imagen.substring(7));
            if (modulo.recursos == null) continue;
            for (RegistroConstruccion.Recurso recurso : modulo.recursos) {
                recursos.addObject().put("name", nombre).put("uri", recurso.uri)
                    .putObject("digest").put(recurso.algoritmo, recurso.huella);
            }
        }
    }

    private static String sha256(InputStream datos) throws IOException {
        try {
            StringBuilder hex = new StringBuilder(64);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bloque = new byte[65536];
            int leidos;
            while ((leidos = datos.read(bloque)) != -1) digest.update(bloque, 0, leidos);
            for (byte b : digest.digest()) {
                hex.append(Character.forDigit((b & 0xff) >>> 4, 16)).append(Character.forDigit(b & 0xf, 16));
            }
            return hex.toString();
        }
        catch (NoSuchAlgorithmException error) { throw new IllegalStateException(error); }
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
