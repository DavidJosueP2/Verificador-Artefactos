package ec.edu.uta.verificador.github.interfaces;

import com.fasterxml.jackson.databind.JsonNode;
import ec.edu.uta.verificador.cuentas.aplicacion.Acceder;
import ec.edu.uta.verificador.cuentas.dominio.Cuenta;
import ec.edu.uta.verificador.cuentas.interfaces.SesionCuenta;
import ec.edu.uta.verificador.github.aplicacion.GithubRemoto;
import ec.edu.uta.verificador.github.aplicacion.ConstruirEnServidor;
import ec.edu.uta.verificador.github.aplicacion.IntegracionGithub;
import ec.edu.uta.verificador.github.aplicacion.RepositorioGithub;
import ec.edu.uta.verificador.github.dominio.EjecucionGithub;
import ec.edu.uta.verificador.github.dominio.Construccion;
import ec.edu.uta.verificador.github.dominio.ProyectoGithub;
import ec.edu.uta.verificador.github.interfaces.SesionGithub.Usuario;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/github")
class GithubController {
    private static final String SOLICITUD = "github.oauth";
    private static final String ACCION = "X-Verificador-Operacion";
    private final SecureRandom azar = new SecureRandom();
    private final GithubRemoto github;
    private final IntegracionGithub integracion;
    private final RepositorioGithub repositorio;
    private final ConstruirEnServidor constructor;
    private final Acceder acceder;

    GithubController(GithubRemoto github, IntegracionGithub integracion, RepositorioGithub repositorio,
                     ConstruirEnServidor constructor, Acceder acceder) {
        this.github = github;
        this.integracion = integracion;
        this.repositorio = repositorio;
        this.constructor = constructor;
        this.acceder = acceder;
    }

    @GetMapping("/estado")
    ResponseEntity<Map<String, Object>> estado(HttpServletRequest solicitud) {
        Map<String, Object> respuesta = new LinkedHashMap<>();
        Usuario usuario = SesionGithub.usuario(solicitud);
        respuesta.put("habilitado", github.habilitado());
        respuesta.put("usuario", usuario == null ? null : usuario.login);
        respuesta.put("instalar", github.habilitado() ? github.instalar().toString() : null);
        return sinCache(respuesta);
    }

    @GetMapping("/autorizar")
    ResponseEntity<Void> autorizar(HttpServletRequest solicitud) {
        exigirConfiguracion();
        String estado = aleatorio();
        String verificador = aleatorio();
        solicitud.getSession(true).setAttribute(SOLICITUD, new OAuthPendiente(estado, verificador));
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
        if (pendiente == null || estado == null || codigo == null || codigo.length() > 500 ||
                System.currentTimeMillis() >= pendiente.vence || !MessageDigest.isEqual(
                    pendiente.estado.getBytes(StandardCharsets.UTF_8), estado.getBytes(StandardCharsets.UTF_8))) {
            return redirigir(URI.create(github.interfaz() + "/github?conexion=cancelada"));
        }
        try {
            String token = github.intercambio(codigo, pendiente.verificador);
            JsonNode datos = github.usuario(token);
            long id = datos.path("id").asLong();
            String login = datos.path("login").asText();
            if (id <= 0 || login.isEmpty()) throw new IOException("La cuenta no se pudo identificar.");
            Cuenta cuenta = acceder.github(SesionCuenta.actual(solicitud).orElse(null),
                id, login, datos.path("name").asText(null));
            SesionGithub.guardar(SesionCuenta.iniciar(solicitud, cuenta), new Usuario(id, login, token));
            return redirigir(URI.create(github.interfaz() + "/github"));
        } catch (DuplicateKeyException | IllegalStateException ex) {
            return redirigir(URI.create(github.interfaz() + "/github?conexion=ocupada"));
        } catch (IOException ex) {
            return redirigir(URI.create(github.interfaz() + "/github?conexion=fallida"));
        }
    }

    @PostMapping("/desconectar")
    ResponseEntity<Void> desconectar(HttpServletRequest req) {
        exigirOperacion(req);
        HttpSession sesion = req.getSession(false);
        if (sesion != null) sesion.invalidate();
        return ResponseEntity.noContent().build();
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
    ResponseEntity<List<ProyectoGithub>> proyectos(HttpServletRequest req) {
        return sinCache(repositorio.proyectos(exigirUsuario(req).id));
    }

    @PostMapping("/proyectos")
    ResponseEntity<ProyectoGithub> vincular(@RequestBody Vinculo entrada, HttpServletRequest req) throws IOException {
        exigirOperacion(req);
        Usuario usuario = exigirUsuario(req);
        if (entrada.comando != null) {
            return sinCache(integracion.vincularServidor(usuario.id, usuario.token, entrada.instalacion,
                entrada.repositorio, entrada.nombre, entrada.comando, entrada.salidas));
        }
        return sinCache(integracion.vincular(usuario.id, usuario.token, entrada.instalacion, entrada.repositorio,
            entrada.nombre, entrada.workflow, entrada.patronArtefacto));
    }

    @GetMapping("/proyectos/{id}/construcciones")
    ResponseEntity<List<Construccion>> construcciones(@PathVariable UUID id, HttpServletRequest req) throws IOException {
        return sinCache(constructor.listar(id, exigirUsuario(req).id));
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
        if (!repositorio.pausar(id, exigirUsuario(req).id)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/proyectos/{id}/ejecuciones")
    ResponseEntity<List<EjecucionGithub>> ejecuciones(@PathVariable("id") UUID id, HttpServletRequest req) {
        Usuario usuario = exigirUsuario(req);
        repositorio.proyecto(id).filter(p -> p.usuario == usuario.id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return sinCache(repositorio.ejecuciones(id));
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
        exigirConfiguracion();
        Usuario usuario = SesionGithub.usuario(req);
        if (usuario == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        return usuario;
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
        public String salidas;
    }

    private static final class OAuthPendiente {
        final String estado;
        final String verificador;
        final long vence = System.currentTimeMillis() + 10 * 60 * 1000;

        OAuthPendiente(String estado, String verificador) {
            this.estado = estado;
            this.verificador = verificador;
        }
    }

}
