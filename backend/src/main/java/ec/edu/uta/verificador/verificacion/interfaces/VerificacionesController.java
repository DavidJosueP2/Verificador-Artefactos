package ec.edu.uta.verificador.verificacion.interfaces;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import ec.edu.uta.verificador.github.aplicacion.RepositorioGithub;
import ec.edu.uta.verificador.github.aplicacion.ConstruirEnServidor;
import ec.edu.uta.verificador.github.aplicacion.GithubRemoto;
import ec.edu.uta.verificador.cuentas.dominio.Cuenta;
import ec.edu.uta.verificador.cuentas.interfaces.SesionCuenta;
import ec.edu.uta.verificador.verificacion.aplicacion.ArchivosRevision;
import ec.edu.uta.verificador.verificacion.aplicacion.ContratoConstruccion;
import ec.edu.uta.verificador.verificacion.aplicacion.NombreDescarga;
import ec.edu.uta.verificador.verificacion.aplicacion.RevisarEntrega;
import ec.edu.uta.verificador.verificacion.aplicacion.VistaRevision;
import ec.edu.uta.verificador.verificacion.dominio.Entrega;
import ec.edu.uta.verificador.verificacion.dominio.Estado;
import ec.edu.uta.verificador.verificacion.dominio.Informe;
import ec.edu.uta.verificador.verificacion.dominio.Resultado;
import ec.edu.uta.verificador.verificacion.dominio.RegistroConstruccion;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StreamUtils;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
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
    private final ObjectMapper json;
    private final EspecificacionesControles especificaciones;
    private final LectorInventario inventarios;
    private static final String INVENTARIO = "inventario.json";

    VerificacionesController(RevisarEntrega servicio, ArchivosRevision archivos, ObjectMapper json,
                             RepositorioGithub github, ConstruirEnServidor constructor, GithubRemoto cuentas,
                             EspecificacionesControles especificaciones, LectorInventario inventarios) throws IOException {
        this.servicio = servicio;
        this.archivos = archivos;
        this.github = github;
        this.constructor = constructor;
        this.cuentas = cuentas;
        this.json = json;
        this.especificaciones = especificaciones;
        this.inventarios = inventarios;
        try (InputStream entrada = new ClassPathResource("slsa/catalogo.json").getInputStream()) {
            ObjectNode contenido = (ObjectNode) json.readTree(entrada);
            contenido.set("fichas", json.valueToTree(especificaciones.ids()));
            this.catalogo = contenido;
        }
    }

    @GetMapping(ContratoConstruccion.RUTA)
    ResponseEntity<byte[]> contratoConstruccion() throws IOException {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON)
            .cacheControl(CacheControl.noCache()).body(ContratoConstruccion.documento());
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
    ResponseEntity<EstadoRevision> estado(@PathVariable UUID id, HttpServletRequest solicitud) {
        exigirAcceso(id, solicitud);
        VistaRevision revision = servicio.consultar(id).orElseThrow(VerificacionesController::noDisponible);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(conNombres(revision));
    }

    public static final class EstadoRevision {
        @JsonUnwrapped
        public final VistaRevision revision;
        public final Map<String, String> nombresDescarga = new LinkedHashMap<>();
        public final Map<String, String> nombresVisibles = new LinkedHashMap<>();

        EstadoRevision(VistaRevision revision, NombreDescarga nombre, JsonNode informe) {
            this.revision = revision;
            agregar(revision.archivo, nombre);
            informe.path("evidencias").fieldNames().forEachRemaining(archivo -> agregar(archivo, nombre));
        }

        private void agregar(String archivo, NombreDescarga nombre) {
            nombresDescarga.put(archivo, nombre.archivo(archivo));
            nombresVisibles.put(archivo, nombre.visible(archivo));
        }
    }

    private NombreDescarga nombre(UUID id) {
        return github.nombreDeEntrega(id).orElseGet(() -> new NombreDescarga(null, null, id));
    }

    private EstadoRevision conNombres(VistaRevision revision) {
        return new EstadoRevision(revision, nombre(revision.id), json.valueToTree(revision.informe));
    }

    @GetMapping("/{id}/controles/{control}")
    ResponseEntity<Map<String, Object>> detalleControl(@PathVariable UUID id, @PathVariable String control,
                                                       HttpServletRequest solicitud) {
        VistaRevision revision = revisionAutorizada(id, solicitud);
        JsonNode evaluacion = revision.evaluacion(control);
        JsonNode informe = json.valueToTree(revision.informe);
        String version = evaluacion == null ? null : evaluacion.path("version").asText(null);
        if (version == null && Resultado.Control.RESOLUCION.id.equals(control)) {
            version = Informe.obligatorios(informe.path("perfil").asText()).contains(Resultado.Control.DEPENDENCIAS)
                ? "1.1.0" : "1.0.0";
        }
        JsonNode ficha = especificaciones.obtener(control, version);
        JsonNode resultado = resultado(informe, control);
        if (ficha == null || (evaluacion == null && resultado == null)) throw noDisponible();

        Map<String, Object> detalle = new LinkedHashMap<>();
        detalle.put("idRevision", id);
        detalle.put("archivo", revision.archivo);
        detalle.put("bytes", revision.bytes);
        detalle.put("estadoRevision", revision.estado);
        detalle.put("finalizacionRevision", revision.actualizadaEn);
        detalle.put("perfil", informe.path("perfil").asText(null));
        detalle.put("sha256", informe.path("sha256").asText(
            evaluacion == null ? null : evaluacion.path("sha256Artefacto").asText(null)));
        detalle.put("especificacion", ficha);
        detalle.put("resultado", resultado);
        detalle.put("evaluacion", evaluacion);
        Map<String, String> evidencias = new LinkedHashMap<>();
        for (JsonNode nombre : ficha.path("evidencias")) {
            String archivo = nombre.asText();
            String huella = informe.path("evidencias").path(archivo).asText();
            if (huella.matches("[a-f0-9]{64}") && Files.isRegularFile(archivos.evidencia(id, archivo), LinkOption.NOFOLLOW_LINKS)) {
                evidencias.put(archivo, huella);
            }
        }
        detalle.put("evidencias", evidencias);
        EstadoRevision nombres = conNombres(revision);
        detalle.put("nombresDescarga", nombres.nombresDescarga);
        detalle.put("nombresVisibles", nombres.nombresVisibles);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(detalle);
    }

    @GetMapping("/{id}/controles/{control}/inventario")
    ResponseEntity<LectorInventario.Pagina> inventario(@PathVariable UUID id, @PathVariable String control,
            @RequestParam(defaultValue = "1") int pagina, @RequestParam(defaultValue = "25") int tamano,
            @RequestParam(defaultValue = "") String buscar, HttpServletRequest solicitud) {
        VistaRevision revision = revisionAutorizada(id, solicitud);
        if (pagina < 1 || pagina > 10000 || tamano < 1 || tamano > 100 || buscar.length() > 120) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Revisa los parámetros del inventario.");
        }
        if (huellaInventario(json.valueToTree(revision.informe), control) == null) throw noDisponible();
        Path ruta = archivos.evidencia(id, INVENTARIO);
        if (!Files.isRegularFile(ruta, LinkOption.NOFOLLOW_LINKS)) throw noDisponible();
        try {
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(inventarios.leer(ruta, pagina, tamano, buscar));
        } catch (IOException error) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El inventario almacenado no se puede leer.");
        }
    }

    private VistaRevision revisionAutorizada(UUID id, HttpServletRequest solicitud) {
        if (!SesionCuenta.actual(solicitud).isPresent()) throw noDisponible();
        exigirAcceso(id, solicitud);
        return servicio.consultar(id).orElseThrow(VerificacionesController::noDisponible);
    }

    private static JsonNode resultado(JsonNode informe, String control) {
        for (JsonNode r : informe.path("controles")) {
            if (control.equals(r.path("id").asText())) return r;
        }
        return null;
    }

    private static String huellaInventario(JsonNode informe, String control) {
        if (!Resultado.Control.ENVASE.id.equals(control) || resultado(informe, control) == null) return null;
        String huella = informe.path("evidencias").path(INVENTARIO).asText();
        return huella.matches("[a-f0-9]{64}") ? huella : null;
    }

    private static ResponseStatusException noDisponible() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "El expediente no está disponible.");
    }

    @GetMapping("/{id}/evidencias/{nombre:.+}")
    ResponseEntity<Resource> evidencia(@PathVariable UUID id, @PathVariable String nombre, HttpServletRequest solicitud) {
        boolean indice = "publicacion.json".equals(nombre);
        exigirAcceso(id, solicitud, indice || "autorizacion.json".equals(nombre) || RegistroConstruccion.ARCHIVO.equals(nombre));
        if (!Arrays.asList("sbom.cdx.json", "sbom.workspace.cdx.json", "firma.constructor.sig", "clave-constructor.pem",
                "autorizacion.json", "inventario.json", "evaluacion-opa.json", "procedencia.json", RegistroConstruccion.ARCHIVO,
                           "firma.sigstore.json", "perfil.json", "publicacion.json", ContratoConstruccion.ARCHIVO, "verificacion.rego").contains(nombre)) {
            return ResponseEntity.notFound().build();
        }
        VistaRevision revision = servicio.consultar(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        Path ruta = archivos.evidencia(id, nombre);
        if (!Files.isRegularFile(ruta, LinkOption.NOFOLLOW_LINKS)) throw noDisponible();
        String huella = revision.informe == null ? ""
            : json.valueToTree(revision.informe).path("evidencias").path(nombre).asText();
        if ("procedencia.json".equals(nombre)) {
            java.util.Optional<String> publicada;
            try {
                publicada = servicio.huellaPublicada(id);
            } catch (org.springframework.dao.DataAccessException error) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "No se pudo consultar la publicación.");
            }
            if (publicada.isPresent()) {
                exigirAcceso(id, solicitud, true);
                if (!huella.isEmpty() && !huella.equals(publicada.get())) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "La evidencia difiere de la publicación.");
                }
                huella = publicada.get();
            }
        }
        if (!huella.matches("[a-f0-9]{64}")) throw noDisponible();
        Resource recurso;
        if (indice || ContratoConstruccion.ARCHIVO.equals(nombre) || "procedencia.json".equals(nombre) || "autorizacion.json".equals(nombre) || RegistroConstruccion.ARCHIVO.equals(nombre)) {
            try {
                recurso = new ByteArrayResource(archivos.leerConstancia(id, nombre, huella));
            } catch (NoSuchFileException error) {
                throw noDisponible();
            } catch (ArchivosRevision.HuellaDistinta error) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "La evidencia difiere del informe.");
            } catch (IOException error) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "No se pudo leer la evidencia.");
            }
        } else {
            recurso = new FileSystemResource(ruta);
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .contentType(MediaType.APPLICATION_OCTET_STREAM)
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(nombre(id).archivo(nombre)).build().toString())
            .header("X-Content-Type-Options", "nosniff")
            .body(recurso);
    }

    @GetMapping("/{id}/artefacto")
    void artefacto(@PathVariable UUID id, HttpServletRequest solicitud, HttpServletResponse respuesta) throws IOException {
        exigirAcceso(id, solicitud, true);
        VistaRevision revision = servicio.consultar(id).orElseThrow(VerificacionesController::noDisponible);
        String huella = json.valueToTree(revision.informe).path("sha256").asText();
        if (revision.estado != Estado.COMPLETADA || !huella.matches("[a-f0-9]{64}")) throw noDisponible();
        Entrega entrega = new Entrega(id, revision.archivo);

        InputStream producto;
        try {
            producto = archivos.abrirProductoVerificado(entrega, revision.bytes, huella);
        } catch (NoSuchFileException error) {
            throw noDisponible();
        } catch (IOException | IllegalArgumentException error) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "No se pudo comprobar el artefacto contra el informe.");
        }
        try (InputStream datos = producto) {
            respuesta.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
            respuesta.setContentLengthLong(revision.bytes);
            respuesta.setHeader(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(nombre(id).archivo(entrega.nombre)).build().toString());
            respuesta.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
            respuesta.setHeader("X-Content-Type-Options", "nosniff");
            StreamUtils.copy(datos, respuesta.getOutputStream());
        }
    }

    private void exigirAcceso(UUID id, HttpServletRequest solicitud) {
        exigirAcceso(id, solicitud, false);
    }

    private void exigirAcceso(UUID id, HttpServletRequest solicitud, boolean exigirPropietario) {
        Cuenta usuario = SesionCuenta.actual(solicitud).orElse(null);
        if (exigirPropietario && usuario == null) throw noDisponible();
        java.util.Optional<Long> propietario = servicio.propietario(id);
        if (propietario.isPresent()) {
            if (usuario == null || usuario.id != propietario.get()) throw noDisponible();
            return;
        }
        java.util.Optional<Long> propietarioGithub = constructor.propietario(id);
        if (!propietarioGithub.isPresent()) propietarioGithub = github.usuarioDeEntrega(id);
        if (propietarioGithub.isPresent() ? usuario == null || !propietarioGithub.get().equals(usuario.github)
                : exigirPropietario || cuentas.habilitado()) {
            throw noDisponible();
        }
    }
}
