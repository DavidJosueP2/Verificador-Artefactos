package ec.edu.uta.verificador.verificacion.interfaces;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import ec.edu.uta.verificador.github.aplicacion.RepositorioGithub;
import ec.edu.uta.verificador.github.aplicacion.ConstruirEnServidor;
import ec.edu.uta.verificador.github.aplicacion.GithubRemoto;
import ec.edu.uta.verificador.cuentas.dominio.Cuenta;
import ec.edu.uta.verificador.cuentas.interfaces.SesionCuenta;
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
import javax.servlet.http.HttpServletRequest;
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
    private final RepositorioGithub github;
    private final ConstruirEnServidor constructor;
    private final GithubRemoto cuentas;

    VerificacionesController(RevisarEntrega servicio, ArchivosRevision archivos, ObjectMapper json,
                             RepositorioGithub github, ConstruirEnServidor constructor, GithubRemoto cuentas) throws IOException {
        this.servicio = servicio;
        this.archivos = archivos;
        this.github = github;
        this.constructor = constructor;
        this.cuentas = cuentas;
        try (InputStream entrada = new ClassPathResource("slsa/catalogo.json").getInputStream()) {
            this.catalogo = json.readTree(entrada);
        }
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<Map<String, UUID>> iniciar(@RequestPart("archivo") MultipartFile archivo,
                @RequestPart(value = "procedencia", required = false) MultipartFile procedencia,
                @RequestPart(value = "firma", required = false) MultipartFile firma, HttpServletRequest solicitud) throws IOException {
        Cuenta usuario = SesionCuenta.actual(solicitud)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Inicia sesión para enviar una entrega."));
        if (!"1".equals(solicitud.getHeader("X-Verificador-Operacion"))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        try (InputStream datos = archivo.getInputStream();
             InputStream declaracion = procedencia == null ? null : procedencia.getInputStream();
             InputStream bundle = firma == null ? null : firma.getInputStream()) {
            Entrega entrega = servicio.recibir(archivo.getOriginalFilename(), datos, declaracion, bundle, usuario.id);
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
    ResponseEntity<VistaRevision> estado(@PathVariable UUID id, HttpServletRequest solicitud) {
        exigirAcceso(id, solicitud);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(
            servicio.consultar(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND)));
    }

    @GetMapping("/{id}/evidencias/{nombre:.+}")
    ResponseEntity<Resource> evidencia(@PathVariable UUID id, @PathVariable String nombre, HttpServletRequest solicitud) {
        exigirAcceso(id, solicitud);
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

    private void exigirAcceso(UUID id, HttpServletRequest solicitud) {
        Cuenta usuario = SesionCuenta.actual(solicitud).orElse(null);
        java.util.Optional<Long> propietario = servicio.propietario(id);
        if (propietario.isPresent()) {
            if (usuario == null || usuario.id != propietario.get()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            return;
        }
        java.util.Optional<Long> propietarioGithub = constructor.propietario(id);
        if (!propietarioGithub.isPresent()) propietarioGithub = github.usuarioDeEntrega(id);
        if (propietarioGithub.isPresent() ? usuario == null || !propietarioGithub.get().equals(usuario.github) : cuentas.habilitado()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }
}
