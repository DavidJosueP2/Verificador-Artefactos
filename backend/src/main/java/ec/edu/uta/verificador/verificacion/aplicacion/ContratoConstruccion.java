package ec.edu.uta.verificador.verificacion.aplicacion;

import org.springframework.core.io.ClassPathResource;
import org.springframework.util.StreamUtils;

import java.io.IOException;
import java.io.InputStream;

/** Documento público versionado del tipo de construcción interno. */
public final class ContratoConstruccion {
    public static final String ARCHIVO = "contrato-construccion.json";
    public static final String VERSION = "1.0.0";
    public static final String RUTA = "/tipos-construccion/constructor-contenedor/v1/" + VERSION;
    private static final String RECURSO = "slsa/contratos/constructor-contenedor-v1-" + VERSION + ".json";

    private ContratoConstruccion() {}

    public static byte[] documento() throws IOException {
        try (InputStream entrada = new ClassPathResource(RECURSO).getInputStream()) {
            return StreamUtils.copyToByteArray(entrada);
        }
    }
}
