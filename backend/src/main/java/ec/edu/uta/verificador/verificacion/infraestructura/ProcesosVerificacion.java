package ec.edu.uta.verificador.verificacion.infraestructura;

import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Collections;
import java.util.concurrent.TimeUnit;

@Component
class ProcesosVerificacion {
    private static final long MAX_SALIDA = 32L * 1024 * 1024;
    private static final long MAX_ERROR = 1024L * 1024;

    int ejecutar(List<String> comando, Path salida, Path error, int segundos) throws IOException {
        return ejecutar(comando, salida, error, segundos, Collections.emptyMap());
    }

    int ejecutar(List<String> comando, Path salida, Path error, int segundos, Map<String, String> entorno) throws IOException {
        ProcessBuilder builder = new ProcessBuilder(comando)
            .redirectOutput(salida.toFile())
            .redirectError(error.toFile());
        if (entorno.containsKey("GRYPE_DB_CACHE_DIR")) {
            builder.directory(salida.getParent().toFile());
            builder.environment().keySet().removeIf(k ->
                !k.matches("(?i)PATH|SystemRoot|WINDIR|TMP|TEMP|LANG|SSL_CERT_FILE"));
            builder.environment().put("HOME", salida.getParent().toString());
        }
        builder.environment().put("SYFT_CHECK_FOR_APP_UPDATE", "false");
        builder.environment().remove("VERIFICADOR_CONSTRUCTOR_FIRMA_PASSWORD");
        builder.environment().remove("COSIGN_PASSWORD");
        builder.environment().putAll(entorno);
        Process proceso = builder.start();
        long vence = System.nanoTime() + TimeUnit.SECONDS.toNanos(segundos);
        try {
            proceso.getOutputStream().close();
            while (!proceso.waitFor(100, TimeUnit.MILLISECONDS)) {
                validarTamanos(salida, error);
                if (System.nanoTime() >= vence) throw new IOException("Tiempo de ejecución de la herramienta agotado.");
            }
            validarTamanos(salida, error);
            return proceso.exitValue();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IOException("Ejecución de herramienta interrumpida.", ex);
        } finally {
            if (proceso.isAlive()) proceso.destroyForcibly();
        }
    }

    private static void validarTamanos(Path salida, Path error) throws IOException {
        if (Files.size(salida) > MAX_SALIDA || Files.size(error) > MAX_ERROR) {
            throw new IOException("La salida de la herramienta excedió sus límites.");
        }
    }
}
