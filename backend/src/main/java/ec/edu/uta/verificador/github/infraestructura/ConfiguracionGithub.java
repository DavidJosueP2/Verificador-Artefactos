package ec.edu.uta.verificador.github.infraestructura;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;

@Component
class ConfiguracionGithub {
    final String appId;
    final String slug;
    final String clientId;
    final String clientSecret;
    final byte[] secretoWebhook;
    final URI interfaz;
    final String callback;
    final PrivateKey llave;

    ConfiguracionGithub(@Value("${verificador.github.app-id:}") String appId,
                        @Value("${verificador.github.slug:}") String slug,
                        @Value("${verificador.github.client-id:}") String clientId,
                        @Value("${verificador.github.client-secret:}") String clientSecret,
                        @Value("${verificador.github.webhook-secret:}") String webhook,
                        @Value("${verificador.github.private-key-file:}") String ruta,
                        @Value("${verificador.github.ui-url:http://localhost:4200}") String ui) {
        this.appId = appId;
        this.slug = slug;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.secretoWebhook = webhook.getBytes(StandardCharsets.UTF_8);
        this.interfaz = URI.create(ui.replaceAll("/+$", ""));
        if (interfaz.getHost() == null || interfaz.getUserInfo() != null
                || interfaz.getQuery() != null || interfaz.getFragment() != null
                || !interfaz.getPath().isEmpty()
                || !("https".equals(interfaz.getScheme()) ||
                    ("http".equals(interfaz.getScheme()) &&
                        ("127.0.0.1".equals(interfaz.getHost()) || "localhost".equals(interfaz.getHost()))))) {
            throw new IllegalArgumentException("Configura una URL de origen para la interfaz de GitHub.");
        }
        this.callback = interfaz + "/verificador-artefactos/api/github/callback";
        this.llave = configCompleta(ruta) ? cargar(ruta) : null;
    }

    boolean habilitado() {
        return llave != null;
    }

    private boolean configCompleta(String ruta) {
        return appId.matches("[0-9]+") && slug.matches("[a-z0-9-]+")
            && !clientId.isEmpty() && !clientSecret.isEmpty() && secretoWebhook.length >= 24 && !ruta.isEmpty();
    }

    private static PrivateKey cargar(String ruta) {
        try {
            String pem = new String(Files.readAllBytes(Paths.get(ruta)), StandardCharsets.US_ASCII);
            if (!pem.contains("-----BEGIN PRIVATE KEY-----")) {
                throw new IllegalArgumentException("La llave de GitHub App debe estar en PKCS#8.");
            }
            byte[] der = Base64.getMimeDecoder().decode(pem.replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", ""));
            return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der));
        } catch (Exception ex) {
            throw new IllegalArgumentException("No se pudo cargar la llave PKCS#8 configurada para GitHub App.", ex);
        }
    }
}
