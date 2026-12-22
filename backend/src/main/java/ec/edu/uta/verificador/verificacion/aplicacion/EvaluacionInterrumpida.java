package ec.edu.uta.verificador.verificacion.aplicacion;

import ec.edu.uta.verificador.verificacion.dominio.EvaluacionControl;

import java.io.IOException;
import java.util.Collections;
import java.util.List;

public final class EvaluacionInterrumpida extends IOException {
    private final EvaluacionControl evaluacion;

    public EvaluacionInterrumpida(Throwable causa, EvaluacionControl evaluacion) {
        super("La ejecución de la revisión se interrumpió.", causa);
        this.evaluacion = evaluacion;
    }

    public List<EvaluacionControl> evaluaciones() {
        return Collections.singletonList(evaluacion);
    }
}
