package ec.edu.uta.verificador.github.interfaces;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;
import java.util.OptionalLong;

public final class SesionGithub {
    private static final String CLAVE = "github.usuario";

    private SesionGithub() {}

    static final class Usuario {
        final long id;
        final String login;
        final String token;
        final long autenticada = System.currentTimeMillis();

        boolean reciente() { return System.currentTimeMillis()-autenticada < 5*60*1000; }

        Usuario(long id, String login, String token) {
            this.id = id;
            this.login = login;
            this.token = token;
        }
    }

    static Usuario usuario(HttpServletRequest req) {
        HttpSession sesion = req.getSession(false);
        return sesion == null ? null : (Usuario) sesion.getAttribute(CLAVE);
    }

    static void guardar(HttpSession sesion, Usuario usuario) {
        sesion.setAttribute(CLAVE, usuario);
    }

    public static OptionalLong identidad(HttpServletRequest req) {
        Usuario usuario = usuario(req);
        return usuario == null ? OptionalLong.empty() : OptionalLong.of(usuario.id);
    }
}
