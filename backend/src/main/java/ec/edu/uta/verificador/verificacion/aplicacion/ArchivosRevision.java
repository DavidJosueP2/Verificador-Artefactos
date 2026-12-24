package ec.edu.uta.verificador.verificacion.aplicacion;

import ec.edu.uta.verificador.verificacion.dominio.Entrega;
import ec.edu.uta.verificador.verificacion.dominio.ContextoConfianza;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

public interface ArchivosRevision {
    long recibir(Entrega entrega, InputStream archivo, InputStream procedencia, InputStream firma,
                 ContextoConfianza confianza) throws IOException;
    default long recibir(Entrega entrega, InputStream archivo, InputStream procedencia, InputStream firma,
                         ContextoConfianza confianza, Map<String, InputStream> anexos) throws IOException {
        if (!anexos.isEmpty()) throw new IOException("El almacén no admite evidencias anexas.");
        return recibir(entrega, archivo, procedencia, firma, confianza);
    }
    void descartar(Entrega entrega) throws IOException;
    InputStream abrirProductoVerificado(Entrega entrega, long bytes, String sha256) throws IOException;
    byte[] leerConstancia(UUID id, String nombre, String sha256) throws IOException;

    final class HuellaDistinta extends IOException {
        public HuellaDistinta() { super("La evidencia difiere del registro."); }
    }

    Path evidencia(UUID id, String archivo);
}
