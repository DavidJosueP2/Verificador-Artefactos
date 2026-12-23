package ec.edu.uta.verificador.verificacion.infraestructura;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

final class ClaveDeConstruccion {
    private ClaveDeConstruccion() {}

    static byte[] leer(Path ruta) throws IOException {
        if (Files.size(ruta) > 4096) throw new IOException("Evidencia de firma demasiado grande.");
        return Files.readAllBytes(ruta);
    }

    static PublicKey publica(byte[] pem) throws GeneralSecurityException {
        try {
            String datos = new String(pem, StandardCharsets.US_ASCII).trim();
            String inicio = "-----BEGIN PUBLIC KEY-----";
            String fin = "-----END PUBLIC KEY-----";
            if (!datos.startsWith(inicio) || !datos.endsWith(fin)) throw new IllegalArgumentException();
            byte[] der = Base64.getDecoder().decode(datos.substring(inicio.length(), datos.length() - fin.length())
                .replaceAll("\\s", ""));
            ECPublicKey clave = (ECPublicKey) KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(der));
            if (clave.getParams().getCurve().getField().getFieldSize() != 256) throw new IllegalArgumentException();
            return clave;
        } catch (IllegalArgumentException error) {
            throw new GeneralSecurityException("La clave pública debe ser ECDSA de 256 bits en PEM.", error);
        }
    }

    static String huella(PublicKey clave) {
        return DiscoEvidencias.hex(DiscoEvidencias.digest().digest(clave.getEncoded()));
    }

    static boolean verifica(PublicKey clave, byte[] declaracion, byte[] firma) throws GeneralSecurityException {
        try {
            Signature verificador = Signature.getInstance("SHA256withECDSA");
            verificador.initVerify(clave);
            verificador.update(declaracion);
            return verificador.verify(Base64.getDecoder().decode(new String(firma, StandardCharsets.US_ASCII).trim()));
        } catch (IllegalArgumentException | java.security.SignatureException formatoInvalido) {
            return false;
        }
    }
}
