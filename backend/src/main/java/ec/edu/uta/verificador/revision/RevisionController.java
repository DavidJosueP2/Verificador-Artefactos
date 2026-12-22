package ec.edu.uta.verificador.revision;

import ec.edu.uta.verificador.github.aplicacion.GithubRemoto;
import java.net.URI;
import java.util.Collections;
import java.util.Map;
import java.util.UUID;

import org.springframework.boot.autoconfigure.web.servlet.MultipartProperties;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/revisiones")
class RevisionController {

    private final RevisionService revisiones;
    private final MultipartProperties multipart;
    private final GithubRemoto cuentas;

    RevisionController(RevisionService revisiones, MultipartProperties multipart, GithubRemoto cuentas) {
        this.revisiones = revisiones;
        this.multipart = multipart;
        this.cuentas = cuentas;
    }

    @GetMapping("/configuracion")
    Map<String, Long> configuracion() {
        return Collections.singletonMap("maximoBytes", multipart.getMaxFileSize().toBytes());
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<Revision> iniciar(@RequestParam("archivo") MultipartFile archivo) {
        exigirModoLocal();
        Revision revision = revisiones.iniciar(archivo);
        URI ubicacion = ServletUriComponentsBuilder.fromCurrentRequestUri()
            .pathSegment(revision.getId().toString()).build().toUri();
        return ResponseEntity.accepted().location(ubicacion).cacheControl(CacheControl.noStore()).body(revision);
    }

    @GetMapping("/{id}")
    ResponseEntity<Revision> consultar(@PathVariable UUID id) {
        exigirModoLocal();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(revisiones.consultar(id));
    }

    private void exigirModoLocal() {
        if (cuentas.habilitado()) throw new RevisionException(org.springframework.http.HttpStatus.GONE,
            "Usa Verificaciones para que el expediente quede asociado a tu cuenta.");
    }
}
