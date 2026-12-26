package ec.edu.uta.verificador.github.dominio;

/** Datos actuales del PR recuperados de GitHub para identificar una revisión. */
public final class PullRequestGithub {
    public final int numero;
    public final String titulo;
    public final String autor;
    public final String avatar;
    public final String perfil;
    public final String repositorio;

    public PullRequestGithub(int numero, String titulo, String autor, String avatar, String perfil, String repositorio) {
        this.numero = numero;
        this.titulo = titulo;
        this.autor = autor;
        this.avatar = avatar;
        this.perfil = perfil;
        this.repositorio = repositorio;
    }
}
