package ec.edu.uta.verificador.github.interfaces;

import ec.edu.uta.verificador.github.aplicacion.ConstruirEnServidor;
import ec.edu.uta.verificador.github.aplicacion.FirmaDeConstruccion;
import ec.edu.uta.verificador.github.dominio.Construccion;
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
import java.util.*;

@RestController
@RequestMapping("/api/constructor")
class ConstructorController {
    private final ConstruirEnServidor servicio;
    private final byte[] secreto;

    ConstructorController(ConstruirEnServidor servicio, @Value("${verificador.constructor.token:}") String secreto) {
        this.servicio = servicio;
        this.secreto = resumen(secreto);
    }

    @PostMapping("/reclamar")
    ResponseEntity<Map<String, Object>> reclamar(@RequestHeader(value = "Authorization", required = false) String token) {
        autorizar(token);
        Optional<Construccion> disponible = servicio.reclamar();
        if (!disponible.isPresent()) return ResponseEntity.noContent().build();
        Construccion c = disponible.get();
        Map<String, Object> trabajo = new LinkedHashMap<>();
        trabajo.put("id", c.id);
        trabajo.put("reclamo", c.reclamo);
        trabajo.put("comando", c.comando);
        trabajo.put("salidas", c.salidas);
        if (servicio.springAngular(c)) trabajo.put("perfil", "spring-angular");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(trabajo);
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
            @RequestPart(value = "sbomWorkspace", required = false) MultipartFile sbomWorkspace,
            @RequestParam(value = "bitacora", required = false) String bitacora) throws IOException {
        autorizar(token);
        if (sbomWorkspace != null && (entrega == null || sbomWorkspace.isEmpty()
                || sbomWorkspace.getSize() > FirmaDeConstruccion.LIMITE_SBOM)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tamaño o contexto inválido para el SBOM del workspace.");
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
            servicio.resultado(id, reclamo, in, huella, bitacora, sbomWorkspace == null ? null : sbomWorkspace.getBytes());
        }
        return ResponseEntity.noContent().build();
    }

    @ExceptionHandler(FileNotFoundException.class)
    ResponseEntity<Void> inexistente() {
        return ResponseEntity.notFound().build();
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
