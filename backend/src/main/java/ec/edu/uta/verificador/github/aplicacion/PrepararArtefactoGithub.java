package ec.edu.uta.verificador.github.aplicacion;

import ec.edu.uta.verificador.verificacion.dominio.ContextoConfianza;
import ec.edu.uta.verificador.verificacion.dominio.Entrega;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import ec.edu.uta.verificador.verificacion.aplicacion.VistaRevision;

public interface PrepararArtefactoGithub {
    Entrega importar(UUID id, Path wrapper, ContextoConfianza confianza) throws IOException;
    Optional<VistaRevision> consultar(UUID id);
}
