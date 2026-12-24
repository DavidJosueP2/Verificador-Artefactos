package ec.edu.uta.verificador.cuentas.interfaces;

import ec.edu.uta.verificador.cuentas.aplicacion.Acceder;
import ec.edu.uta.verificador.cuentas.dominio.Cuenta;
import ec.edu.uta.verificador.github.aplicacion.GithubRemoto;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Semaphore;

@RestController
@RequestMapping("/api/acceso")
class AccesoController {
    private final Acceder acceder;
    private final GithubRemoto github;
    private final Semaphore operaciones = new Semaphore(3);
    private long minuto = -1;
    private int intentos;

    AccesoController(Acceder acceder, GithubRemoto github) {
        this.acceder = acceder;
        this.github = github;
    }

    @GetMapping
    ResponseEntity<Map<String,Object>> estado(HttpServletRequest req) {
        Cuenta cuenta = SesionCuenta.actual(req).orElse(null);
        Map<String,Object> estado = new LinkedHashMap<>();
        estado.put("usuario", cuenta == null ? null : cuenta.usuario);
        estado.put("githubDisponible", github.habilitado());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(estado);
    }

    @PostMapping("/registro")
    ResponseEntity<Void> registrar(@RequestBody Datos datos, HttpServletRequest req) {
        return ingresar(datos, req, true);
    }

    @PostMapping("/sesion")
    ResponseEntity<Void> iniciar(@RequestBody Datos datos, HttpServletRequest req) {
        return ingresar(datos, req, false);
    }

    @DeleteMapping("/sesion")
    ResponseEntity<Void> salir(HttpServletRequest req) {
        exigirOperacion(req);
        HttpSession session = req.getSession(false);
        if (session != null) session.invalidate();
        return ResponseEntity.noContent().build();
    }

    private ResponseEntity<Void> ingresar(Datos datos, HttpServletRequest req, boolean registro) {
        exigirOperacion(req);
        limitar();
        if (!operaciones.tryAcquire()) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        try {
            Cuenta cuenta = registro ? acceder.crear(datos.nombre, datos.correo, datos.clave)
                : acceder.ingresar(datos.correo, datos.clave).orElseThrow(() ->
                    new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Correo o contraseña incorrectos."));
            SesionCuenta.iniciar(req, cuenta);
            return ResponseEntity.noContent().build();
        } catch (DuplicateKeyException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "No se pudo registrar ese correo.");
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage());
        } finally {
            operaciones.release();
        }
    }

    private synchronized void limitar() {
        long actual = System.currentTimeMillis() / 60000;
        if (actual != minuto) {
            minuto = actual;
            intentos = 0;
        }
        if (intentos >= 30) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        intentos++;
    }

    private static void exigirOperacion(HttpServletRequest req) {
        if (!"1".equals(req.getHeader("X-Verificador-Operacion")))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }

    static class Datos {
        public String nombre;
        public String correo;
        public String clave;
    }
}
