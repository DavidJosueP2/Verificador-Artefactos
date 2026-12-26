package ec.edu.uta.verificador.github.interfaces;

import ec.edu.uta.verificador.entornos.CatalogoEntornos;
import ec.edu.uta.verificador.autorizaciones.PoliticasFirma;
import com.fasterxml.jackson.databind.JsonNode;
import ec.edu.uta.verificador.cuentas.aplicacion.Acceder;
import ec.edu.uta.verificador.cuentas.dominio.Cuenta;
import ec.edu.uta.verificador.cuentas.interfaces.SesionCuenta;
import ec.edu.uta.verificador.github.aplicacion.GithubRemoto;
import ec.edu.uta.verificador.github.aplicacion.IconosProyectos;
import ec.edu.uta.verificador.github.aplicacion.ConstruirEnServidor;
import ec.edu.uta.verificador.github.aplicacion.IntegracionGithub;
import ec.edu.uta.verificador.github.aplicacion.PaginaHistorial;
import ec.edu.uta.verificador.github.aplicacion.RepositorioGithub;
import ec.edu.uta.verificador.github.aplicacion.ResumenProyecto;
import ec.edu.uta.verificador.github.dominio.EjecucionGithub;
import ec.edu.uta.verificador.github.dominio.Construccion;
import ec.edu.uta.verificador.github.dominio.ProyectoGithub;
import ec.edu.uta.verificador.github.dominio.PullRequestGithub;
import ec.edu.uta.verificador.github.interfaces.SesionGithub.Usuario;
import ec.edu.uta.verificador.verificacion.aplicacion.NombreDescarga;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/github")
class GithubController {
    private final PoliticasFirma politicas;
    private final CatalogoEntornos catalogo;
    private static final String SOLICITUD = "github.oauth";
    private static final String ACCION = "X-Verificador-Operacion";
    private final SecureRandom azar = new SecureRandom();
    private final GithubRemoto github;
    private final IntegracionGithub integracion;
    private final RepositorioGithub repositorio;
    private final ConstruirEnServidor constructor;
    private final Acceder acceder;
    private final IconosProyectos iconos;

    GithubController(GithubRemoto github, IntegracionGithub integracion, RepositorioGithub repositorio,
                     ConstruirEnServidor constructor, Acceder acceder, IconosProyectos iconos, PoliticasFirma politicas, CatalogoEntornos catalogo) {
        this.catalogo = catalogo;
        this.politicas = politicas;
        this.github = github;
        this.integracion = integracion;
        this.repositorio = repositorio;
        this.constructor = constructor;
        this.acceder = acceder;
        this.iconos = iconos;
    }

    @GetMapping("/estado")
    ResponseEntity<Map<String, Object>> estado(HttpServletRequest solicitud) {
        Map<String, Object> respuesta = new LinkedHashMap<>();
        Usuario usuario = SesionGithub.usuario(solicitud);
        Cuenta cuenta = SesionCuenta.actual(solicitud).orElse(null);
        respuesta.put("habilitado", github.habilitado());
        respuesta.put("usuario", usuario == null ? null : usuario.login);
        respuesta.put("vinculada", cuenta != null && cuenta.github != null);
        respuesta.put("instalar", github.habilitado() ? github.instalar().toString() : null);
        return sinCache(respuesta);
    }

    @GetMapping("/autorizar")
    ResponseEntity<Void> autorizar(@RequestParam(value = "volver", required = false) String volver,
                                    @RequestParam(value = "modo", required = false) String modo,
                                    HttpServletRequest solicitud) {
        exigirConfiguracion();
        String estado = aleatorio();
        String verificador = aleatorio();
        Cuenta cuenta = SesionCuenta.actual(solicitud).orElse(null);
        boolean inicio = "acceso".equals(modo) || cuenta == null;
        if (inicio && cuenta != null) return redirigir(github.interfaz().resolve(rutaInterna(volver)));
        solicitud.getSession(true).setAttribute(SOLICITUD, new OAuthPendiente(
            estado, verificador, rutaInterna(volver), cuenta == null ? null : cuenta.id));
        return redirigir(github.autorizar(estado, reto(verificador)));
    }

