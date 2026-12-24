package ec.edu.uta.verificador.verificacion.interfaces;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;

class LectorInventarioTest {
    @TempDir Path temporal;
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void paginaYFiltraUnInventarioConMilesDeRegistros() throws IOException {
        String hash = String.join("", Collections.nCopies(64, "a"));
        ArrayNode entradas = json.createArrayNode();
        for (int i = 0; i < 4200; i++) {
            entradas.addObject().put("ruta", (i % 2 == 0 ? "bin/" : "etc/") + i + ".txt")
                .put("bytes", i).put("sha256", hash);
        }
        Path ruta = temporal.resolve("inventario.json");
        json.writeValue(ruta.toFile(), entradas);
        LectorInventario.Pagina pagina = new LectorInventario(json).leer(ruta, 2, 25, "BIN/");
        assertEquals(2100, pagina.total);
        assertEquals(25, pagina.archivos.size());
        assertEquals("bin/50.txt", pagina.archivos.get(0).ruta);
        assertEquals(50L, pagina.archivos.get(0).bytes);
        assertEquals(hash, pagina.archivos.get(0).sha256);
    }
}
