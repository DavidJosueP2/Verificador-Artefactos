package ec.edu.uta.verificador.entornos;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RequisitosTest {
    @Test
    void reconoceVersionesSinTransferirContenidoDelProyecto() {
        Requisitos r = new Requisitos(new ObjectMapper());
        assertTrue(r.admite("backend/pom.xml"));
        assertTrue(r.admite("frontend/package.json"));
        assertFalse(r.admite("node_modules/ajeno/package.json"));
        assertFalse(r.admite("../otro/package.json"));
        r.leer("backend/pom.xml","<java.version>21</java.version>");
        r.leer("frontend/package.json","{\"engines\":{\"node\":\">=22\"},\"dependencies\":{\"@angular/core\":\"^22.2.6\"},\"name\":\"reservado\"}");
        r.leer("otro/build.gradle.kts","java { languageVersion.set(JavaLanguageVersion.of(17)) }");
        assertEquals("21",r.datos.at("/archivos/0/java").asText());
        assertEquals(">=22",r.datos.at("/archivos/1/node").asText());
        assertEquals("^22.2.6",r.datos.at("/archivos/1/angular").asText());
        assertEquals("17",r.datos.at("/archivos/2/java").asText());
        assertFalse(r.datos.toString().contains("reservado"));
        r.leer("package.json","{");
        assertTrue(r.datos.path("parcial").asBoolean());
    }
}