    @GetMapping("/callback")
    ResponseEntity<Void> callback(@RequestParam(value = "code", required = false) String codigo,
                                 @RequestParam(value = "state", required = false) String estado,
                                 HttpServletRequest solicitud) {
        exigirConfiguracion();
        HttpSession sesion = solicitud.getSession(false);
        OAuthPendiente pendiente = sesion == null ? null : (OAuthPendiente) sesion.getAttribute(SOLICITUD);
        if (sesion != null) sesion.removeAttribute(SOLICITUD);
        Cuenta actual = SesionCuenta.actual(solicitud).orElse(null);
        if (pendiente == null || estado == null || codigo == null || codigo.length() > 500 ||
                System.currentTimeMillis() >= pendiente.vence || !MessageDigest.isEqual(
                    pendiente.estado.getBytes(StandardCharsets.UTF_8), estado.getBytes(StandardCharsets.UTF_8))) {
            return falloAutorizacion(pendiente, actual, "cancelada");
        }
        if (!java.util.Objects.equals(pendiente.cuenta, actual == null ? null : actual.id)) {
            return falloAutorizacion(pendiente, actual, "cancelada");
        }
        try {
            String token = github.intercambio(codigo, pendiente.verificador);
            JsonNode datos = github.usuario(token);
            long id = datos.path("id").asLong();
            String login = datos.path("login").asText();
            if (id <= 0 || login.isEmpty()) throw new IOException("La cuenta no se pudo identificar.");
            Cuenta cuenta = acceder.github(actual, id, login, datos.path("name").asText(null));
            SesionGithub.guardar(SesionCuenta.iniciar(solicitud, cuenta), new Usuario(id, login, token));
            return redirigir(URI.create(github.interfaz() + pendiente.volver));
        } catch (DuplicateKeyException | IllegalStateException ex) {
            return falloAutorizacion(pendiente, actual, "ocupada");
        } catch (IOException ex) {
            return falloAutorizacion(pendiente, actual, "fallida");
        }
    }

    private ResponseEntity<Void> falloAutorizacion(OAuthPendiente pendiente, Cuenta cuenta, String motivo) {
        String volver = pendiente == null ? "/proyectos" : pendiente.volver;
        String destino = cuenta == null ? "/acceso?conexion=" + motivo + "&volver=" + codificar(volver)
            : volver + "?conexion=" + motivo;
        return redirigir(URI.create(github.interfaz() + destino));
    }

    private static String codificar(String valor) {
        try {
            return URLEncoder.encode(valor, StandardCharsets.UTF_8.name());
        } catch (java.io.UnsupportedEncodingException imposible) {
            throw new IllegalStateException(imposible);
        }
    }

    @PostMapping("/desconectar")
    ResponseEntity<Void> desconectar(HttpServletRequest req) {
        exigirOperacion(req);
        HttpSession sesion = req.getSession(false);
        if (sesion != null) sesion.invalidate();
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/entornos")
    ResponseEntity<JsonNode> entornos(HttpServletRequest req) {
        return sinCache(catalogo.consultar(exigirIdentidadGithub(req)));
    }

    @PostMapping("/entornos/{id}/{accion:preparar|pausar}")
    ResponseEntity<Void> gestionarEntorno(@PathVariable String id, @PathVariable String accion, HttpServletRequest req) {
        exigirOperacion(req);
        catalogo.gestionar(exigirUsuario(req).id,id,accion);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/repositorios/{id}/requisitos")
    ResponseEntity<JsonNode> requisitos(@PathVariable long id, @RequestParam long instalacion,
                                       HttpServletRequest req) throws IOException {
        return sinCache(integracion.detectar(exigirUsuario(req).token,instalacion,id));
    }

    @GetMapping("/repositorios")
    ResponseEntity<List<JsonNode>> repositorios(HttpServletRequest req) throws IOException {
        return sinCache(github.repositorios(exigirUsuario(req).token));
    }

    @GetMapping("/repositorios/{instalacion}/{id}/workflows")
    ResponseEntity<List<JsonNode>> workflows(@PathVariable("instalacion") long instalacion,
                                             @PathVariable("id") long id, HttpServletRequest req) throws IOException {
        return sinCache(integracion.workflows(exigirUsuario(req).token, instalacion, id));
    }

    @GetMapping("/proyectos")
    ResponseEntity<List<ResumenProyecto>> proyectos(HttpServletRequest req) {
        Cuenta cuenta = exigirCuenta(req);
        return sinCache(cuenta.github == null ? java.util.Collections.emptyList() : repositorio.proyectos(cuenta.github));
    }

    @GetMapping("/proyectos/{id}")
    ResponseEntity<ProyectoGithub> proyecto(@PathVariable UUID id, HttpServletRequest req) {
        return sinCache(proyectoPropio(id, exigirIdentidadGithub(req)));
    }

    @GetMapping("/proyectos/{id}/autorizacion")
    ResponseEntity<JsonNode> autorizacion(@PathVariable UUID id, HttpServletRequest req) throws IOException {
        ProyectoGithub p = proyectoPropio(id, exigirIdentidadGithub(req));
        Usuario usuario = SesionGithub.usuario(req);
        return sinCache(politicas.consultar(p, usuario != null && usuario.id == p.usuario));
    }

    @GetMapping("/proyectos/{id}/autorizacion/{version}")
    ResponseEntity<byte[]> descargarAutorizacion(@PathVariable UUID id, @PathVariable long version,
                                                HttpServletRequest req) throws IOException {
        ProyectoGithub proyecto = proyectoPropio(id, exigirIdentidadGithub(req));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_JSON)
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(NombreDescarga.autorizacion(proyecto.nombre, version)).build().toString())
            .body(politicas.descargar(id, version));
    }

