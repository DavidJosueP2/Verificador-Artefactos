package ec.edu.uta.verificador.verificacion.aplicacion;

import ec.edu.uta.verificador.verificacion.dominio.Entrega;
import ec.edu.uta.verificador.verificacion.dominio.Informe;
import java.io.IOException;

public interface EvaluadorEntrega {
    interface Progreso {
        void informar(String actual, int evaluados, int total);
    }

    Informe evaluar(Entrega entrega, Progreso progreso) throws IOException;

    default Informe evaluar(Entrega entrega) throws IOException {
        return evaluar(entrega, (actual, evaluados, total) -> {});
    }
}
