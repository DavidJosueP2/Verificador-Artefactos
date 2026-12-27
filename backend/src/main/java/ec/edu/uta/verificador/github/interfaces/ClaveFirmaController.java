package ec.edu.uta.verificador.github.interfaces;

import com.fasterxml.jackson.databind.JsonNode;
import ec.edu.uta.verificador.autorizaciones.ClavesFirma;
import ec.edu.uta.verificador.github.aplicacion.GithubRemoto;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import javax.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.Collections;
import java.util.Map;

@RestController
@RequestMapping("/api/github/clave-firma")
class ClaveFirmaController {
    private final ClavesFirma claves;
    private final GithubRemoto github;

    ClaveFirmaController(ClavesFirma claves,GithubRemoto github) {
        this.claves=claves;
        this.github=github;
    }

    @GetMapping
    ResponseEntity<JsonNode> estado(HttpServletRequest req) throws IOException {
        long cuenta=GithubController.exigirIdentidadGithub(req);
        SesionGithub.Usuario usuario=SesionGithub.usuario(req);
        boolean conectado=usuario!=null && usuario.id==cuenta;
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(claves.consultar(cuenta,conectado,conectado && usuario.reciente()));
    }

    @PostMapping("/{operacion:preparar|confirmar}")
    ResponseEntity<JsonNode> gestionar(@PathVariable String operacion,@RequestBody ClavesFirma.Solicitud solicitud,HttpServletRequest req) throws IOException {
        GithubController.exigirOperacion(req);
        long cuenta=GithubController.exigirIdentidadGithub(req);
        SesionGithub.Usuario usuario=SesionGithub.usuario(req);
        if (usuario==null || usuario.id!=cuenta) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Vuelve a conectar GitHub.");
        if (github.usuario(usuario.token).path("id").asLong()!=cuenta) throw new SecurityException("La identidad de GitHub no es válida.");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(claves.gestionar(cuenta,usuario.login,solicitud,"confirmar".equals(operacion),usuario.reciente()));
    }

    @ExceptionHandler({IllegalArgumentException.class,SecurityException.class,IllegalStateException.class})
    ResponseEntity<Map<String,String>> fallo(RuntimeException error) {
        HttpStatus status=error instanceof SecurityException ? HttpStatus.FORBIDDEN : error instanceof IllegalStateException ? HttpStatus.CONFLICT : HttpStatus.BAD_REQUEST;
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(Collections.singletonMap("mensaje",error.getMessage()));
    }

    @ExceptionHandler(IOException.class)
    ResponseEntity<Map<String,String>> falloExterno() {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).cacheControl(CacheControl.noStore())
            .body(Collections.singletonMap("mensaje","No se pudo comprobar la identidad o el historial de claves."));
    }
}
