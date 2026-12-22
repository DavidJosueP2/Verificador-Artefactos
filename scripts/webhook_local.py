"""Reenvía únicamente los webhooks de GitHub al backend local."""

from argparse import ArgumentParser
from http.client import HTTPConnection, HTTPException
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer


RUTA = "/verificador-artefactos/api/github/webhook"
LIMITE = 1024 * 1024
CABECERAS_GITHUB = (
    "Content-Type",
    "User-Agent",
    "X-GitHub-Delivery",
    "X-GitHub-Event",
    "X-Hub-Signature-256",
)


class Relay(BaseHTTPRequestHandler):
    timeout = 12

    def do_GET(self):
        self.send_error(404)

    def do_POST(self):
        if self.path != RUTA:
            self.send_error(404)
            return

        longitud = self.headers.get("Content-Length", "")
        if self.headers.get("Transfer-Encoding") or not longitud.isascii() or not longitud.isdecimal():
            self.send_error(411)
            return
        if len(longitud) > len(str(LIMITE)) or int(longitud) > LIMITE:
            self.send_error(413)
            return

        conexion = HTTPConnection("127.0.0.1", self.server.puerto_backend, timeout=self.timeout)
        cabeceras = {nombre: self.headers[nombre] for nombre in CABECERAS_GITHUB if nombre in self.headers}
        try:
            cuerpo = self.rfile.read(int(longitud))
            if len(cuerpo) != int(longitud):
                self.send_error(400)
                return
            conexion.request("POST", RUTA, body=cuerpo, headers=cabeceras)
            respuesta = conexion.getresponse()
            self.send_response(respuesta.status)
            self.send_header("Content-Length", "0")
            self.end_headers()
        except (OSError, HTTPException):
            self.send_error(502)
        finally:
            conexion.close()


if __name__ == "__main__":
    opciones = ArgumentParser(description=__doc__)
    opciones.add_argument("--puerto-backend", type=int, default=8080, help="Puerto local de Spring Boot")
    puerto = opciones.parse_args().puerto_backend
    with ThreadingHTTPServer(("127.0.0.1", 8081), Relay) as servidor:
        servidor.puerto_backend = puerto
        servidor.serve_forever()
