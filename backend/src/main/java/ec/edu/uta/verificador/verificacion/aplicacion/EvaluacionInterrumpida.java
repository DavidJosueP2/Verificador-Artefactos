package ec.edu.uta.verificador.verificacion.aplicacion;

import ec.edu.uta.verificador.verificacion.dominio.EvaluacionControl;

import java.io.IOException;
import java.util.Collections;
import java.util.ArrayList;
import java.util.List;

public final class EvaluacionInterrumpida extends IOException {
    private final List<EvaluacionControl> evaluaciones;

    public EvaluacionInterrumpida(Throwable causa, EvaluacionControl evaluacion) {
        this(causa, Collections.singletonList(evaluacion));
    }

    public EvaluacionInterrumpida(Throwable causa, List<EvaluacionControl> evaluaciones) {
        super("La ejecución de la revisión se interrumpió.", causa);
        this.evaluaciones = Collections.unmodifiableList(new ArrayList<>(evaluaciones));
    }

    public List<EvaluacionControl> evaluaciones() {
        return evaluaciones;
    }
}
