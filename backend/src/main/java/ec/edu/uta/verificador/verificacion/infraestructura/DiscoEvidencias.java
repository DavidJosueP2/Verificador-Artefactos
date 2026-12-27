package ec.edu.uta.verificador.verificacion.infraestructura;

import com.fasterxml.jackson.databind.ObjectMapper;
import ec.edu.uta.verificador.verificacion.aplicacion.ArchivosRevision;
import ec.edu.uta.verificador.verificacion.aplicacion.ContratoConstruccion;
import ec.edu.uta.verificador.verificacion.dominio.ContextoConfianza;
import ec.edu.uta.verificador.verificacion.dominio.Entrega;
import ec.edu.uta.verificador.verificacion.dominio.RegistroConstruccion;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.UUID;
import java.util.Map;
import java.util.Arrays;
import java.util.List;
import java.util.Collections;

import static ec.edu.uta.verificador.github.aplicacion.FirmaDeConstruccion.*;

@Component
class DiscoEvidencias implements ArchivosRevision {
    static final String PROCEDENCIA = "procedencia.json";
    static final String ARCHIVO_FIRMA = "firma.sigstore.json";
    static final String SBOM = "sbom.cdx.json";
    static final String POLITICA = "evaluacion-opa.json";
    static final String ARCHIVO_INVENTARIO = "inventario.json";
    static final String PERFIL = "perfil.json";
    static final String REGLAS = "verificacion.rego";
    private static final String CONTEXTO = "configuracion-ci.json";
    private static final long LIMITE_EVIDENCIA = 2L * 1024 * 1024;
    private static final long LIMITE_ARTEFACTO = 150L * 1024 * 1024;
    private static final List<String> ANEXOS = Arrays.asList(SBOM_WORKSPACE, FIRMA_INTERNA, CLAVE_PUBLICA, AUTORIZACION, RegistroConstruccion.ARCHIVO, ContratoConstruccion.ARCHIVO);

    private final Path raiz;
    private final ObjectMapper json;

    DiscoEvidencias(@Value("${verificador.evidencias.directorio}") String directorio, ObjectMapper json) {
        raiz = Paths.get(directorio).toAbsolutePath().normalize();
        this.json = json;
    }

    @Override
    public long recibir(Entrega entrega, InputStream archivo, InputStream procedencia, InputStream firma,
                        ContextoConfianza confianza) throws IOException {
        return recibir(entrega, archivo, procedencia, firma, confianza, Collections.emptyMap());
    }

    @Override
    public long recibir(Entrega entrega, InputStream archivo, InputStream procedencia, InputStream firma,
                        ContextoConfianza confianza, Map<String, InputStream> anexos) throws IOException {
        if (!ANEXOS.containsAll(anexos.keySet())) throw new IllegalArgumentException("Evidencia anexa no admitida.");
        Files.createDirectories(raiz);
        Files.createDirectory(carpeta(entrega.id));
        try {
            long bytes = copiar(archivo, producto(entrega), LIMITE_ARTEFACTO);
            if (procedencia != null) copiar(procedencia, evidencia(entrega.id, PROCEDENCIA), LIMITE_EVIDENCIA);
            if (firma != null) copiar(firma, evidencia(entrega.id, ARCHIVO_FIRMA), LIMITE_EVIDENCIA);
            for (Map.Entry<String, InputStream> anexo : anexos.entrySet()) {
                copiar(anexo.getValue(), evidencia(entrega.id, anexo.getKey()), LIMITE_EVIDENCIA);
            }
            if (confianza != null) json.writeValue(evidencia(entrega.id, CONTEXTO).toFile(), confianza);
            return bytes;
        } catch (IOException | RuntimeException error) {
            try {
                descartar(entrega);
            } catch (IOException limpieza) {
                error.addSuppressed(limpieza);
            }
            throw error;
        }
    }

    @Override
    public void descartar(Entrega entrega) throws IOException {
        Files.deleteIfExists(producto(entrega));
        Files.deleteIfExists(evidencia(entrega.id, PROCEDENCIA));
        Files.deleteIfExists(evidencia(entrega.id, ARCHIVO_FIRMA));
        Files.deleteIfExists(evidencia(entrega.id, CONTEXTO));
        for (String anexo : ANEXOS) Files.deleteIfExists(evidencia(entrega.id, anexo));
        Files.deleteIfExists(carpeta(entrega.id));
    }

