package ec.edu.uta.verificador.github.dominio;

import java.util.UUID;

public final class ProyectoGithub {
    public final UUID id;
    public final long usuario;
    public final long instalacion;
    public final long repositorio;
    public final String nombreRepositorio;
    public final String nombre;
    public final long workflow;
    public final String patronArtefacto;
    public final boolean activo;
    public final String comando;
    public final String salidas;

    public ProyectoGithub(UUID id, long usuario, long instalacion, long repositorio, String nombreRepositorio,
                          String nombre, long workflow, String patronArtefacto, boolean activo) {
        this(id, usuario, instalacion, repositorio, nombreRepositorio, nombre, workflow, patronArtefacto, activo, null, null);
    }

    public ProyectoGithub(UUID id, long usuario, long instalacion, long repositorio, String nombreRepositorio,
                          String nombre, long workflow, String patronArtefacto, boolean activo,
                          String comando, String salidas) {
        if (usuario <= 0 || instalacion <= 0 || repositorio <= 0 || (workflow <= 0 && comando == null)
                || !nombreRepositorio.matches("[a-zA-Z0-9_-]+/[a-zA-Z0-9_.-]+")) {
            throw new IllegalArgumentException("Repositorio o workflow inválido.");
        }
        if (nombre == null || nombre.trim().isEmpty() || nombre.trim().length() > 100
                || patronArtefacto == null || !patronArtefacto.matches("[a-zA-Z0-9._-]{1,80}\\{intento\\}")) {
            throw new IllegalArgumentException("Indica un nombre y un patrón como eeasa-entrega-{intento}.");
        }
        this.id = id;
        this.usuario = usuario;
        this.instalacion = instalacion;
        this.repositorio = repositorio;
        this.nombreRepositorio = nombreRepositorio;
        this.nombre = nombre.trim();
        this.workflow = workflow;
        this.patronArtefacto = patronArtefacto;
        this.activo = activo;
        this.comando = comando == null ? null : validarComando(comando);
        this.salidas = comando == null ? null : validarSalidas(salidas);
    }

    private static String validarComando(String comando) {
        if (comando.trim().isEmpty() || comando.length() > 2000 || comando.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("Introduce un comando de compilación de hasta 2000 caracteres.");
        }
        return comando.trim();
    }

    private static String validarSalidas(String salidas) {
        if (salidas == null || salidas.length() > 1600) throw new IllegalArgumentException("Indica las rutas de salida.");
        String[] rutas = salidas.trim().split("\\R");
        if (rutas.length > 12) throw new IllegalArgumentException("Indica hasta doce rutas de salida.");
        java.util.LinkedHashSet<String> normales = new java.util.LinkedHashSet<>();
        for (String entrada : rutas) {
            String ruta = entrada.trim();
            if (!ruta.matches("[a-zA-Z0-9._/-]{1,220}") || ruta.startsWith("/") || ruta.contains("//")
                    || ruta.endsWith("/") || java.util.Arrays.asList(ruta.split("/")).contains("..")
                    || java.util.Arrays.asList(ruta.split("/")).contains(".")) {
                throw new IllegalArgumentException("Usa rutas relativas de archivos o carpetas, una por línea.");
            }
            normales.add(ruta);
        }
        return String.join("\n", normales);
    }
}
