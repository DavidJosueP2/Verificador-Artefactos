package ec.edu.uta.verificador.cuentas.aplicacion;

import ec.edu.uta.verificador.cuentas.dominio.Cuenta;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
public class Acceder {
    private final RepositorioCuentas cuentas;
    private final Pbkdf2PasswordEncoder claves = new Pbkdf2PasswordEncoder("", 16, 600000, 256);
    private final String hashAusente;

    public Acceder(RepositorioCuentas cuentas) {
        this.cuentas = cuentas;
        claves.setAlgorithm(Pbkdf2PasswordEncoder.SecretKeyFactoryAlgorithm.PBKDF2WithHmacSHA256);
        hashAusente = claves.encode(UUID.randomUUID().toString());
    }

    public Cuenta crear(String nombre, String correo, String clave) {
        if (nombre == null || nombre.trim().isEmpty() || nombre.trim().length() > 100)
            throw new IllegalArgumentException("Indica un nombre de hasta 100 caracteres.");
        if (clave == null || clave.length() < 12 || clave.length() > 128)
            throw new IllegalArgumentException("Usa una contraseña de 12 a 128 caracteres.");
        String normalizado = correo(correo);
        return cuentas.crear(nombre.trim(), normalizado, claves.encode(clave));
    }

    public Optional<Cuenta> ingresar(String correo, String clave) {
        if (clave == null || clave.length() > 128) return Optional.empty();
        Optional<RepositorioCuentas.Credencial> credencial = cuentas.credencial(correo(correo));
        boolean coincide = claves.matches(clave, credencial.map(c -> c.hash).orElse(hashAusente));
        return coincide ? credencial.map(c -> c.cuenta) : Optional.empty();
    }

    public Cuenta github(Cuenta actual, long id, String login, String nombre) {
        if (actual != null && (actual.github == null || actual.github != id))
            return cuentas.vincularGithub(actual.id, id);
        return cuentas.ingresarGithub(id, login, nombre);
    }

    private static String correo(String correo) {
        String valor = correo == null ? "" : correo.trim().toLowerCase(Locale.ROOT);
        if (valor.length() > 254 || !valor.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+"))
            throw new IllegalArgumentException("Indica un correo válido.");
        return valor;
    }
}
