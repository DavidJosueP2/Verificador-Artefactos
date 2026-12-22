package ec.edu.uta.verificador.github.aplicacion;

import ec.edu.uta.verificador.github.dominio.ProyectoGithub;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

@Service
public class IconosProyectos {
    private static final String[] RUTAS_PREDETERMINADAS = {".github/project-icon.svg", ".github/project-icon.png"};
    private static final int CAPACIDAD = 96;
    private final GithubRemoto github;
    private final Map<String, Entrada> cache = new LinkedHashMap<String, Entrada>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Entrada> anterior) {
            return size() > CAPACIDAD;
        }
    };

    public IconosProyectos(GithubRemoto github) {
        this.github = github;
    }

    public Optional<Icono> consultar(ProyectoGithub proyecto) {
        if (!github.habilitado()) return Optional.empty();
        String clave = proyecto.id + ":" + proyecto.nombreRepositorio + ":" + proyecto.rutaIcono;
        synchronized (cache) {
            Entrada datos = cache.get(clave);
            if (datos != null && datos.vence.isAfter(Instant.now())) return datos.icono;
        }
        Optional<Icono> icono;
        try {
            icono = obtener(proyecto);
        } catch (IOException error) {
            icono = Optional.empty();
        }
        synchronized (cache) {
            cache.put(clave, new Entrada(icono, Instant.now().plusSeconds(icono.isPresent() ? 600 : 60)));
        }
        return icono;
    }

    private Optional<Icono> obtener(ProyectoGithub proyecto) throws IOException {
        String token = github.tokenInstalacion(proyecto);
        String[] rutas = proyecto.rutaIcono == null ? RUTAS_PREDETERMINADAS : new String[]{proyecto.rutaIcono};
        for (String ruta : rutas) {
            byte[] bytes = github.leerIcono(proyecto.nombreRepositorio, ruta, token);
            if (bytes.length > 0) return Optional.of(new Icono(bytes, ProyectoGithub.tipoIcono(ruta)));
        }
        return Optional.empty();
    }

    private static final class Entrada {
        final Optional<Icono> icono;
        final Instant vence;

        Entrada(Optional<Icono> icono, Instant vence) {
            this.icono = icono;
            this.vence = vence;
        }
    }

    public static final class Icono {
        public final byte[] contenido;
        public final String tipo;

        private Icono(byte[] contenido, String tipo) {
            this.contenido = contenido;
            this.tipo = tipo;
        }
    }
}
