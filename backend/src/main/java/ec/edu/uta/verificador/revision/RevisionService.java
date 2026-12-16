package ec.edu.uta.verificador.revision;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
class RevisionService {

    private static final Logger LOG = LoggerFactory.getLogger(RevisionService.class);
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private final AlmacenRevisiones almacen;
    private final TaskExecutor ejecutor;
    private final Set<UUID> activas = ConcurrentHashMap.newKeySet();

    RevisionService(AlmacenRevisiones almacen, @Qualifier("ejecutorRevisiones") TaskExecutor ejecutor) {
        this.almacen = almacen;
        this.ejecutor = ejecutor;
    }

    Revision iniciar(MultipartFile archivo) {
        String nombre = nombreSeguro(archivo.getOriginalFilename());
        if (archivo.isEmpty() || !nombre.toLowerCase(Locale.ROOT).endsWith(".war")) {
            throw new RevisionException(HttpStatus.BAD_REQUEST, "Selecciona un archivo .war que no esté vacío.");
        }

        UUID id = UUID.randomUUID();
        activas.add(id);
        boolean entregada = false;
        boolean almacenada = false;
        try {
            Path candidato;
            try (InputStream contenido = archivo.getInputStream()) {
                candidato = almacen.crear(id, contenido);
                almacenada = true;
            }

            Revision revision = Revision.recibida(id, nombre, Files.size(candidato));
            almacen.guardar(revision);
            ejecutor.execute(() -> preparar(revision, candidato));
            entregada = true;
            return revision;
        } catch (RejectedExecutionException error) {
            throw new RevisionException(HttpStatus.SERVICE_UNAVAILABLE,
                "Hay varias revisiones pendientes. Intenta nuevamente en un momento.");
        } catch (IOException error) {
            LOG.error("No se pudo recibir la revisión {}", id, error);
            throw new RevisionException(HttpStatus.INTERNAL_SERVER_ERROR, "El servidor no pudo guardar el WAR.", error);
        } finally {
            if (!entregada) {
                if (almacenada) {
                    try {
                        almacen.descartar(id);
                    } catch (IOException error) {
                        LOG.warn("No se pudo retirar la recepción incompleta {}", id, error);
                    }
                }
                activas.remove(id);
            }
        }
    }

    Revision consultar(UUID id) {
        try {
            Revision revision = almacen.consultar(id);
            if (revision.getEstado().enCurso() && !activas.contains(id)) {
                // El worker pudo terminar entre la lectura del estado y la consulta del conjunto activo.
                return almacen.interrumpirSiIncompleta(id);
            }
            return revision;
        } catch (NoSuchFileException error) {
            throw new RevisionException(HttpStatus.NOT_FOUND, "No se encontró esa revisión.");
        } catch (IOException error) {
            LOG.error("No se pudo consultar la revisión {}", id, error);
            throw new RevisionException(HttpStatus.INTERNAL_SERVER_ERROR, "No se pudo leer el estado de la revisión.", error);
        }
    }

    private void preparar(Revision revision, Path candidato) {
        Revision etapa = revision;
        try {
            etapa = revision.enEtapa(Revision.Estado.VALIDANDO_WAR);
            almacen.guardar(etapa);
            validarArchivo(candidato);
            etapa = etapa.enEtapa(Revision.Estado.CALCULANDO_HUELLA);
            almacen.guardar(etapa);
            almacen.guardar(etapa.preparada(calcularHuella(candidato)));
        } catch (ZipException error) {
            registrarFallo(etapa, "El archivo recibido no tiene una estructura WAR legible.", error);
        } catch (IOException | RuntimeException error) {
            registrarFallo(etapa, "Ocurrió un problema al preparar el WAR. Puedes volver a cargar el original.", error);
        } finally {
            activas.remove(revision.getId());
        }
    }

    private void registrarFallo(Revision etapa, String mensaje, Exception error) {
        LOG.warn("Falló la preparación de la revisión {}", etapa.getId(), error);
        try {
            almacen.guardar(etapa.fallida(mensaje));
        } catch (IOException escritura) {
            LOG.error("No se pudo guardar el error de la revisión {}", etapa.getId(), escritura);
        }
    }

    private static String nombreSeguro(String original) {
        if (original == null) return "";
        String uniforme = original.replace('\\', '/');
        String nombre = uniforme.substring(uniforme.lastIndexOf('/') + 1).replaceAll("\\p{Cntrl}", "").trim();
        return nombre.length() <= 255 ? nombre : nombre.substring(0, 251) + nombre.substring(nombre.length() - 4);
    }

    private static void validarArchivo(Path candidato) throws IOException {
        try (ZipFile war = new ZipFile(candidato.toFile())) {
            if (war.stream().noneMatch(entrada -> !entrada.isDirectory())) {
                throw new ZipException("El contenedor WAR no contiene archivos.");
            }
        }
    }

    private static String calcularHuella(Path candidato) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException("SHA-256 no está disponible", error);
        }
        try (InputStream contenido = Files.newInputStream(candidato)) {
            byte[] bloque = new byte[64 * 1024];
            int leidos;
            while ((leidos = contenido.read(bloque)) != -1) {
                digest.update(bloque, 0, leidos);
            }
        }
        byte[] huella = digest.digest();
        char[] texto = new char[huella.length * 2];
        for (int indice = 0; indice < huella.length; indice++) {
            int valor = huella[indice] & 0xff;
            texto[indice * 2] = HEX[valor >>> 4];
            texto[indice * 2 + 1] = HEX[valor & 0xf];
        }
        return new String(texto);
    }
}
