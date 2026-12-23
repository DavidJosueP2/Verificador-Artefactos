package ec.edu.uta.verificador.verificacion.infraestructura;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import ec.edu.uta.verificador.github.dominio.Construccion;
import ec.edu.uta.verificador.github.dominio.ProyectoGithub;
import ec.edu.uta.verificador.verificacion.dominio.ContextoConfianza;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class AutorizacionConstructorTest {
    private static final String HUELLA = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    private static final String SHA = "0123456789abcdef0123456789abcdef01234567";
    @TempDir Path temporal;

    @Test
    void autorizaSpringPorRepositorioYRamaYConservaLaReglaDelPilotoNpm() throws Exception {
        ObjectMapper json = new ObjectMapper();
        Path archivo = temporal.resolve("autorizaciones.json");
        ArrayNode reglas = json.createArrayNode();
        ObjectNode regla = reglas.addObject()
            .put("repositorio", 20).put("perfil", "spring-angular").put("comando", "mvn package && npm run build");
        regla.set("salidas", json.valueToTree(Arrays.asList("backend/app.war", "frontend/dist")));
        regla.set("referencias", json.valueToTree(Arrays.asList("refs/heads/main", "refs/heads/equipo/*")));
        json.writeValue(archivo.toFile(), reglas);
        FirmanteCosignConstructor firmante = new FirmanteCosignConstructor(mock(ProcesosVerificacion.class), json,
            "cosign", "firma.key", "firma.pub", "secreto-de-prueba", HUELLA,
            10, "refs/heads/piloto", "npm run build", "dist", archivo.toString());

        ProyectoGithub eeasa = proyecto(20, "mvn package && npm run build", "backend/app.war\nfrontend/dist");
        ContextoConfianza confianza = firmante.confianza(trabajo(eeasa, "refs/heads/equipo/cambio", eeasa.comando), eeasa);
        assertTrue(confianza.springAngular);
        assertEquals(HUELLA, confianza.huellaClave);
        assertEquals("refs/heads/equipo/cambio", confianza.parametros.get("ref"));
        assertNull(firmante.confianza(trabajo(eeasa, "refs/heads/equipo-ajeno/cambio", eeasa.comando), eeasa).huellaClave);
        assertNull(firmante.confianza(trabajo(eeasa, "refs/heads/main", "mvn test"), eeasa).huellaClave);
        ProyectoGithub foris = proyecto(10, "npm run build", "dist");
        ContextoConfianza piloto = firmante.confianza(trabajo(foris, "refs/heads/piloto", foris.comando), foris);
        assertEquals(HUELLA, piloto.huellaClave);
        assertFalse(piloto.springAngular);
    }

    private static ProyectoGithub proyecto(long repositorio, String comando, String salidas) {
        return new ProyectoGithub(UUID.randomUUID(), 1, 2, repositorio, "organizacion/prueba", "Prueba",
            0, "eeasa-entrega-{intento}", true, comando, salidas);
    }

    private static Construccion trabajo(ProyectoGithub proyecto, String referencia, String comando) {
        return new Construccion(UUID.randomUUID(), proyecto.id, SHA, referencia, 4, comando, proyecto.salidas,
            Construccion.Estado.COMPILANDO, UUID.randomUUID(), Instant.EPOCH, null, null, null, null);
    }
}
