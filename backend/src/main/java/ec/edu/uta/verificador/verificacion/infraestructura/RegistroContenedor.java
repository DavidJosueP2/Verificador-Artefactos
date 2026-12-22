package ec.edu.uta.verificador.verificacion.infraestructura;

import ec.edu.uta.verificador.verificacion.dominio.Entrega;
import ec.edu.uta.verificador.verificacion.dominio.EvaluacionControl;
import ec.edu.uta.verificador.verificacion.dominio.Resultado;
import ec.edu.uta.verificador.verificacion.dominio.VerificacionControl;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static ec.edu.uta.verificador.verificacion.dominio.VerificacionControl.Estado.*;

final class RegistroContenedor {
    static final String VERSION = "1.0.0";
    enum Paso {
        PREPARAR("LOCAL-01.01"), ABRIR("LOCAL-01.02"), ENTRADAS("LOCAL-01.03"), RUTAS("LOCAL-01.04"),
        LEER("LOCAL-01.05"), COTEJAR("LOCAL-01.06"), CALCULAR("LOCAL-01.07"), GUARDAR("LOCAL-01.08");

        final String id;
        Paso(String id) { this.id = id; }
    }

    private final Map<Paso, VerificacionControl> resultado = new EnumMap<>(Paso.class);
    private final Map<Paso, Integer> parciales = new EnumMap<>(Paso.class);
    private final Instant inicio = Instant.now();
    private final long reloj = System.nanoTime();
    private Paso actual = Paso.ABRIR;
    private Integer archivos;

    void iniciar(Paso paso) { actual = paso; }

    void contar(Paso paso) { parciales.merge(paso, 1, Integer::sum); }

    void cerrarRecorrido() {
        cerrar(Paso.RUTAS, "Rutas admitidas");
        cerrar(Paso.LEER, "Archivos leídos dentro de los límites");
        cerrar(Paso.COTEJAR, "Archivos cuyo tamaño y CRC coinciden");
        cerrar(Paso.CALCULAR, "Archivos con SHA-256 calculado");
    }

    private void cerrar(Paso paso, String etiqueta) {
        Integer cantidad = parciales.remove(paso);
        if (cantidad != null) registrar(paso, ACREDITADA, etiqueta + ": " + cantidad + ".");
    }

    void registrar(Paso paso, VerificacionControl.Estado estado, String observado) {
        resultado.put(paso, new VerificacionControl(paso.id, estado, observado, null, null));
    }

    void guardar(int cantidad) {
        archivos = cantidad;
        resultado.put(Paso.GUARDAR, new VerificacionControl(Paso.GUARDAR.id, ACREDITADA,
            "Se escribió el inventario de " + cantidad + " archivos.", null, DiscoEvidencias.ARCHIVO_INVENTARIO));
        for (Paso paso : new Paso[]{Paso.RUTAS, Paso.LEER, Paso.CALCULAR}) {
            VerificacionControl verificacion = resultado.get(paso);
            if (verificacion != null) resultado.put(paso, new VerificacionControl(
                paso.id, verificacion.estado, verificacion.observado, null, DiscoEvidencias.ARCHIVO_INVENTARIO));
        }
    }

    void fallar(VerificacionControl.Estado estado, String observado, String codigo) {
        Integer cantidad = parciales.remove(actual);
        if (cantidad != null) observado += " Comprobaciones previas superadas en este paso: " + cantidad + ".";
        resultado.put(actual, new VerificacionControl(actual.id, estado, observado, codigo, null));
    }

    String codigoError() { return actual.name() + "_ERROR"; }

    EvaluacionControl terminar(Entrega entrega, String sha256, Resultado.Estado estado, String detalle) {
        List<VerificacionControl> pasos = new ArrayList<>();
        for (Paso paso : Paso.values()) {
            VerificacionControl observado = resultado.get(paso);
            Integer cantidad = parciales.get(paso);
            if (observado != null) pasos.add(observado);
            else if (cantidad != null) pasos.add(new VerificacionControl(paso.id, INDETERMINADA,
                "La comprobación quedó incompleta. Casos superados antes de la interrupción: " + cantidad + ".", null, null));
            else pasos.add(new VerificacionControl(paso.id, NO_EJECUTADA, null, null, null));
        }
        return new EvaluacionControl(Resultado.Control.ENVASE.id, VERSION, estado, detalle, inicio,
            TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - reloj), entrega.tipo.name(), sha256, archivos, pasos);
    }
}
