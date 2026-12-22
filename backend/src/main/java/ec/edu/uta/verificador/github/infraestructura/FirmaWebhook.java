package ec.edu.uta.verificador.github.infraestructura;

import org.springframework.stereotype.Component;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;

@Component
public class FirmaWebhook {
    private final byte[] secreto;

    FirmaWebhook(ConfiguracionGithub config) {
        this.secreto = config.secretoWebhook.clone();
    }

    public boolean valida(String cabecera, byte[] cuerpo) {
        return validar(secreto, cabecera, cuerpo);
    }

    static boolean validar(byte[] clave, String cabecera, byte[] cuerpo) {
        if (clave.length < 24 || cabecera == null || !cabecera.matches("sha256=[0-9a-f]{64}")) return false;
        byte[] recibido = new byte[32];
        for (int i = 0; i < recibido.length; ++i) {
            int pos = 7 + 2 * i;
            recibido[i] = (byte) Integer.parseInt(cabecera.substring(pos, pos + 2), 16);
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(clave, "HmacSHA256"));
            return MessageDigest.isEqual(mac.doFinal(cuerpo), recibido);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("No se pudo verificar la firma del webhook.", ex);
        }
    }
}
