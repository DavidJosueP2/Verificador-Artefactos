package ec.edu.uta.verificador.verificacion.infraestructura;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.Duration;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class InventarioTest {
    final ObjectMapper json = new ObjectMapper();

    @Test
    void separaContenidosVersionesYComponentesIncompletos() throws Exception {
        ObjectNode bom = json.createObjectNode().put("bomFormat","CycloneDX").put("specVersion","1.6");
        String[] purls = {"pkg:npm/%40equipo/uno@1", "pkg:npm/@equipo/uno@1", "pkg:npm/%40equipo/uno@2"};
        bom.putArray("components");
        for (String purl : purls) bom.withArray("components").addObject().put("name","uno").put("purl",purl);
        ((ObjectNode)bom.path("components").get(1)).putArray("hashes").addObject().put("alg","SHA-256").put("content","otra");
        bom.withArray("components").addObject().put("name","uno").put("version","1");
        bom.withArray("components").addObject().put("name","uno").put("purl","pkg:npm/uno");
        List<ComponentesSbom.Fila> f = new ComponentesSbom(bom, "primero").filas;
        assertEquals(f.get(0).familia, f.get(1).familia);
        assertEquals(f.get(0).familia, f.get(2).familia);
        assertNotEquals(f.get(0).variante, f.get(1).variante);
        assertNotEquals(f.get(0).variante, f.get(2).variante);
        assertFalse(f.get(3).evaluable);
        assertFalse(f.get(4).evaluable);
        assertNotEquals(f.get(3).variante, new ComponentesSbom(bom,"otro").filas.get(3).variante);
        AvisosGrype avisos = new AvisosGrype(json.readTree("{\"matches\":[{\"vulnerability\":{\"id\":\"aviso\"},"+
            "\"artifact\":{\"purl\":\"pkg:npm/@equipo/uno@1\",\"version\":\"1\"}}]}"),f);
        assertEquals(1,avisos.omitidos);
        assertTrue(avisos.hallazgos.isEmpty());
    }

    @Test
    void unaActualizacionFallidaConservaSoloUnaBaseVigente(@TempDir Path temporal) {
        for (int edad : new int[]{4,121,-1}) {
            JdbcTemplate db = mock(JdbcTemplate.class);
            when(db.queryForObject(anyString(),eq(Boolean.class),anyLong())).thenReturn(true);
            ProcesosVerificacion proceso = new ProcesosVerificacion() {
                @Override int ejecutar(List<String> comando, Path salida, Path error, int segundos,
                                      Map<String,String> entorno) throws java.io.IOException {
                    assertEquals("false", entorno.get("GRYPE_DB_AUTO_UPDATE"));
                    if (comando.contains("update") || (comando.contains("status") && edad < 0)) return 1;
                    String resultado = comando.contains("version") ? "{\"version\":\"0.124.0\"}" :
                        "{\"valid\":true,\"schemaVersion\":\"v6\",\"built\":\""+
                            Instant.now().minus(Duration.ofHours(edad))+"\"}";
                    Files.write(salida,resultado.getBytes(StandardCharsets.UTF_8));
                    return 0;
                }
            };
            MotorGrype motor = new MotorGrype(proceso,json,db,"fixture",temporal.toString(),24);
            motor.actualizar();
            assertEquals(edad == 4,motor.vigente());
        }
    }
}