    @Override
    public InputStream abrirProductoVerificado(Entrega entrega, long bytes, String sha256) throws IOException {
        Path original = producto(entrega);
        if (!Files.isDirectory(original.getParent(), LinkOption.NOFOLLOW_LINKS)
                || !Files.isRegularFile(original, LinkOption.NOFOLLOW_LINKS)) {
            throw new NoSuchFileException(original.getFileName().toString());
        }
        if (bytes <= 0 || bytes > LIMITE_ARTEFACTO || Files.size(original) != bytes) {
            throw new IOException("El tamaño no corresponde al informe.");
        }
        Path copia = Files.createTempFile("eeasa-descarga-", ".tmp");
        MessageDigest digest = digest();
        try {
            // Se envía esta misma copia después del cotejo. No se vuelve a abrir el original.
            try (InputStream entrada = new DigestInputStream(Files.newInputStream(original, LinkOption.NOFOLLOW_LINKS), digest)) {
                if (copiar(entrada, copia, bytes) != bytes || !hex(digest.digest()).equals(sha256)) {
                    throw new IOException("El producto no corresponde a la huella del informe.");
                }
            }
            return Files.newInputStream(copia, StandardOpenOption.READ, StandardOpenOption.DELETE_ON_CLOSE);
        } catch (IOException | RuntimeException error) {
            try {
                Files.deleteIfExists(copia);
            } catch (IOException limpieza) {
                error.addSuppressed(limpieza);
            }
            throw error;
        }
    }

    @Override
    public byte[] leerConstancia(UUID id, String nombre, String sha256) throws IOException {
        if (!ContratoConstruccion.ARCHIVO.equals(nombre) && !"publicacion.json".equals(nombre) && !PROCEDENCIA.equals(nombre) && !AUTORIZACION.equals(nombre) && !RegistroConstruccion.ARCHIVO.equals(nombre)
                && !SBOM.equals(nombre) && !SBOM_WORKSPACE.equals(nombre))
            throw new IllegalArgumentException("Constancia desconocida.");
        if (!Files.readAttributes(carpeta(id), java.nio.file.attribute.BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS)
                .isDirectory()) throw new IOException("Directorio de evidencia inválido.");
        ByteArrayOutputStream copia = new ByteArrayOutputStream();
        MessageDigest digest = digest();
        try (InputStream entrada = Files.newInputStream(evidencia(id, nombre), LinkOption.NOFOLLOW_LINKS)) {
            byte[] bloque = new byte[8192];
            int leidos;
            while ((leidos = entrada.read(bloque)) != -1) {
                if (copia.size() + leidos > (SBOM.equals(nombre) ? 32L * 1024 * 1024 : LIMITE_EVIDENCIA)) throw new IOException("Constancia demasiado grande.");
                digest.update(bloque, 0, leidos);
                copia.write(bloque, 0, leidos);
            }
        }
        if (!hex(digest.digest()).equals(sha256)) throw new HuellaDistinta();
        return copia.toByteArray();
    }

    ContextoConfianza contexto(UUID id) throws IOException {
        Path ruta = evidencia(id, CONTEXTO);
        return Files.isRegularFile(ruta) ? json.readValue(ruta.toFile(), ContextoConfianza.class) : null;
    }

    @Override
    public Path evidencia(UUID id, String archivo) {
        return carpeta(id).resolve(archivo);
    }

    Path carpeta(UUID id) {
        return raiz.resolve(id.toString());
    }

    Path producto(Entrega entrega) {
        return carpeta(entrega.id).resolve("producto." + entrega.tipo.name().toLowerCase(java.util.Locale.ROOT));
    }

    static String sha256(Path archivo) throws IOException {
        try (InputStream entrada = Files.newInputStream(archivo)) {
            return hex(digerir(entrada));
        }
    }

    static byte[] digerir(InputStream entrada) throws IOException {
        MessageDigest digest = digest();
        byte[] bloque = new byte[65536];
        int n;
        while ((n = entrada.read(bloque)) != -1) digest.update(bloque, 0, n);
        return digest.digest();
    }

    static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static String hex(byte[] datos) {
        char[] salida = new char[datos.length * 2];
        final String alfabeto = "0123456789abcdef";
        for (int i = 0; i < datos.length; ++i) {
            salida[i * 2] = alfabeto.charAt((datos[i] & 255) >>> 4);
            salida[i * 2 + 1] = alfabeto.charAt(datos[i] & 15);
        }
        return new String(salida);
    }

    private static long copiar(InputStream entrada, Path ruta, long maximo) throws IOException {
        try (OutputStream salida = Files.newOutputStream(ruta)) {
            byte[] bloque = new byte[65536];
            long total = 0;
            int n;
            while ((n = entrada.read(bloque)) != -1) {
                total += n;
                if (total > maximo) throw new IllegalArgumentException("Se excedió el tamaño permitido de la entrega o la evidencia.");
                salida.write(bloque, 0, n);
            }
            if (total == 0) throw new IllegalArgumentException("Los archivos adjuntos deben tener contenido.");
            return total;
        }
    }
}
