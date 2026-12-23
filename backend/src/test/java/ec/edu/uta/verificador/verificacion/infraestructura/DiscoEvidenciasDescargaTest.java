package ec.edu.uta.verificador.verificacion.infraestructura;

import com.fasterxml.jackson.databind.ObjectMapper;
import ec.edu.uta.verificador.verificacion.dominio.Entrega;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.util.StreamUtils;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DiscoEvidenciasDescargaTest {
    @TempDir Path espacio;

    @Test
    void sirveLaCopiaCotejadaYRechazaUnArchivoAlteradoConElMismoTamano() throws Exception {
        DiscoEvidencias disco = new DiscoEvidencias(espacio.toString(), new ObjectMapper());
        Entrega entrega = new Entrega(UUID.randomUUID(), "entrega.zip");
        byte[] original = {40, 72, -1};
        disco.recibir(entrega, new ByteArrayInputStream(original), null, null, null);
        Path producto = disco.producto(entrega);
        String huella = DiscoEvidencias.sha256(producto);

        try (InputStream copia = disco.abrirProductoVerificado(entrega, original.length, huella)) {
            Files.write(producto, new byte[]{40, 72, 0});
            assertArrayEquals(original, StreamUtils.copyToByteArray(copia));
        }

        assertThrows(IOException.class, () -> disco.abrirProductoVerificado(entrega, original.length, huella));
        assertThrows(IOException.class, () -> disco.abrirProductoVerificado(entrega, original.length + 1, huella));
    }
}
