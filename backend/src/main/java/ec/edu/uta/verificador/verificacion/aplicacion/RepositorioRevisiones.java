package ec.edu.uta.verificador.verificacion.aplicacion;

import ec.edu.uta.verificador.verificacion.dominio.Entrega;
import ec.edu.uta.verificador.verificacion.dominio.EvaluacionControl;
import ec.edu.uta.verificador.verificacion.dominio.Informe;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RepositorioRevisiones {
    void registrar(Entrega entrega, long bytes, Long cuenta);
    void registrarPublicacion(Entrega entrega, long bytes, String producto, String mensaje);
    Optional<JsonNode> publicacion(UUID id);
    Optional<Entrega> tomarPendiente();
    void recuperarInterrumpidas();
    void informarProgreso(UUID id, String actual, int evaluados, int total);
    void completar(UUID id, Informe informe);
    void fallar(UUID id, String mensaje, List<EvaluacionControl> evaluaciones);
    Optional<VistaRevision> consultar(UUID id);
    Optional<Long> propietario(UUID id);
}
