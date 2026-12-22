package ec.edu.uta.verificador.github.interfaces;

import com.fasterxml.jackson.databind.ObjectMapper;
import ec.edu.uta.verificador.github.aplicacion.GithubRemoto;
import ec.edu.uta.verificador.github.aplicacion.ConstruirEnServidor;
import com.fasterxml.jackson.databind.JsonNode;
import ec.edu.uta.verificador.github.aplicacion.IntegracionGithub;
import ec.edu.uta.verificador.github.infraestructura.FirmaWebhook;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import javax.servlet.http.HttpServletRequest;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

@RestController
@RequestMapping("/api/github/webhook")
class WebhookGithubController {
    private static final int MAXIMO = 1024 * 1024;
    private final GithubRemoto github;
    private final FirmaWebhook firmas;
    private final IntegracionGithub integracion;
    private final ObjectMapper json;
    private final ConstruirEnServidor constructor;

    WebhookGithubController(GithubRemoto github, FirmaWebhook firmas, IntegracionGithub integracion, ObjectMapper json,
                            ConstruirEnServidor constructor) {
        this.github = github;
        this.firmas = firmas;
        this.integracion = integracion;
        this.json = json;
        this.constructor = constructor;
    }

    @PostMapping
    ResponseEntity<Void> recibir(HttpServletRequest solicitud,
            @RequestHeader(value = "X-Hub-Signature-256", required = false) String firma,
            @RequestHeader(value = "X-GitHub-Event", required = false) String evento) throws IOException {
        if (!github.habilitado()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        byte[] raw = cuerpo(solicitud);
        if (!firmas.valida(firma, raw)) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        if ("pull_request".equals(evento) || "workflow_run".equals(evento)
                || "installation".equals(evento) || "installation_repositories".equals(evento)) {
            try {
                JsonNode datos = json.readTree(raw);
                if (datos == null || !datos.isObject()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
                if ("pull_request".equals(evento)) constructor.pullRequest(datos);
                else integracion.evento(evento, datos);
            } catch (com.fasterxml.jackson.core.JsonProcessingException error) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
        }
        return ResponseEntity.accepted().build();
    }

    private static byte[] cuerpo(HttpServletRequest req) throws IOException {
        if (req.getContentLengthLong() > MAXIMO) throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE);
        try (InputStream in = req.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] bloque = new byte[8192];
            int n;
            while ((n = in.read(bloque)) != -1) {
                if (out.size() + n > MAXIMO) throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE);
                out.write(bloque, 0, n);
            }
            return out.toByteArray();
        }
    }
}
