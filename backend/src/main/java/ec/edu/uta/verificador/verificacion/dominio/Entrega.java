package ec.edu.uta.verificador.verificacion.dominio;

import java.util.Locale;
import java.util.UUID;

public final class Entrega {
    public final UUID id;
    public final String nombre;
    public final Tipo tipo;

    public enum Tipo {
        WAR, JAR, ZIP
    }

    public Entrega(UUID id, String nombre) {
        this.id = id;
        if (nombre == null || nombre.length() > 200 || !nombre.matches("[a-zA-Z0-9][a-zA-Z0-9._-]*")) {
            throw new IllegalArgumentException("Usa un nombre de entrega con letras, números, puntos, guiones o guiones bajos.");
        }
        this.nombre = nombre;
        String minusculas = nombre.toLowerCase(Locale.ROOT);
        if (minusculas.endsWith(".war")) this.tipo = Tipo.WAR;
        else if (minusculas.endsWith(".jar")) this.tipo = Tipo.JAR;
        else if (minusculas.endsWith(".zip")) this.tipo = Tipo.ZIP;
        else throw new IllegalArgumentException("Adjunta un WAR, JAR o ZIP.");
    }
}
