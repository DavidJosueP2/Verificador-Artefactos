package ec.edu.uta.verificador.verificacion.infraestructura;

import ec.edu.uta.verificador.verificacion.aplicacion.RevisarEntrega;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class ProcesadorRevisiones {
    private final RevisarEntrega servicio;

    ProcesadorRevisiones(RevisarEntrega servicio) {
        this.servicio = servicio;
    }

    @Scheduled(fixedDelayString = "${verificador.procesador.demora:1000}")
    void procesar() {
        servicio.procesarPendiente();
    }
}
