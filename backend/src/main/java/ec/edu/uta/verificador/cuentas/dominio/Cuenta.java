package ec.edu.uta.verificador.cuentas.dominio;

public final class Cuenta {
    public final long id;
    public final String usuario;
    public final Long github;

    public Cuenta(long id, String usuario, Long github) {
        this.id = id;
        this.usuario = usuario;
        this.github = github;
    }
}
