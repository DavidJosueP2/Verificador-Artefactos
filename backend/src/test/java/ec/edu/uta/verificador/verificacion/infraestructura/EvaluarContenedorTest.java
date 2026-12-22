package ec.edu.uta.verificador.verificacion.infraestructura;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import ec.edu.uta.verificador.verificacion.aplicacion.EvaluacionInterrumpida;
import ec.edu.uta.verificador.verificacion.dominio.Entrega;
import ec.edu.uta.verificador.verificacion.dominio.EvaluacionControl;
import ec.edu.uta.verificador.verificacion.dominio.Resultado;
import ec.edu.uta.verificador.verificacion.dominio.VerificacionControl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static ec.edu.uta.verificador.verificacion.dominio.VerificacionControl.Estado.*;
import static org.junit.jupiter.api.Assertions.*;

class EvaluarContenedorTest {
    @TempDir Path temporal;
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void registraOperacionesRealesElInventarioYLaExpansion() throws Exception {
        byte[] contenido = "entrega".getBytes(StandardCharsets.UTF_8);
        Path archivo = crear("producto.zip", contenido);
        Path expansion = temporal.resolve("contenido");
        Path inventario = temporal.resolve("inventario.json");
        EvaluacionControl control = evaluar(archivo, expansion, inventario);
        assertEquals(Resultado.Estado.ACREDITADO, control.estado);
        assertEquals(Integer.valueOf(1), control.archivosInventariados);
        assertTrue(control.verificaciones.stream().allMatch(v -> v.estado == ACREDITADA));
        assertEquals("inventario.json", paso(control, "07").evidencia);
        assertArrayEquals(contenido, Files.readAllBytes(expansion.resolve("app.txt")));
        JsonNode entrada = json.readTree(inventario.toFile()).get(0);
        assertEquals("app.txt", entrada.path("ruta").asText());
        assertEquals(contenido.length, entrada.path("bytes").asLong());
        assertEquals(DiscoEvidencias.sha256(expansion.resolve("app.txt")), entrada.path("sha256").asText());
    }

    @Test
    void warIlegibleRefutaAperturaYOmitePasosDependientes() throws Exception {
        Path archivo = Files.write(temporal.resolve("producto.war"), new byte[]{1, 2, 3});
        Path inventario = temporal.resolve("inventario.json");
        EvaluacionControl control = evaluar(archivo, null, inventario);
        assertEquals(Resultado.Estado.REFUTADO, control.estado);
        assertEquals(NO_APLICA, paso(control, "01").estado);
        assertEquals(REFUTADA, paso(control, "02").estado);
        assertEquals("ZIP_INVALIDO", paso(control, "02").codigo);
        assertEquals(NO_EJECUTADA, paso(control, "07").estado);
        assertFalse(Files.exists(inventario));
    }

    @Test
    void contenidoAlteradoRefutaCrcSinDarPorCalculadoElDigest() throws Exception {
        Path archivo = crear("producto.jar", new byte[]{20, 40, 60, 80});
        byte[] zip = Files.readAllBytes(archivo);
        // El ZIP de prueba usa STORE y tiene una sola entrada sin campos extra.
        zip[30 + "app.txt".length()] ^= 1;
        Files.write(archivo, zip);
        EvaluacionControl control = evaluar(archivo, null, temporal.resolve("inventario.json"));
        assertEquals(Resultado.Estado.REFUTADO, control.estado);
        assertEquals(REFUTADA, paso(control, "06").estado);
        assertEquals("TAMANO_O_CRC", paso(control, "06").codigo);
        assertEquals(NO_EJECUTADA, paso(control, "07").estado);
        assertEquals(NO_EJECUTADA, paso(control, "08").estado);
    }

    @Test
    void errorDeEscrituraConservaLasComprobacionesPreviasYOmiteRutasDelServidor() throws Exception {
        Path archivo = crear("producto.jar", new byte[]{1});
        Path destino = Files.createDirectory(temporal.resolve("ruta-tecnica"));
        EvaluacionInterrumpida error = assertThrows(EvaluacionInterrumpida.class, () -> evaluar(archivo, null, destino));
        EvaluacionControl control = error.evaluaciones().get(0);
        assertEquals(Resultado.Estado.ERROR, control.estado);
        assertEquals(ACREDITADA, paso(control, "07").estado);
        assertEquals(ERROR, paso(control, "08").estado);
        assertEquals("GUARDAR_ERROR", paso(control, "08").codigo);
        assertFalse(paso(control, "08").observado.contains(destino.toString()));
    }

    @Test
    void perdidaDelArchivoDespuesDeSuHuellaEsErrorTecnicoDeApertura() throws Exception {
        Path archivo = crear("producto.jar", new byte[]{1});
        String huella = DiscoEvidencias.sha256(archivo);
        Files.delete(archivo);
        Entrega entrega = new Entrega(UUID.randomUUID(), "producto.jar");
        EvaluacionInterrumpida error = assertThrows(EvaluacionInterrumpida.class, () ->
            EvaluarContenedor.evaluar(entrega, huella, archivo, null, temporal.resolve("inventario.json"), json));
        EvaluacionControl control = error.evaluaciones().get(0);
        assertEquals(Resultado.Estado.ERROR, control.estado);
        assertEquals("ABRIR_ERROR", paso(control, "02").codigo);
        assertEquals(NO_EJECUTADA, paso(control, "05").estado);
        assertEquals(huella, control.sha256Artefacto);
    }

    @Test
    void noSeInventaUnaEvaluacionParaUnFormatoRechazadoEnRecepcion() {
        assertThrows(IllegalArgumentException.class, () -> new Entrega(UUID.randomUUID(), "producto.tar"));
    }

    @Test
    void distingueContenedorVacioDeContenedorIlegible() throws Exception {
        Path archivo = temporal.resolve("sin-archivos.zip");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(archivo))) { }
        EvaluacionControl control = evaluar(archivo, null, temporal.resolve("inventario.json"));
        assertEquals(ACREDITADA, paso(control, "02").estado);
        assertEquals(REFUTADA, paso(control, "08").estado);
        assertEquals("SIN_ARCHIVOS", paso(control, "08").codigo);
        assertNull(control.archivosInventariados);
    }

    private EvaluacionControl evaluar(Path archivo, Path expansion, Path inventario) throws IOException {
        return EvaluarContenedor.evaluar(new Entrega(UUID.randomUUID(), archivo.getFileName().toString()),
            DiscoEvidencias.sha256(archivo), archivo, expansion, inventario, json);
    }

    private Path crear(String nombre, byte[] datos) throws IOException {
        Path archivo = temporal.resolve(nombre);
        CRC32 crc = new CRC32();
        crc.update(datos);
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(archivo))) {
            ZipEntry entrada = new ZipEntry("app.txt");
            entrada.setMethod(ZipEntry.STORED);
            entrada.setSize(datos.length);
            entrada.setCrc(crc.getValue());
            zip.putNextEntry(entrada);
            zip.write(datos);
            zip.closeEntry();
        }
        return archivo;
    }

    private static VerificacionControl paso(EvaluacionControl control, String id) {
        return control.verificaciones.stream().filter(v -> v.id.equals("LOCAL-01." + id)).findFirst()
            .orElseThrow(AssertionError::new);
    }
}
