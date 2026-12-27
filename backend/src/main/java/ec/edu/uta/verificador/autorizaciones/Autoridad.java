package ec.edu.uta.verificador.autorizaciones;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.security.interfaces.ECPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.*;

/** Anclas independientes de PostgreSQL. Aquí nunca se guarda una clave privada. */
@Component
public class Autoridad {
    private final Path raiz;

    public Autoridad(@Value("${verificador.autoridad.directorio:${user.home}/.consta/autoridad}") String ruta) {
        raiz = Paths.get(ruta).toAbsolutePath().normalize();
    }

    public boolean operador(long usuario) {
        Path archivo = raiz.resolve("operadores");
        try {
            return Files.isRegularFile(archivo,LinkOption.NOFOLLOW_LINKS)
                && Files.readAllLines(archivo,StandardCharsets.UTF_8).contains(String.valueOf(usuario));
        } catch (IOException e) { return false; }
    }

    static String sha(byte[] datos) {
        try {
            StringBuilder texto = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-256").digest(datos))
                texto.append(Character.forDigit((b & 255) >>> 4,16)).append(Character.forDigit(b & 15,16));
            return texto.toString();
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    static String huella(String publica) {
        return sha(Base64.getDecoder().decode(publica));
    }

    static boolean verifica(String publica,String documento,String firma) {
        try {
            ECPublicKey clave = (ECPublicKey)KeyFactory.getInstance("EC").generatePublic(
                new X509EncodedKeySpec(Base64.getDecoder().decode(publica)));
            if (clave.getParams().getCurve().getField().getFieldSize()!=256) return false;
            Signature verificador = Signature.getInstance("SHA256withECDSAinP1363Format");
            verificador.initVerify(clave);
            verificador.update(documento.getBytes(StandardCharsets.UTF_8));
            return verificador.verify(Base64.getDecoder().decode(firma));
        } catch (GeneralSecurityException | RuntimeException e) { return false; }
    }

    String pin(long usuario) throws IOException {
        return leer(raiz.resolve("cuenta-"+usuario+".sha256"));
    }

    String ultima(UUID proyecto) throws IOException {
        return leer(raiz.resolve(proyecto+".sha256"));
    }

    String ultimaClave(long usuario) throws IOException {
        return leer(raiz.resolve("claves-"+usuario+".sha256"));
    }

    void anclarClave(long usuario,String anterior,String siguiente) throws IOException {
        Path cabeza=raiz.resolve("claves-"+usuario+".sha256");
        if (!ultimaClave(usuario).equals(anterior)) throw new IllegalStateException("El historial de claves cambió.");
        anclarHistorial(cabeza,anterior,siguiente);
    }

    private String leer(Path archivo) throws IOException {
        if (Files.notExists(archivo,LinkOption.NOFOLLOW_LINKS)) return "";
        if (!Files.isRegularFile(archivo,LinkOption.NOFOLLOW_LINKS) || Files.size(archivo)!=64)
            throw new IOException("Registro de confianza inválido.");
        String valor = new String(Files.readAllBytes(archivo),StandardCharsets.US_ASCII);
        if (!valor.matches("[0-9a-f]{64}")) throw new IllegalStateException("El registro protegido está dañado. Firma suspendida.");
        return valor;
    }

    void anclar(long usuario,UUID proyecto,String anterior,String siguiente) throws IOException {
        if (!operador(usuario)) throw new SecurityException("No tienes el rol de autorizador.");
        if (!ultima(proyecto).equals(anterior)) throw new IllegalStateException("La política cambió. Actualiza la vista.");
        Path cabeza = raiz.resolve(proyecto+".sha256");
        anclarHistorial(cabeza,anterior,siguiente);
    }

    private void anclarHistorial(Path cabeza,String anterior,String siguiente) throws IOException {
        reemplazar(cabeza,siguiente);
        // El bloqueo de proyecto se mantiene hasta commit. Un corte entre archivos y SQL
        // deja una divergencia detectable que impide firmar, nunca una reversión silenciosa.
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCompletion(int estado) {
                if (estado != STATUS_ROLLED_BACK) return;
                try {
                    if (!leer(cabeza).equals(siguiente)) return;
                    if (anterior.isEmpty()) Files.deleteIfExists(cabeza);
                    else reemplazar(cabeza,anterior);
                } catch (IOException e) { throw new IllegalStateException("Revisar ancla de autorización.",e); }
            }
        });
    }

    private void reemplazar(Path destino,String huella) throws IOException {
        Path temporal = Files.createTempFile(raiz,"ancla-", ".tmp");
        try {
            Files.write(temporal,huella.getBytes(StandardCharsets.US_ASCII));
            Files.move(temporal,destino,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(temporal); }
    }
}
