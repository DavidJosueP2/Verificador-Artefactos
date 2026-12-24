package ec.edu.uta.verificador.cuentas.aplicacion;

import ec.edu.uta.verificador.cuentas.dominio.Cuenta;
import java.util.Optional;

public interface RepositorioCuentas {
    Cuenta crear(String nombre, String correo, String hash);
    Optional<Credencial> credencial(String correo);
    Cuenta ingresarGithub(long github, String login, String nombre);
    Cuenta vincularGithub(long cuenta, long github);

    final class Credencial {
        public final Cuenta cuenta;
        public final String hash;

        public Credencial(Cuenta cuenta, String hash) {
            this.cuenta = cuenta;
            this.hash = hash;
        }
    }
}
