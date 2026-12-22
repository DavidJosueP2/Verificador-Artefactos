package ec.edu.uta.verificador.github.infraestructura;

import org.junit.jupiter.api.Test;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import static org.junit.jupiter.api.Assertions.*;

class FirmaWebhookTest {
    @Test
    void soloAceptaElCuerpoDelVectorPublicadoPorGithub() {
        byte[] secreto = "It's a Secret to Everybody".getBytes(StandardCharsets.UTF_8);
        String firma = "sha256=757107ea0eb2509fc211221cce984b8a37570b6d7586c22c46f4379c8b043e17";
        assertTrue(FirmaWebhook.validar(secreto, firma, "Hello, World!".getBytes(StandardCharsets.UTF_8)));
        assertFalse(FirmaWebhook.validar(secreto, firma, "Hello, World! ".getBytes(StandardCharsets.UTF_8)));
        assertFalse(FirmaWebhook.validar(secreto, null, "Hello, World!".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void soloAdmiteDestinosHttpsDeAlmacenamiento() {
        assertTrue(GithubHttp.destinoAdmitido(URI.create("https://example.blob.core.windows.net/artifacts/file")));
        assertFalse(GithubHttp.destinoAdmitido(URI.create("https://example.blob.core.windows.net.example.org/file")));
        assertFalse(GithubHttp.destinoAdmitido(URI.create("https://127.0.0.1/file")));
        assertFalse(GithubHttp.destinoAdmitido(URI.create("http://example.blob.core.windows.net/artifacts/file")));
    }
}
