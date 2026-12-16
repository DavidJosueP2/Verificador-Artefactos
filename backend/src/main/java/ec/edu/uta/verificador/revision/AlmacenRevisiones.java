package ec.edu.uta.verificador.revision;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
class AlmacenRevisiones {

    private final Path raiz;
    private final ObjectMapper mapper;

    AlmacenRevisiones(@Value("${verificador.revisiones.directorio}") String directorio, ObjectMapper mapper) {
        this.raiz = Paths.get(directorio).toAbsolutePath().normalize();
        this.mapper = mapper;
    }

    Path crear(UUID id, InputStream contenido) throws IOException {
        Files.createDirectories(raiz);
        Path destino = Files.createDirectory(directorio(id));
        try {
            Path artefacto = destino.resolve("artefacto.war");
            Files.copy(contenido, artefacto);
            return artefacto;
        } catch (IOException error) {
            try {
                descartar(id);
            } catch (IOException limpieza) {
                error.addSuppressed(limpieza);
            }
            throw error;
        }
    }

    synchronized Revision consultar(UUID id) throws IOException {
        try (InputStream entrada = Files.newInputStream(directorio(id).resolve("estado.json"))) {
            return mapper.readValue(entrada, Revision.class);
        }
    }

    synchronized Revision interrumpirSiIncompleta(UUID id) throws IOException {
        Revision actual = consultar(id);
        if (!actual.getEstado().enCurso()) return actual;

        Revision interrumpida = actual.fallida(
            "La preparación se interrumpió. Puedes iniciar una nueva revisión con el WAR original.");
        guardar(interrumpida);
        return interrumpida;
    }

    synchronized void guardar(Revision revision) throws IOException {
        Path carpeta = directorio(revision.getId());
        Path temporal = Files.createTempFile(carpeta, "estado-", ".tmp");
        Path definitivo = carpeta.resolve("estado.json");
        try {
            mapper.writeValue(temporal.toFile(), revision);
            try {
                Files.move(temporal, definitivo, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException error) {
                Files.move(temporal, definitivo, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporal);
        }
    }

    synchronized void descartar(UUID id) throws IOException {
        Path carpeta = directorio(id);
        Files.deleteIfExists(carpeta.resolve("estado.json"));
        Files.deleteIfExists(carpeta.resolve("artefacto.war"));
        Files.deleteIfExists(carpeta);
    }

    private Path directorio(UUID id) {
        return raiz.resolve(id.toString());
    }
}
