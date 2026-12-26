package ec.edu.uta.verificador.github.aplicacion;

import com.fasterxml.jackson.databind.JsonNode;
import ec.edu.uta.verificador.github.dominio.ProyectoGithub;
import java.io.IOException;
import java.nio.file.Path;
import java.net.URI;
import java.util.List;
import java.util.UUID;

public interface GithubRemoto {
    boolean habilitado();
    URI autorizar(String estado, String desafio);
    URI instalar();
    URI administrarInstalacion(ProyectoGithub proyecto) throws IOException;
    URI interfaz();
    default URI expediente(UUID proyecto, UUID ejecucion) {
        return interfaz().resolve("/proyectos/" + proyecto + "/revisiones/" + ejecucion);
    }
    String intercambio(String codigo, String verificador) throws IOException;
    JsonNode usuario(String token) throws IOException;
    List<JsonNode> repositorios(String token) throws IOException;
    boolean administra(String token, String repositorio) throws IOException;
    List<JsonNode> workflows(String token, String repositorio) throws IOException;
    String tokenInstalacion(ProyectoGithub proyecto) throws IOException;
    JsonNode repositorioInstalado(ProyectoGithub proyecto, String token) throws IOException;
    JsonNode requisitos(String repositorio,String token) throws IOException;
    byte[] leerIcono(String repositorio, String ruta, String token) throws IOException;
    JsonNode intento(String repo, String token, long run, int intento) throws IOException;
    JsonNode pull(String repo, String token, int numero) throws IOException;
    JsonNode pullsRecientes(String repo, String token) throws IOException;
    List<JsonNode> pulls(String repo, String token, String sha) throws IOException;
    List<JsonNode> artefactos(String repo, String token, long run) throws IOException;
    void descargar(String repo, String token, long artefacto, Path destino) throws IOException;
    String revisionRama(String repo, String token, String rama) throws IOException;
    void descargarFuente(String repo, String token, String commit, Path destino) throws IOException;
    long iniciarCheck(String repo, String token, String sha, UUID proyecto, UUID ejecucion) throws IOException;
    void completarCheck(String repo, String token, long check, String conclusion, String resumen,
                       UUID proyecto, UUID ejecucion) throws IOException;
    void actualizarComentarioPr(String repo, String token, int pr, String sha, String cuerpo) throws IOException;
}
