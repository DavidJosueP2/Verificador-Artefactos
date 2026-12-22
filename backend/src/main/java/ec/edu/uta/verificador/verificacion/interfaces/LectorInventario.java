package ec.edu.uta.verificador.verificacion.interfaces;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

@Component
final class LectorInventario {
    private static final int LIMITE_REGISTROS = 10000;
    private static final long LIMITE_BYTES = 16L * 1024 * 1024;
    private final ObjectMapper json;

    LectorInventario(ObjectMapper json) { this.json = json; }

    Pagina leer(Path archivo, int pagina, int cantidad, String busqueda) throws IOException {
        if (Files.size(archivo) > LIMITE_BYTES) throw invalido();
        List<Archivo> visibles = new ArrayList<>(cantidad);
        long desplazamiento = (long) (pagina - 1) * cantidad;
        int total = 0;
        int leidos = 0;
        String consulta = busqueda.trim().toLowerCase(Locale.ROOT);
        try (InputStream entrada = Files.newInputStream(archivo); JsonParser parser = json.getFactory().createParser(entrada)) {
            if (parser.nextToken() != JsonToken.START_ARRAY) throw invalido();
            while (parser.nextToken() == JsonToken.START_OBJECT) {
                if (++leidos > LIMITE_REGISTROS) throw invalido();
                JsonNode fila = json.readTree(parser);
                String ruta = fila.path("ruta").asText();
                String sha256 = fila.path("sha256").asText();
                JsonNode bytes = fila.path("bytes");
                if (ruta.isEmpty() || ruta.length() > 512 || !sha256.matches("[a-f0-9]{64}")
                        || !bytes.isIntegralNumber() || !bytes.canConvertToLong() || bytes.asLong() < 0) throw invalido();
                if (ruta.toLowerCase(Locale.ROOT).contains(consulta)) {
                    if (total >= desplazamiento && visibles.size() < cantidad) visibles.add(new Archivo(ruta, bytes.asLong(), sha256));
                    total++;
                }
            }
            if (parser.currentToken() != JsonToken.END_ARRAY || parser.nextToken() != null) throw invalido();
        }
        return new Pagina(pagina, cantidad, total, visibles);
    }

    private static IOException invalido() { return new IOException("Formato de inventario inválido."); }

    static final class Pagina {
        public final int pagina;
        public final int tamano;
        public final int total;
        public final List<Archivo> archivos;

        Pagina(int pagina, int tamano, int total, List<Archivo> archivos) {
            this.pagina = pagina;
            this.tamano = tamano;
            this.total = total;
            this.archivos = Collections.unmodifiableList(archivos);
        }
    }

    static final class Archivo {
        public final String ruta;
        public final long bytes;
        public final String sha256;

        Archivo(String ruta, long bytes, String sha256) {
            this.ruta = ruta;
            this.bytes = bytes;
            this.sha256 = sha256;
        }
    }
}
