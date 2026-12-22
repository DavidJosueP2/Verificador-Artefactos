package ec.edu.uta.verificador.verificacion.infraestructura;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

final class InventarioEntrega {
    private static final int MAX_ENTRADAS = 10000;
    private static final long MAX_EXPANSION = 400L * 1024 * 1024;
    private static final long MAX_ENTRADA = 150L * 1024 * 1024;

    private InventarioEntrega() {}

    static List<Archivo> examinar(Path producto, Path expansion) throws IOException {
        if (expansion != null) Files.createDirectory(expansion);
        List<Archivo> archivos = new ArrayList<>();
        Set<String> nombres = new HashSet<>();
        long total = 0;
        try (ZipFile zip = new ZipFile(producto.toFile())) {
            if (zip.size() > MAX_ENTRADAS) throw invalido("Demasiadas entradas en el contenedor.");
            for (Enumeration<? extends ZipEntry> entradas = zip.entries(); entradas.hasMoreElements();) {
                ZipEntry entrada = entradas.nextElement();
                String ruta = rutaSegura(entrada.getName(), entrada.isDirectory());
                if (!nombres.add(ruta.toLowerCase(Locale.ROOT))) throw invalido("Hay rutas duplicadas o ambiguas.");
                if (entrada.isDirectory()) continue;
                Path destino = null;
                if (expansion != null) {
                    destino = expansion.resolve(ruta).normalize();
                    if (!destino.startsWith(expansion)) throw invalido("Ruta fuera del contenedor.");
                    if (Files.isDirectory(destino)) throw invalido("Una ruta representa un archivo y un directorio.");
                    try {
                        Files.createDirectories(destino.getParent());
                    } catch (java.nio.file.FileAlreadyExistsException e) {
                        throw invalido("Una ruta de archivo se usó como directorio.");
                    }
                }
                Archivo archivo = leer(zip, entrada, ruta, destino, MAX_EXPANSION - total);
                total += archivo.bytes;
                archivos.add(archivo);
            }
        }
        if (archivos.isEmpty()) throw invalido("El contenedor no tiene archivos.");
        return archivos;
    }

    private static Archivo leer(ZipFile zip, ZipEntry entrada, String ruta, Path destino, long restante) throws IOException {
        MessageDigest digest = DiscoEvidencias.digest();
        CRC32 crc = new CRC32();
        long leidos = 0;
        try (InputStream in = zip.getInputStream(entrada);
             OutputStream out = destino == null ? null : Files.newOutputStream(destino, java.nio.file.StandardOpenOption.CREATE_NEW)) {
            byte[] bloque = new byte[65536];
            int n;
            while ((n = in.read(bloque)) != -1) {
                leidos += n;
                if (leidos > MAX_ENTRADA || leidos > restante) throw invalido("La expansión del contenedor excede el límite.");
                digest.update(bloque, 0, n);
                crc.update(bloque, 0, n);
                if (out != null) out.write(bloque, 0, n);
            }
        }
        if (entrada.getSize() != leidos || entrada.getCrc() != crc.getValue()) {
            throw invalido("Una entrada no coincide con el tamaño o CRC del contenedor.");
        }
        return new Archivo(ruta, leidos, DiscoEvidencias.hex(digest.digest()));
    }

    private static String rutaSegura(String nombre, boolean directorio) throws ZipException {
        String ruta = directorio && nombre.endsWith("/") ? nombre.substring(0, nombre.length() - 1) : nombre;
        if (ruta.isEmpty() || ruta.length() > 512 || ruta.contains("\\") || !ruta.matches("[^:<>\"|?*\\p{Cntrl}]+")) {
            throw invalido("El contenedor tiene una ruta inválida.");
        }
        for (String parte : ruta.split("/", -1)) {
            if (parte.isEmpty() || parte.endsWith(".") || parte.endsWith(" ") || parte.matches(
                "(?i)(CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])(\\..*)?")) {
                throw invalido("El contenedor tiene una ruta ambigua.");
            }
        }
        return ruta;
    }

    private static ZipException invalido(String problema) {
        return new ZipException(problema);
    }

    static final class Archivo {
        public final String ruta;
        public final long bytes;
        public final String sha256;

        Archivo(String ruta, long bytes, String sha256) {
            this.ruta = ruta;
            this.bytes = bytes;
            this.sha256 = sha256;
        }
    }
}
