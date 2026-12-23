package ec.edu.uta.verificador.verificacion.aplicacion;

import ec.edu.uta.verificador.verificacion.dominio.Entrega;
import ec.edu.uta.verificador.verificacion.dominio.EvaluacionControl;
import ec.edu.uta.verificador.verificacion.dominio.Informe;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RepositorioRevisiones {
    void registrar(Entrega entrega, long bytes, Long cuenta);
    Optional<Entrega> tomarPendiente();
    void recuperarInterrumpidas();
    void informarProgreso(UUID id, String actual, int evaluados, int total);
    void completar(UUID id, Informe informe);
    void fallar(UUID id, String mensaje, List<EvaluacionControl> evaluaciones);
    Optional<VistaRevision> consultar(UUID id);
    Optional<Long> propietario(UUID id);
}
