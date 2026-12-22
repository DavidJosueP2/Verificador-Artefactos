package ec.edu.uta.verificador.verificacion.aplicacion;

import ec.edu.uta.verificador.verificacion.dominio.Entrega;
import ec.edu.uta.verificador.verificacion.dominio.ContextoConfianza;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.UUID;

public interface ArchivosRevision {
    long recibir(Entrega entrega, InputStream archivo, InputStream procedencia, InputStream firma,
                 ContextoConfianza confianza) throws IOException;
    void descartar(Entrega entrega) throws IOException;
    Path evidencia(UUID id, String archivo);
}