    @PostMapping("/proyectos/{id}/autorizacion/{operacion:preparar|confirmar}")
    ResponseEntity<JsonNode> autorizar(@PathVariable UUID id, @PathVariable String operacion,
            @RequestBody PoliticasFirma.Solicitud solicitud, HttpServletRequest req) throws IOException {
        exigirOperacion(req);
        Usuario usuario = exigirUsuario(req);
        ProyectoGithub p = proyectoPropio(id, usuario.id);
        if (!github.administra(usuario.token, p.nombreRepositorio))
            throw new SecurityException("Se requieren permisos de administración en GitHub.");
        return sinCache(politicas.gestionar(p, usuario.login, solicitud, "confirmar".equals(operacion)));
    }

    @GetMapping("/proyectos/{id}/instalacion")
    ResponseEntity<Void> administrarInstalacion(@PathVariable UUID id, HttpServletRequest req) throws IOException {
        ProyectoGithub proyecto = proyectoPropio(id, exigirIdentidadGithub(req));
        exigirConfiguracion();
        return redirigir(github.administrarInstalacion(proyecto));
    }

    @GetMapping("/proyectos/{id}/icono")
    ResponseEntity<byte[]> icono(@PathVariable UUID id, HttpServletRequest req) {
        ProyectoGithub proyecto = proyectoPropio(id, exigirIdentidadGithub(req));
        return iconos.consultar(proyecto).map(imagen -> ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .contentType(MediaType.parseMediaType(imagen.tipo))
            .header("X-Content-Type-Options", "nosniff")
            .header("Content-Security-Policy", "sandbox; default-src 'none'; style-src 'unsafe-inline'")
            .body(imagen.contenido))
            .orElseGet(() -> ResponseEntity.notFound().cacheControl(CacheControl.noStore()).build());
    }

