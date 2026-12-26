import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.*;

// El host valida cada ruta. Un único hilo serializa el protocolo binario por stdin.
class Espejo {
    public static void main(String[] args) throws Exception {
        DataInputStream entrada = new DataInputStream(System.in);
        HttpServer servidor = HttpServer.create(new InetSocketAddress("127.0.0.1",18483),32);
        servidor.createContext("/", peticion -> {
            try (peticion) {
                boolean head = peticion.getRequestMethod().equals("HEAD");
                if (!head && !peticion.getRequestMethod().equals("GET")) {
                    peticion.sendResponseHeaders(403,-1);
                    return;
                }
                System.out.println(peticion.getRequestURI().toASCIIString());
                System.out.flush();
                int cantidad = entrada.readInt();
                if (cantidad == 0) {
                    peticion.sendResponseHeaders(404,-1);
                    return;
                }
                byte[] datos = entrada.readNBytes(cantidad);
                peticion.getResponseHeaders().set("Content-Length", Integer.toString(cantidad));
                peticion.sendResponseHeaders(200,head ? -1 : cantidad);
                if (!head) peticion.getResponseBody().write(datos);
            }
        });
        servidor.start();
        try {
            Process hijo = new ProcessBuilder("bash","-euo","pipefail","-c",args[0])
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            hijo.getOutputStream().close();
            System.exit(hijo.waitFor());
        } finally { servidor.stop(0); }
    }
}
