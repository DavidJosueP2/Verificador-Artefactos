package ec.edu.uta.verificador.github.infraestructura;

import ec.edu.uta.verificador.github.aplicacion.PrepararArtefactoGithub;
import ec.edu.uta.verificador.verificacion.aplicacion.RevisarEntrega;
import ec.edu.uta.verificador.verificacion.aplicacion.VistaRevision;
import ec.edu.uta.verificador.verificacion.dominio.ContextoConfianza;
import ec.edu.uta.verificador.verificacion.dominio.Entrega;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

@Component
class ArchivoActions implements PrepararArtefactoGithub {
    private final RevisarEntrega verificador;

    ArchivoActions(RevisarEntrega verificador) {
        this.verificador = verificador;
    }

    @Override
    public Optional<VistaRevision> consultar(UUID id) {
        return verificador.consultar(id);
    }

    @Override
    public Entrega importar(UUID id, Path wrapper, ContextoConfianza confianza) throws IOException {
        try (ZipFile zip = new ZipFile(wrapper.toFile())) {
            if (zip.size() > 3) throw new IllegalArgumentException("El artefacto CI debe tener entre uno y tres archivos en su raíz.");
            ZipEntry producto = null;
            ZipEntry procedencia = null;
            ZipEntry firma = null;
            for (Enumeration<? extends ZipEntry> entradas = zip.entries(); entradas.hasMoreElements();) {
                ZipEntry entrada = entradas.nextElement();
                String nombre = entrada.getName();
                if (entrada.isDirectory() || !nombre.matches("[a-zA-Z0-9][a-zA-Z0-9._-]{0,199}")) {
                    throw new IllegalArgumentException("Los archivos del artefacto CI deben estar en la raíz.");
                }
                long maximo = 2L * 1024 * 1024;
                if ("procedencia.json".equals(nombre) && procedencia == null) procedencia = entrada;
                else if ("firma.sigstore.json".equals(nombre) && firma == null) firma = entrada;
                else if (nombre.toLowerCase(Locale.ROOT).matches(".*\\.(war|jar|zip)") && producto == null) {
                    producto = entrada;
                    maximo = 150L * 1024 * 1024;
                } else throw new IllegalArgumentException("El artefacto CI contiene archivos inesperados o duplicados.");
                if (entrada.getSize() <= 0 || entrada.getSize() > maximo) {
                    throw new IllegalArgumentException("Un archivo del artefacto CI excede los límites del verificador.");
                }
            }
            if (producto == null) throw new IllegalArgumentException("El artefacto CI debe contener una entrega WAR, JAR o ZIP.");
            try (InputStream bytes = zip.getInputStream(producto);
                 InputStream declaracion = procedencia == null ? null : zip.getInputStream(procedencia);
                 InputStream bundle = firma == null ? null : zip.getInputStream(firma)) {
                return verificador.recibirGithub(id, producto.getName(), bytes, declaracion, bundle, confianza);
            }
        }
    }
}