    @GetMapping("/proyectos/{id}/revisiones/{revision}")
    ResponseEntity<Object> revision(@PathVariable UUID id, @PathVariable UUID revision, HttpServletRequest req)
            throws IOException {
        long usuario = exigirIdentidadGithub(req);
        return sinCache(constructor.buscar(id, revision, usuario).<Object>map(c -> c)
            .orElseGet(() -> repositorio.ejecucion(id, revision)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND))));
    }

    @GetMapping("/proyectos/{id}/revisiones/{revision}/pull-request")
    ResponseEntity<PullRequestGithub> pullRequest(@PathVariable UUID id, @PathVariable UUID revision,
                                                  HttpServletRequest req) throws IOException {
        long usuario = exigirIdentidadGithub(req);
        ProyectoGithub proyecto = proyectoPropio(id, usuario);
        java.util.Optional<Construccion> trabajo = constructor.buscar(id, revision, usuario);
        Integer numero = trabajo.isPresent() ? trabajo.get().pr : repositorio.ejecucion(id, revision)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND)).pr;
        if (numero == null || numero <= 0) {
            return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
        }
        exigirConfiguracion();
        return sinCache(integracion.consultarPull(proyecto, numero));
    }

    @GetMapping("/proyectos/{id}/pull-requests/datos")
    ResponseEntity<List<PullRequestGithub>> datosPulls(@PathVariable UUID id,
                                                      @RequestParam List<Integer> numeros, HttpServletRequest req) {
        ProyectoGithub proyecto = proyectoPropio(id, exigirIdentidadGithub(req));
        if (numeros.isEmpty() || numeros.size() > 100 || numeros.stream().anyMatch(n -> n == null || n <= 0)) {
            throw new IllegalArgumentException("Indica entre uno y cien números de pull request válidos.");
        }
        exigirConfiguracion();
        return sinCache(integracion.consultarPulls(proyecto, repositorio.pullsRegistrados(id, numeros)));
    }

    @GetMapping("/proyectos/{id}/historial")
    ResponseEntity<PaginaHistorial> historial(@PathVariable UUID id, HttpServletRequest req,
            @RequestParam(defaultValue = "1") int pagina, @RequestParam(defaultValue = "10") int tamano,
            @RequestParam(defaultValue = "") String commit, @RequestParam(defaultValue = "") String rama,
            @RequestParam(required = false) Instant desde, @RequestParam(required = false) Instant antesDe) {
        proyectoPropio(id, exigirIdentidadGithub(req));
        commit = commit.trim();
        rama = rama.trim();
        if (pagina < 1 || tamano < 1 || tamano > 100) throw new IllegalArgumentException("La página o el tamaño no son válidos.");
        if (!commit.matches("[0-9a-fA-F]{0,40}")) throw new IllegalArgumentException("Introduce un SHA de commit o su prefijo hexadecimal.");
        if (rama.length() > 255) throw new IllegalArgumentException("La búsqueda de rama admite hasta 255 caracteres.");
        if (desde != null && antesDe != null && !desde.isBefore(antesDe)) {
            throw new IllegalArgumentException("Selecciona un rango de fechas válido.");
        }
        return sinCache(repositorio.historial(id, pagina, tamano, commit, rama, desde, antesDe));
    }

    @GetMapping("/proyectos/{id}/revisiones/{revision}/bitacora")
    ResponseEntity<String> bitacora(@PathVariable UUID id, @PathVariable UUID revision,
                                   @RequestParam(defaultValue = "false") boolean descargar, HttpServletRequest req) throws IOException {
        long usuario = exigirIdentidadGithub(req);
        Construccion trabajo = constructor.buscar(id, revision, usuario)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        String texto = trabajo.bitacora == null ? "" : trabajo.bitacora;
        if (trabajo.mensaje != null && !trabajo.mensaje.trim().isEmpty()) {
            texto = "Resultado del constructor: " + trabajo.mensaje + "\n" + (texto.isEmpty() ? "" : "\n" + texto);
        }
        if (texto.trim().isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        ResponseEntity.BodyBuilder respuesta = ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .contentType(new MediaType("text", "plain", StandardCharsets.UTF_8)).header("X-Content-Type-Options", "nosniff");
        if (descargar) {
            ProyectoGithub proyecto = proyectoPropio(id, usuario);
            String nombre = new NombreDescarga(proyecto.nombre, trabajo.revision, trabajo.id).archivo("compilacion.log");
            respuesta.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(nombre).build().toString());
        }
        return respuesta.body(texto);
    }

    @PostMapping("/proyectos")
    ResponseEntity<ProyectoGithub> vincular(@RequestBody Vinculo entrada, HttpServletRequest req) throws IOException {
        exigirOperacion(req);
        Usuario usuario = exigirUsuario(req);
        if (entrada.comando != null || entrada.componentes != null) {
            return sinCache(integracion.vincularServidor(usuario.id, usuario.token, entrada.instalacion,
                entrada.repositorio, entrada.nombre, entrada.comando, entrada.salidas, entrada.rutaIcono, entrada.entorno, entrada.componentes));
        }
        return sinCache(integracion.vincular(usuario.id, usuario.token, entrada.instalacion, entrada.repositorio,
            entrada.nombre, entrada.workflow, entrada.patronArtefacto, entrada.rutaIcono));
    }

    @GetMapping("/proyectos/{id}/construcciones")
    ResponseEntity<List<Construccion>> construcciones(@PathVariable UUID id, HttpServletRequest req) throws IOException {
        return sinCache(constructor.listar(id, exigirIdentidadGithub(req)));
    }

    @PostMapping("/proyectos/{id}/construcciones")
    ResponseEntity<Void> iniciarConstruccion(@PathVariable UUID id, HttpServletRequest req) throws IOException {
        exigirOperacion(req);
        Usuario usuario = exigirUsuario(req);
        constructor.iniciar(id, usuario.id, usuario.token);
        return ResponseEntity.accepted().build();
    }

    @ExceptionHandler(java.io.FileNotFoundException.class)
    ResponseEntity<Void> noEncontrado() {
        return ResponseEntity.notFound().build();
    }

    @PostMapping("/proyectos/{id}/pausar")
    ResponseEntity<Void> pausar(@PathVariable("id") UUID id, HttpServletRequest req) {
        exigirOperacion(req);
        if (!repositorio.pausar(id, exigirIdentidadGithub(req))) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/proyectos/{id}/ejecuciones")
    ResponseEntity<List<EjecucionGithub>> ejecuciones(@PathVariable("id") UUID id, HttpServletRequest req) {
        proyectoPropio(id, exigirIdentidadGithub(req));
        return sinCache(repositorio.ejecuciones(id));
    }

    private ProyectoGithub proyectoPropio(UUID id, long usuario) {
        return repositorio.proyecto(id).filter(p -> p.usuario == usuario)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private static String rutaInterna(String ruta) {
        if (ruta != null && ruta.length() <= 240
                && ruta.matches("/(?:perfil/?|entornos/?|proyectos(?:/[a-zA-Z0-9-]+)*/?)")) return ruta;
        return "/proyectos";
    }

    @ExceptionHandler(IOException.class)
    ResponseEntity<Map<String, String>> falloExterno() {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).cacheControl(CacheControl.noStore())
            .body(java.util.Collections.singletonMap("mensaje",
                "GitHub no respondió a la operación. Comprueba el acceso o vuelve a conectar tu cuenta."));
    }

    @ExceptionHandler({IllegalArgumentException.class, SecurityException.class, IllegalStateException.class})
    ResponseEntity<Map<String, String>> falloSolicitud(RuntimeException error) {
        HttpStatus status = error instanceof SecurityException ? HttpStatus.FORBIDDEN
            : error instanceof IllegalStateException ? HttpStatus.CONFLICT : HttpStatus.BAD_REQUEST;
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore())
            .body(java.util.Collections.singletonMap("mensaje", error.getMessage()));
    }

    private void exigirConfiguracion() {
        if (!github.habilitado()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Configura la GitHub App.");
    }

    private Usuario exigirUsuario(HttpServletRequest req) {
        Cuenta cuenta = exigirCuenta(req);
        exigirConfiguracion();
        Usuario usuario = SesionGithub.usuario(req);
        if (usuario == null || cuenta.github == null || usuario.id != cuenta.github)
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Autoriza GitHub para realizar esta operación.");
        return usuario;
    }

    private static Cuenta exigirCuenta(HttpServletRequest req) {
        return SesionCuenta.actual(req)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    private static long exigirIdentidadGithub(HttpServletRequest req) {
        Long github = exigirCuenta(req).github;
        if (github == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return github;
    }

    private static void exigirOperacion(HttpServletRequest req) {
        if (!"1".equals(req.getHeader(ACCION))) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }

    private String aleatorio() {
        byte[] bytes = new byte[32];
        azar.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String reto(String verificador) {
        try {
            return Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256")
                .digest(verificador.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ResponseEntity<Void> redirigir(URI destino) {
        return ResponseEntity.status(HttpStatus.SEE_OTHER).location(destino).cacheControl(CacheControl.noStore()).build();
    }

    private static <T> ResponseEntity<T> sinCache(T datos) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(datos);
    }

    static final class Vinculo {
        public long instalacion;
        public long repositorio;
        public long workflow;
        public String nombre;
        public String patronArtefacto;
        public String comando;
        public String entorno;
        public ProyectoGithub.Componente[] componentes;
        public String salidas;
        public String rutaIcono;
    }

    private static final class OAuthPendiente {
        final String estado;
        final String verificador;
        final String volver;
        final Long cuenta;
        final long vence = System.currentTimeMillis() + 10 * 60 * 1000;

        OAuthPendiente(String estado, String verificador, String volver, Long cuenta) {
            this.estado = estado;
            this.verificador = verificador;
            this.volver = volver;
            this.cuenta = cuenta;
        }
    }

}
