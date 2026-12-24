package ec.edu.uta.verificador.github.infraestructura;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.http.HttpEntityEnclosingRequest;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpUriRequest;
import org.apache.http.entity.StringEntity;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.message.BasicStatusLine;
import org.apache.http.util.EntityUtils;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;

import static org.apache.http.HttpVersion.HTTP_1_1;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class GithubHttpComentariosTest {
    private static final String MARCA = "<!-- consta-origen:verificacion-pr -->\n";
    private static final String SHA = "e5312ddef4f4b208902ce16a7b8edec78230e884";
    private final ObjectMapper json = new ObjectMapper();
    private final CloseableHttpClient api = mock(CloseableHttpClient.class);
    private final GithubHttp github = new GithubHttp(new ConfiguracionGithub("20", "verificador", "", "", "", "", "https://verificador.example"),
        json, api);
    private final Queue<CloseableHttpResponse> respuestas = new ArrayDeque<>();
    private final List<HttpUriRequest> peticiones = new ArrayList<>();

    @Test
    void creaUnComentarioYEditaSoloElDelBotEnElSiguienteResultado() throws IOException {
        prepararApi();
        pr(SHA);
        String ajeno = comentario(33, "persona", "User", MARCA + "Contenido ajeno");
        responder(200, "[" + ajeno + "]");
        responder(201, "{\"id\":45}");
        github.actualizarComentarioPr("equipo/proyecto", "token", 25, SHA, "Primer resultado");
        assertEquals("POST", peticiones.get(2).getMethod());
        assertEquals("/repos/equipo/proyecto/issues/25/comments", peticiones.get(2).getURI().getPath());
        assertEquals(MARCA + "Primer resultado", cuerpo(2));

        pr(SHA);
        String propio = comentario(45, "verificador[bot]", "Bot", MARCA + "Primer resultado");
        responder(200, "[" + ajeno + "," + propio + "]");
        responder(200, "{\"id\":45}");
        github.actualizarComentarioPr("equipo/proyecto", "token", 25, SHA, "Resultado actualizado");
        assertEquals("PATCH", peticiones.get(5).getMethod());
        assertEquals("/repos/equipo/proyecto/issues/comments/45", peticiones.get(5).getURI().getPath());
        assertEquals(MARCA + "Resultado actualizado", cuerpo(5));
    }

    @Test
    void omiteUnaRevisionAntiguaYNoEditaUnComentarioIdentico() throws IOException {
        prepararApi();
        pr("0000000000000000000000000000000000000000");
        github.actualizarComentarioPr("equipo/proyecto", "token", 25, SHA, "Resultado antiguo");
        assertEquals(1, peticiones.size());

        pr(SHA);
        responder(200, "[" + comentario(45, "verificador[bot]", "Bot", MARCA + "Resultado vigente") + "]");
        github.actualizarComentarioPr("equipo/proyecto", "token", 25, SHA, "Resultado vigente");
        assertEquals(3, peticiones.size());
        assertTrue(peticiones.stream().allMatch(peticion -> "GET".equals(peticion.getMethod())));
    }

    private void prepararApi() throws IOException {
        when(api.execute(any(HttpUriRequest.class))).thenAnswer(invocacion -> {
            peticiones.add(invocacion.getArgument(0));
            return respuestas.remove();
        });
    }

    private void pr(String sha) {
        responder(200, "{\"number\":25,\"state\":\"open\",\"head\":{\"sha\":\"" + sha + "\"}}");
    }

    private String comentario(int id, String login, String tipo, String cuerpo) {
        return json.createObjectNode().put("id", id).put("body", cuerpo)
            .set("user", json.createObjectNode().put("login", login).put("type", tipo)).toString();
    }

    private void responder(int status, String cuerpo) {
        CloseableHttpResponse respuesta = mock(CloseableHttpResponse.class);
        when(respuesta.getStatusLine()).thenReturn(new BasicStatusLine(HTTP_1_1, status, ""));
        when(respuesta.getEntity()).thenReturn(new StringEntity(cuerpo, StandardCharsets.UTF_8));
        respuestas.add(respuesta);
    }

    private String cuerpo(int indice) throws IOException {
        HttpEntityEnclosingRequest peticion = (HttpEntityEnclosingRequest) peticiones.get(indice);
        return json.readTree(EntityUtils.toString(peticion.getEntity())).path("body").asText();
    }
}
