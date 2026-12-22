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

import static ec.edu.uta.verificador.verificacion.dominio.VerificacionControl.Estado.*;
import static ec.edu.uta.verificador.verificacion.infraestructura.RegistroContenedor.Paso.*;

final class InventarioEntrega {
    private static final int MAX_ENTRADAS = 10000;
    private static final long MAX_EXPANSION = 400L * 1024 * 1024;
    private static final long MAX_ENTRADA = 150L * 1024 * 1024;

    private InventarioEntrega() {}

    static List<Archivo> examinar(Path producto, Path expansion, RegistroContenedor registro) throws IOException {
        registro.iniciar(PREPARAR);
        if (expansion != null) Files.createDirectory(expansion);
        registro.registrar(PREPARAR, expansion != null ? ACREDITADA : NO_APLICA,
            expansion != null ? "Se preparó la carpeta temporal de expansión." : "El WAR o JAR se leyó sin desplegarlo.");
        List<Archivo> archivos = new ArrayList<>();
        Set<String> nombres = new HashSet<>();
        long total = 0;
        registro.iniciar(ABRIR);
        try (ZipFile zip = new ZipFile(producto.toFile())) {
            registro.registrar(ABRIR, ACREDITADA, "El lector ZIP abrió el contenedor.");
            registro.iniciar(ENTRADAS);
            if (zip.size() > MAX_ENTRADAS) throw invalido("LIMITE_ENTRADAS",
                "El contenedor declaró " + zip.size() + " entradas. El máximo es " + MAX_ENTRADAS + ".");
            registro.registrar(ENTRADAS, ACREDITADA, "Entradas declaradas: " + zip.size() + ".");
            for (Enumeration<? extends ZipEntry> entradas = zip.entries(); entradas.hasMoreElements();) {
                registro.iniciar(RUTAS);
                ZipEntry entrada = entradas.nextElement();
                String ruta = rutaSegura(entrada.getName(), entrada.isDirectory());
                if (!nombres.add(ruta.toLowerCase(Locale.ROOT)))
                    throw invalido("RUTA_DUPLICADA", "Hay rutas duplicadas o ambiguas.");
                if (entrada.isDirectory()) {
                    registro.contar(RUTAS);
                    continue;
                }
                Path destino = null;
                if (expansion != null) {
                    destino = expansion.resolve(ruta).normalize();
                    if (!destino.startsWith(expansion)) throw invalido("RUTA_FUERA", "Ruta fuera del contenedor.");
                    if (Files.isDirectory(destino))
                        throw invalido("RUTA_COLISION", "Una ruta representa un archivo y un directorio.");
                    try {
                        Files.createDirectories(destino.getParent());
                    } catch (java.nio.file.FileAlreadyExistsException e) {
                        throw invalido("RUTA_COLISION", "Una ruta de archivo se usó como directorio.");
                    }
                }
                registro.contar(RUTAS);
                Archivo archivo = leer(zip, entrada, ruta, destino, MAX_EXPANSION - total, registro);
                total += archivo.bytes;
                archivos.add(archivo);
            }
            registro.iniciar(LEER);
        }
        registro.cerrarRecorrido();
        registro.iniciar(GUARDAR);
        if (archivos.isEmpty()) throw invalido("SIN_ARCHIVOS", "El contenedor no tiene archivos.");
        return archivos;
    }

    private static Archivo leer(ZipFile zip, ZipEntry entrada, String ruta, Path destino, long restante,
                                RegistroContenedor registro) throws IOException {
        registro.iniciar(CALCULAR);
        MessageDigest digest = DiscoEvidencias.digest();
        CRC32 crc = new CRC32();
        long leidos = 0;
        registro.iniciar(LEER);
        try (InputStream in = zip.getInputStream(entrada);
             OutputStream out = destino == null ? null : Files.newOutputStream(destino, java.nio.file.StandardOpenOption.CREATE_NEW)) {
            byte[] bloque = new byte[65536];
            int n;
            while ((n = in.read(bloque)) != -1) {
                leidos += n;
                if (leidos > MAX_ENTRADA || leidos > restante) throw invalido("LIMITE_EXPANSION",
                    "Se superó el " + (leidos > MAX_ENTRADA ? "límite de 150 MiB por archivo." : "límite acumulado de 400 MiB."));
                registro.iniciar(CALCULAR);
                digest.update(bloque, 0, n);
                registro.iniciar(LEER);
                crc.update(bloque, 0, n);
                if (out != null) out.write(bloque, 0, n);
            }
        }
        registro.contar(LEER);
        registro.iniciar(COTEJAR);
        if (entrada.getSize() != leidos || entrada.getCrc() != crc.getValue()) {
            throw invalido("TAMANO_O_CRC", "La entrada declaró " + entrada.getSize() + " bytes y CRC " + entrada.getCrc()
                + ". Se leyeron " + leidos + " bytes y se obtuvo CRC " + crc.getValue() + ".");
        }
        registro.contar(COTEJAR);
        registro.iniciar(CALCULAR);
        Archivo archivo = new Archivo(ruta, leidos, DiscoEvidencias.hex(digest.digest()));
        registro.contar(CALCULAR);
        return archivo;
    }

    private static String rutaSegura(String nombre, boolean directorio) throws ZipException {
        String ruta = directorio && nombre.endsWith("/") ? nombre.substring(0, nombre.length() - 1) : nombre;
        if (ruta.isEmpty() || ruta.length() > 512 || ruta.contains("\\") || !ruta.matches("[^:<>\"|?*\\p{Cntrl}]+")) {
            throw invalido("RUTA_INVALIDA", "El contenedor tiene una ruta inválida.");
        }
        for (String parte : ruta.split("/", -1)) {
            if (parte.isEmpty() || parte.endsWith(".") || parte.endsWith(" ") || parte.matches(
                "(?i)(CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])(\\..*)?")) {
                throw invalido("RUTA_AMBIGUA", "El contenedor tiene una ruta ambigua.");
            }
        }
        return ruta;
    }

    private static ContenedorInvalido invalido(String codigo, String problema) {
        return new ContenedorInvalido(codigo, problema);
    }

    static final class ContenedorInvalido extends ZipException {
        final String codigo;

        ContenedorInvalido(String codigo, String problema) {
            super(problema);
            this.codigo = codigo;
        }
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
