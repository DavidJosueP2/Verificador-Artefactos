package ec.edu.uta.verificador.github.interfaces;

import ec.edu.uta.verificador.github.aplicacion.ConstruirEnServidor;
import ec.edu.uta.verificador.github.aplicacion.FirmaDeConstruccion;
import ec.edu.uta.verificador.github.dominio.Construccion;
import ec.edu.uta.verificador.verificacion.dominio.RegistroConstruccion;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import ec.edu.uta.verificador.entornos.CatalogoEntornos;
import ec.edu.uta.verificador.autorizaciones.PoliticasFirma;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;

@RestController
@RequestMapping("/api/constructor")
class ConstructorController {
    private final PoliticasFirma politicas;
    private final CatalogoEntornos catalogo;
    private final ConstruirEnServidor servicio;
    private final byte[] secreto;

    ConstructorController(ConstruirEnServidor servicio, PoliticasFirma politicas, CatalogoEntornos catalogo, @Value("${verificador.constructor.token:}") String secreto) {
        this.catalogo = catalogo;
        this.servicio = servicio;
        this.politicas = politicas;
        this.secreto = resumen(secreto);
    }

    @GetMapping("/entornos")
    ResponseEntity<List<Map<String,Object>>> entornos(@RequestHeader(value="Authorization",required=false) String token) {
        autorizar(token);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(catalogo.plan());
    }

