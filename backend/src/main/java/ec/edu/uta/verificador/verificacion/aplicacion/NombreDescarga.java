package ec.edu.uta.verificador.verificacion.aplicacion;

import java.text.Normalizer;
import java.util.Locale;
import java.util.UUID;

/** Identifica una descarga sin modificar el objeto original ni su nombre en la procedencia. */
public final class NombreDescarga {
    private final String prefijo;
    private final String prefijoDescarga;

    public NombreDescarga(String proyecto, String commit, UUID revision) {
        String id = revision.toString().substring(0, 8);
        if (proyecto == null || proyecto.trim().isEmpty()) {
            prefijo = "revision-" + id;
            prefijoDescarga = prefijo;
        } else {
            String sha = commit != null && commit.matches("[0-9a-fA-F]{40}")
                ? commit.substring(0, 8).toLowerCase(Locale.ROOT) : "sin-commit";
            prefijo = seguro(proyecto, 40, "proyecto") + "-" + sha;
            prefijoDescarga = prefijo + "-" + id;
        }
    }

    public String archivo(String original) {
        return prefijoDescarga + "-" + nombreArchivo(original);
    }

    public String visible(String original) {
        return prefijo + "-" + nombreArchivo(original);
    }

    private static String nombreArchivo(String original) {
        String nombre = seguro(original, 200, "archivo");
        // Mantener la extensión y un límite compatible con los sistemas de archivos locales.
        if (nombre.length() > 110) {
            int punto = nombre.lastIndexOf('.');
            String extension = punto >= 0 && nombre.length() - punto <= 12 ? nombre.substring(punto) : "";
            nombre = nombre.substring(0, 110 - extension.length()) + extension;
        }
        return nombre;
    }

    public static String autorizacion(String proyecto, long version) {
        return seguro(proyecto, 40, "proyecto") + "-autorizacion-" + version + ".json";
    }

    private static String seguro(String valor, int limite, String respaldo) {
        String nombre = Normalizer.normalize(valor == null ? "" : valor, Normalizer.Form.NFKD)
            .replaceAll("\\p{M}+", "").replaceAll("[^a-zA-Z0-9._-]+", "-")
            .replaceAll("^[._-]+|[._-]+$", "");
        if (nombre.length() > limite) nombre = nombre.substring(0, limite).replaceAll("[._-]+$", "");
        return nombre.isEmpty() ? respaldo : nombre;
    }
}
