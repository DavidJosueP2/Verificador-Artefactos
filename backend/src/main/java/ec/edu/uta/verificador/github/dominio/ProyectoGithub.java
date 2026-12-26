package ec.edu.uta.verificador.github.dominio;

import java.util.UUID;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.LinkedHashMap;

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
    public final String rutaIcono;
    public final String entorno;
    public final Componente[] componentes;

    public static class Componente {
        public String nombre, directorio, comando, salidas, entorno;
    }

    private static final Map<String, String> FORMATOS_ICONO;

    static {
        Map<String, String> formatos = new LinkedHashMap<>();
        formatos.put(".svg", "image/svg+xml");
        formatos.put(".png", "image/png");
        formatos.put(".webp", "image/webp");
        formatos.put(".ico", "image/x-icon");
        FORMATOS_ICONO = Collections.unmodifiableMap(formatos);
    }

    public ProyectoGithub(UUID id, long usuario, long instalacion, long repositorio, String nombreRepositorio,
                          String nombre, long workflow, String patronArtefacto, boolean activo) {
        this(id, usuario, instalacion, repositorio, nombreRepositorio, nombre, workflow, patronArtefacto, activo, null, null);
    }

    public ProyectoGithub(UUID id, long usuario, long instalacion, long repositorio, String nombreRepositorio,
                          String nombre, long workflow, String patronArtefacto, boolean activo,
                          String comando, String salidas) {
        this(id, usuario, instalacion, repositorio, nombreRepositorio, nombre, workflow, patronArtefacto,
            activo, comando, salidas, null);
    }

    public ProyectoGithub(UUID id, long usuario, long instalacion, long repositorio, String nombreRepositorio,
                          String nombre, long workflow, String patronArtefacto, boolean activo,
                          String comando, String salidas, String rutaIcono) {
        this(id,usuario,instalacion,repositorio,nombreRepositorio,nombre,workflow,patronArtefacto,activo,comando,salidas,rutaIcono,null);
    }

    public ProyectoGithub(UUID id, long usuario, long instalacion, long repositorio, String nombreRepositorio,
                          String nombre, long workflow, String patronArtefacto, boolean activo,
                          String comando, String salidas, String rutaIcono, String entorno) {
        this(id,usuario,instalacion,repositorio,nombreRepositorio,nombre,workflow,patronArtefacto,activo,comando,salidas,rutaIcono,entorno,null);
    }

    public ProyectoGithub(UUID id, long usuario, long instalacion, long repositorio, String nombreRepositorio,
                          String nombre, long workflow, String patronArtefacto, boolean activo,
                          String comando, String salidas, String rutaIcono, String entorno, Componente[] componentes) {
        this.componentes = componentes;
        if (componentes != null) {
            if (componentes.length<1 || componentes.length>12 || workflow!=0) throw new IllegalArgumentException("Define de 1 a 12 componentes.");
            java.util.Set<String> nombres = new java.util.HashSet<>();
            java.util.List<String> ordenes = new java.util.ArrayList<>(), rutas = new java.util.ArrayList<>();
            for (Componente c : componentes) {
                if (c==null || c.nombre==null || !c.nombre.matches("[\\p{L}0-9 _.-]{1,60}") || c.nombre.trim().isEmpty()
                        || !nombres.add(c.nombre.trim().toLowerCase(Locale.ROOT)) || c.comando==null
                        || c.entorno==null || !c.entorno.matches("(node(18|20|22|24)|(gradle|maven)(17|21))"))
                    throw new IllegalArgumentException("Revisa el nombre único, el comando y el entorno de cada componente.");
                c.nombre=c.nombre.trim();
                c.directorio=c.directorio==null ? "" : c.directorio.trim();
                if (!c.directorio.isEmpty() && (!c.directorio.matches("[a-zA-Z0-9._/-]+") || !validarSalidas(c.directorio).equals(c.directorio)))
                    throw new IllegalArgumentException("Directorio de componente inválido.");
                c.comando=validarComando(c.comando);
                c.salidas=validarSalidas(c.salidas);
                ordenes.add("["+c.nombre+" · "+c.entorno+" · "+(c.directorio.isEmpty()?".":c.directorio)+"] "+c.comando);
                for (String salida : c.salidas.split("\n")) {
                    String ruta=(c.directorio.isEmpty()?"":c.directorio+"/")+salida;
                    for (String previa : rutas) {
                        String a=previa.toLowerCase(Locale.ROOT)+"/", b=ruta.toLowerCase(Locale.ROOT)+"/";
                        if (a.startsWith(b)||b.startsWith(a)) throw new IllegalArgumentException("Las salidas de los componentes se superponen.");
                    }
                    rutas.add(ruta);
                }
            }
            comando=String.join("\n",ordenes);
            salidas=String.join("\n",rutas);
            entorno=null;
        }
        this.entorno = comando==null ? null : entorno;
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
        this.comando = comando == null || componentes!=null ? comando : validarComando(comando);
        this.salidas = comando == null ? null : validarSalidas(salidas);
        this.rutaIcono = validarIcono(rutaIcono);
    }

    public static String tipoIcono(String ruta) {
        String nombre = ruta.toLowerCase(Locale.ROOT);
        return FORMATOS_ICONO.entrySet().stream().filter(e -> nombre.endsWith(e.getKey()))
            .map(Map.Entry::getValue).findFirst().orElse(null);
    }

    private static String validarIcono(String ruta) {
        if (ruta == null || ruta.trim().isEmpty()) return null;
        String relativa = ruta.trim();
        if (!relativa.matches("[a-zA-Z0-9._/-]{1,240}") || relativa.startsWith("/") || relativa.contains("//")
                || java.util.Arrays.asList(relativa.split("/")).contains("..")
                || java.util.Arrays.asList(relativa.split("/")).contains(".") || tipoIcono(relativa) == null) {
            throw new IllegalArgumentException("Indica una ruta relativa del repositorio que termine en SVG, PNG, WEBP o ICO.");
        }
        return relativa;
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
