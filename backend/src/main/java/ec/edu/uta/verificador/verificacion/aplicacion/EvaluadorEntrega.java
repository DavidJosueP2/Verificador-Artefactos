package ec.edu.uta.verificador.verificacion.aplicacion;

import ec.edu.uta.verificador.verificacion.dominio.Entrega;
import ec.edu.uta.verificador.verificacion.dominio.Informe;
import java.io.IOException;

public interface EvaluadorEntrega {
    Informe evaluar(Entrega entrega) throws IOException;
}
