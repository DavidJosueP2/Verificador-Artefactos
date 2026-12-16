package ec.edu.uta.verificador.revision;

import org.springframework.http.HttpStatus;

final class RevisionException extends RuntimeException {

    private final HttpStatus estado;

    RevisionException(HttpStatus estado, String mensaje) {
        super(mensaje);
        this.estado = estado;
    }

    RevisionException(HttpStatus estado, String mensaje, Throwable causa) {
        super(mensaje, causa);
        this.estado = estado;
    }

    HttpStatus getEstado() {
        return estado;
    }
}