    @PostMapping("/entornos/{id}")
    ResponseEntity<Void> informarEntorno(@RequestHeader(value="Authorization",required=false) String token,
                                        @PathVariable String id, @RequestBody CatalogoEntornos.Informe informe) {
        autorizar(token);
        catalogo.informar(id,informe);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/reclamar")
    ResponseEntity<Map<String, Object>> reclamar(@RequestHeader(value = "Authorization", required = false) String token,
            @RequestParam(required=false) String imagenNpm, @RequestParam(required=false) String imagenJava) {
        autorizar(token);
        politicas.informarImagenes(imagenNpm, imagenJava);
        Optional<Construccion> disponible = servicio.reclamar();
        if (!disponible.isPresent()) return ResponseEntity.noContent().build();
        Construccion c = disponible.get();
        Map<String, Object> trabajo = new LinkedHashMap<>();
        trabajo.put("id", c.id);
        trabajo.put("proyecto", c.proyecto);
        trabajo.put("reclamo", c.reclamo);
        trabajo.put("comando", c.comando);
        trabajo.put("salidas", c.salidas);
        JsonNode componentes = catalogo.componentes(c.id);
        if (componentes!=null) trabajo.put("componentes",componentes);
        String entorno = catalogo.delTrabajo(c.id);
        if (entorno != null) {
            trabajo.put("entorno", entorno);
            trabajo.put("perfil", entorno.startsWith("node") ? "npm" : "spring-angular");
        }
        try {
            JsonNode regla = politicas.aplicar(c, true);
            if (regla != null) {
                trabajo.put("perfil", regla.get("perfil").asText());
                if (regla.has("huellas")) trabajo.put("huellas",regla.get("huellas"));
                trabajo.put("imagenAutorizada", regla.get("imagen").asText());
                trabajo.put("autorizacion", regla.get("huella").asText());
            }
        } catch (IOException | RuntimeException e) {
            org.slf4j.LoggerFactory.getLogger(getClass()).warn("Autorización no disponible para {}", c.id, e);
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(trabajo);
    }

    @PostMapping("/{id}/progreso")
    ResponseEntity<Void> progreso(@PathVariable UUID id, @RequestHeader("X-Reclamo") UUID reclamo,
            @RequestHeader(value = "Authorization", required = false) String token,
            @RequestParam Construccion.Etapa etapa, @RequestParam(required = false) String bitacora) throws IOException {
        autorizar(token);
        servicio.avanzar(id, reclamo, etapa, bitacora);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/fuente")
    ResponseEntity<StreamingResponseBody> fuente(@PathVariable UUID id, @RequestHeader("X-Reclamo") UUID reclamo,
            @RequestHeader(value = "Authorization", required = false) String token) throws IOException {
        autorizar(token);
        Path temporal = servicio.fuente(id, reclamo);
        long bytes = Files.size(temporal);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_OCTET_STREAM)
            .contentLength(bytes).body(salida -> {
                try { Files.copy(temporal, salida); }
                finally { Files.deleteIfExists(temporal); }
            });
    }

    @PostMapping(path="/{id}/resultado", consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<Void> resultado(@PathVariable UUID id, @RequestHeader("X-Reclamo") UUID reclamo,
            @RequestHeader(value = "Authorization", required = false) String token,
            @RequestPart(value = "entrega", required = false) MultipartFile entrega,
            @RequestPart(value = "ejecucion", required = false) MultipartFile ejecucion,
            @RequestPart(value = "sbomWorkspace", required = false) MultipartFile sbomWorkspace,
            @RequestParam(value = "imagen", required = false) String imagen,
            @RequestParam(value = "autorizacion", required = false) String autorizacion,
            @RequestParam(value = "trabajo", required = false) UUID trabajo,
            @RequestParam(value = "sha256Fuente", required = false) String fuente,
            @RequestParam(value = "sha256Producto", required = false) String producto,
            @RequestParam(value = "sha256Salidas", required = false) String salidas,
            @RequestParam(value = "sha256SbomWorkspace", required = false) String sha256SbomWorkspace,
            @RequestParam(value = "momentoSbom", required = false) String momentoSbom,
            @RequestParam(value = "bitacora", required = false) String bitacora) throws IOException {
        autorizar(token);
        if (sbomWorkspace != null && (entrega == null || sbomWorkspace.isEmpty()
                || sbomWorkspace.getSize() > FirmaDeConstruccion.LIMITE_SBOM)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tamaño o contexto inválido para el SBOM del workspace.");
        }
        RegistroConstruccion.Recibo recibo = null;
        if (trabajo != null) {
            if (entrega == null || !digestValido(fuente) || !digestValido(producto) || !digestValido(salidas)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Recibo de construcción incompleto.");
            }
            recibo = new RegistroConstruccion.Recibo();
            recibo.trabajo = trabajo;
            recibo.imagen = imagen;
            recibo.autorizacion = autorizacion;
            recibo.sha256Fuente = fuente;
            recibo.sha256Producto = producto;
            recibo.sha256Salidas = salidas;
            if (sha256SbomWorkspace != null && !digestValido(sha256SbomWorkspace)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Huella del SBOM del worker inválida.");
            }
            if (momentoSbom != null && !"antes-del-comando".equals(momentoSbom)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Momento del SBOM inválido.");
            }
            recibo.sha256SbomWorkspace = sha256SbomWorkspace;
            recibo.momentoSbom = momentoSbom;
            if (ejecucion != null) {
                if (ejecucion.getSize() > 1024 * 1024) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Registro de ejecución demasiado grande.");
                }
                try {
                    recibo.ejecucion = new com.fasterxml.jackson.databind.ObjectMapper()
                        .readerFor(RegistroConstruccion.Modulo[].class)
                        .with(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                        .with(com.fasterxml.jackson.core.JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                        .readValue(ejecucion.getBytes());
                    validarEjecucion(recibo.ejecucion);
                } catch (IOException | IllegalArgumentException error) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Registro de ejecución inválido.");
                }
            }
        }
        String huella = null;
        if (entrega != null) {
            try (InputStream in = entrega.getInputStream()) {
                MessageDigest digest = sha256();
                byte[] buffer = new byte[65536];
                int n;
                while ((n = in.read(buffer)) != -1) digest.update(buffer, 0, n);
                StringBuilder hex = new StringBuilder();
                for (byte b : digest.digest()) hex.append(String.format("%02x", b & 255));
                huella = hex.toString();
            }
        }
        try (InputStream in = entrega == null ? null : entrega.getInputStream()) {
            servicio.resultado(id, reclamo, in, huella, bitacora, sbomWorkspace == null ? null : sbomWorkspace.getBytes(), recibo);
        }
        return ResponseEntity.noContent().build();
    }

    private static void validarEjecucion(RegistroConstruccion.Modulo[] modulos) {
        if (modulos == null || modulos.length < 1 || modulos.length > 12) throw new IllegalArgumentException();
        for (RegistroConstruccion.Modulo modulo : modulos) {
            if (modulo == null || modulo.directorio == null || modulo.directorio.length() > 1600
                    || modulo.directorio.chars().anyMatch(Character::isISOControl)
                    || modulo.imagen == null || !modulo.imagen.matches("sha256:[a-f0-9]{64}")
                    || !"none".equals(modulo.red) || !digestValido(modulo.sha256Comando)
                    || !digestValido(modulo.sha256Salidas) || modulo.parcial == null
                    || modulo.gestores == null || modulo.recursos == null
                    || (modulo.plan != null && !digestValido(modulo.plan))) {
                throw new IllegalArgumentException();
            }
            for (String gestor : modulo.gestores) {
                if (!Arrays.asList("npm", "maven", "gradle").contains(gestor)) throw new IllegalArgumentException();
            }
            for (RegistroConstruccion.Recurso recurso : modulo.recursos) {
                if (recurso == null || !recurso.identificable()) throw new IllegalArgumentException();
            }
        }
    }

    @ExceptionHandler(FileNotFoundException.class)
    ResponseEntity<Void> inexistente() {
        return ResponseEntity.notFound().build();
    }

    private static boolean digestValido(String valor) {
        return valor != null && valor.matches("[a-f0-9]{64}");
    }

    private void autorizar(String token) {
        if (secreto == null) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Constructor sin configurar.");
        byte[] recibido = token != null && token.startsWith("Bearer ") ? resumen(token.substring(7)) : null;
        if (recibido == null || !MessageDigest.isEqual(secreto, recibido))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
    }

    private static byte[] resumen(String secreto) {
        return secreto.length() >= 32 && secreto.length() <= 512 ? sha256().digest(secreto.getBytes(StandardCharsets.UTF_8)) : null;
    }

    private static MessageDigest sha256() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
