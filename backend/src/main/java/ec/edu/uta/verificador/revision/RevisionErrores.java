package ec.edu.uta.verificador.revision;

import java.util.Collections;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

@RestControllerAdvice
class RevisionErrores {

    @ExceptionHandler(RevisionException.class)
    ResponseEntity<Map<String, String>> revision(RevisionException error) {
        return respuesta(error.getEstado(), error.getMessage());
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<Map<String, String>> limite() {
        return respuesta(HttpStatus.PAYLOAD_TOO_LARGE, "El WAR supera el tamaño máximo permitido.");
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    ResponseEntity<Map<String, String>> sinArchivo() {
        return respuesta(HttpStatus.BAD_REQUEST, "Adjunta el archivo WAR para iniciar la revisión.");
    }

    private static ResponseEntity<Map<String, String>> respuesta(HttpStatus estado, String mensaje) {
        return ResponseEntity.status(estado).body(Collections.singletonMap("mensaje", mensaje));
    }
}
