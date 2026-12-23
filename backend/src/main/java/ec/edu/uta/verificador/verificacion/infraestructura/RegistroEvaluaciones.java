package ec.edu.uta.verificador.verificacion.infraestructura;

import ec.edu.uta.verificador.verificacion.dominio.Entrega;
import ec.edu.uta.verificador.verificacion.dominio.EvaluacionControl;
import ec.edu.uta.verificador.verificacion.dominio.Resultado;
import ec.edu.uta.verificador.verificacion.dominio.VerificacionControl;
import ec.edu.uta.verificador.verificacion.dominio.VerificacionControl.Estado;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static ec.edu.uta.verificador.verificacion.dominio.VerificacionControl.Estado.*;

final class RegistroEvaluaciones {
    private final Entrega entrega;
    private final String huella;
    final List<EvaluacionControl> evaluaciones = new ArrayList<>();

    RegistroEvaluaciones(Entrega entrega, String huella) {
        this.entrega = entrega;
        this.huella = huella;
    }

    Medicion medir(Resultado.Control control, int cantidad) {
        return medir(control, cantidad, "1.0.0");
    }

    Medicion medir(Resultado.Control control, int cantidad, String version) {
        return new Medicion(control, cantidad, version);
    }

    final class Medicion {
        private final Resultado.Control control;
        private final VerificacionControl[] pasos;
        private final String version;
        private final Instant fecha = Instant.now();
        private final long inicio = System.nanoTime();

        private Medicion(Resultado.Control control, int cantidad, String version) {
            this.control = control;
            this.pasos = new VerificacionControl[cantidad];
            this.version = version;
        }

        void comprobar(int numero, boolean satisfecha, String observado, String codigo, String evidencia) {
            paso(numero, satisfecha ? ACREDITADA : REFUTADA, observado, satisfecha ? null : codigo, evidencia);
        }

        void paso(int numero, Estado estado, String observado, String codigo, String evidencia) {
            pasos[numero - 1] = new VerificacionControl(control.id + ".0" + numero, estado, observado, codigo, evidencia);
        }

        Resultado terminar(Resultado.Estado estado, String detalle) {
            List<VerificacionControl> verificaciones = new ArrayList<>(pasos.length);
            for (int i = 0; i < pasos.length; i++) {
                if (pasos[i] == null) paso(i + 1, NO_EJECUTADA, null, null, null);
                verificaciones.add(pasos[i]);
            }
            evaluaciones.add(new EvaluacionControl(control.id, version, estado, detalle, fecha,
                TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - inicio), entrega.tipo.name(), huella, null, verificaciones));
            return new Resultado(control, estado, detalle);
        }

        Resultado juicio(boolean valido, String favorable, String desfavorable) {
            return terminar(valido ? Resultado.Estado.ACREDITADO : Resultado.Estado.REFUTADO,
                valido ? favorable : desfavorable);
        }
    }
}
