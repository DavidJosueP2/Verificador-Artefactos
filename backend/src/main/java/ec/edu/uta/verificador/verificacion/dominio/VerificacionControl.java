package ec.edu.uta.verificador.verificacion.dominio;

public final class VerificacionControl {
    public enum Estado {
        ACREDITADA, REFUTADA, INDETERMINADA, NO_APLICA, ERROR, NO_EJECUTADA
    }

    public final String id;
    public final Estado estado;
    public final String observado;
    public final String codigo;
    public final String evidencia;

    public VerificacionControl(String id, Estado estado, String observado, String codigo, String evidencia) {
        this.id = id;
        this.estado = estado;
        this.observado = observado;
        this.codigo = codigo;
        this.evidencia = evidencia;
    }
}
