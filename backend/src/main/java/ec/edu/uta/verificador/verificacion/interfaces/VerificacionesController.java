package ec.edu.uta.verificador.verificacion.interfaces;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import ec.edu.uta.verificador.verificacion.aplicacion.ArchivosRevision;
import ec.edu.uta.verificador.verificacion.aplicacion.RevisarEntrega;
import ec.edu.uta.verificador.verificacion.aplicacion.VistaRevision;
import ec.edu.uta.verificador.verificacion.dominio.Entrega;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/verificaciones")
class VerificacionesController {
    private final RevisarEntrega servicio;
    private final ArchivosRevision archivos;
    private final JsonNode catalogo;

    VerificacionesController(RevisarEntrega servicio, ArchivosRevision archivos, ObjectMapper json) throws IOException {
        this.servicio = servicio;
        this.archivos = archivos;
        try (InputStream entrada = new ClassPathResource("slsa/catalogo.json").getInputStream()) {
            this.catalogo = json.readTree(entrada);
        }
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<Map<String, UUID>> iniciar(@RequestPart("archivo") MultipartFile archivo,
                @RequestPart(value = "procedencia", required = false) MultipartFile procedencia,
                @RequestPart(value = "firma", required = false) MultipartFile firma) throws IOException {
        try (InputStream datos = archivo.getInputStream();
             InputStream declaracion = procedencia == null ? null : procedencia.getInputStream();
             InputStream bundle = firma == null ? null : firma.getInputStream()) {
            Entrega entrega = servicio.recibir(archivo.getOriginalFilename(), datos, declaracion, bundle);
            return ResponseEntity.accepted().cacheControl(CacheControl.noStore()).body(Collections.singletonMap("id", entrega.id));
        } catch (IllegalArgumentException error) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, error.getMessage(), error);
        }
    }

    @GetMapping("/catalogo")
    JsonNode catalogo() {
        return catalogo;
    }

    @GetMapping("/{id}")
    ResponseEntity<VistaRevision> estado(@PathVariable UUID id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(
            servicio.consultar(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND)));
    }

    @GetMapping("/{id}/evidencias/{nombre:.+}")
    ResponseEntity<Resource> evidencia(@PathVariable UUID id, @PathVariable String nombre) {
        if (!Arrays.asList("sbom.cdx.json", "inventario.json", "evaluacion-opa.json", "procedencia.json",
                           "firma.sigstore.json", "perfil.json", "verificacion.rego").contains(nombre)) {
            return ResponseEntity.notFound().build();
        }
        VistaRevision revision = servicio.consultar(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        Path ruta = archivos.evidencia(id, nombre);
        if (revision.informe == null || !Files.isRegularFile(ruta)) return ResponseEntity.notFound().build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .contentType(MediaType.APPLICATION_OCTET_STREAM)
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + nombre + "\"")
            .header("X-Content-Type-Options", "nosniff")
            .body(new FileSystemResource(ruta));
    }
}
