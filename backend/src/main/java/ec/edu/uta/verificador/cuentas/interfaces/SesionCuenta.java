package ec.edu.uta.verificador.cuentas.interfaces;

import ec.edu.uta.verificador.cuentas.dominio.Cuenta;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;
import java.util.Optional;

public final class SesionCuenta {
    private static final String CLAVE = "verificador.cuenta";

    private SesionCuenta() {}

    public static Optional<Cuenta> actual(HttpServletRequest req) {
        HttpSession session = req.getSession(false);
        return Optional.ofNullable(session == null ? null : (Cuenta) session.getAttribute(CLAVE));
    }

    public static HttpSession iniciar(HttpServletRequest req, Cuenta cuenta) {
        HttpSession anterior = req.getSession(false);
        if (anterior != null) anterior.invalidate();
        HttpSession session = req.getSession(true);
        session.setMaxInactiveInterval(45 * 60);
        session.setAttribute(CLAVE, cuenta);
        return session;
    }
}
