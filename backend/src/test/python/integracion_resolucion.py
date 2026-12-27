"""Resolución sintética en Docker con descargas públicas y caché temporal por prueba."""
import hashlib
import json
from pathlib import Path
import sys
import tempfile
import time
from types import SimpleNamespace
import unittest

RAIZ = Path(__file__).resolve().parents[4]
sys.path.insert(0, str(RAIZ / "scripts"))
import constructor


class ResolucionTest(unittest.TestCase):
    def secuencia(self, gestor, imagen, comando, preparar):
        with tempfile.TemporaryDirectory(prefix="consta-resolucion-") as temporal:
            base = Path(temporal)
            digest = constructor.imagen_id(imagen)
            self.assertTrue(digest)
            opciones = SimpleNamespace(imagen=imagen, imagen_java=imagen, red="none", cache=None,
                                      cache_java=None, dependencias=base / "cache")
            planes = []
            for numero, version in enumerate(("1", "1", "2")):
                inicio = time.monotonic()
                espacio = base / str(numero) / "fuente"
                espacio.mkdir(parents=True)
                url, esperado = preparar(espacio, version)
                tarea = dict(id=str(numero), proyecto="sintetico", comando=comando, salidas="dist",
                             autorizacion="prueba", imagenAutorizada=digest)
                modulos = []
                constructor.compilar_modulo(tarea, espacio, opciones, SimpleNamespace(etapa=lambda *_: None, actualizar=lambda *_: None,
                                                               terminar_comando=lambda *_: None),
                                             gestor == "maven", modulos)
                traza = json.loads(constructor.guardar_ejecucion(espacio.parent, modulos).read_text())[0]
                self.assertFalse(traza["parcial"])
                self.assertEqual(traza["gestores"], [gestor])
                self.assertEqual(traza["imagen"], digest)
                planes.append(traza["plan"])
                recurso = next(r for r in traza["recursos"] if r["uri"] == url)
                self.assertEqual(recurso["reutilizado"], numero > 0)
                if esperado:
                    self.assertEqual(recurso["huella"], esperado)
                else:
                    clave = hashlib.sha256(url.encode()).hexdigest()
                    pom = (base / "cache" / "maven" / (clave + ".cache")).read_bytes()
                    self.assertEqual(recurso["huella"], hashlib.sha256(pom).hexdigest())
                print(gestor, numero, recurso["huella"], round(time.monotonic() - inicio, 3), flush=True)
            self.assertEqual(planes[0], planes[1])
            self.assertNotEqual(planes[1], planes[2])

    def test_npm(self):
        import base64

        def preparar(espacio, version):
            paquete = {"name": "ejemplo", "version": version + ".0.0", "dependencies": {"is-number": "7.0.0"}}
            ruta = "node_modules/is-number"
            fuente = json.loads((RAIZ / "frontend/package-lock.json").read_text(encoding="utf-8"))["packages"][ruta]
            entrada = {k: fuente[k] for k in ("version", "resolved", "integrity")}
            (espacio / "package.json").write_text(json.dumps(paquete))
            (espacio / "package-lock.json").write_text(json.dumps({
                "lockfileVersion": 3, "packages": {"": paquete, ruta: entrada}}))
            return entrada["resolved"], base64.b64decode(entrada["integrity"].split("-")[1]).hex()

        self.secuencia("npm", "node:18.20.8-bookworm-slim",
                       "npm ci --offline --no-audit --no-fund && mkdir dist && cp node_modules/is-number/index.js dist", preparar)

    def test_maven(self):
        def preparar(espacio, version):
            (espacio / "pom.xml").write_text(
                "<project><modelVersion>4.0.0</modelVersion><parent><groupId>org.apache</groupId>"
                "<artifactId>apache</artifactId><version>31</version><relativePath/></parent>"
                "<groupId>prueba</groupId><artifactId>ejemplo</artifactId><packaging>pom</packaging>"
                f"<version>{version}</version></project>")
            return "https://repo.maven.apache.org/maven2/org/apache/apache/31/apache-31.pom", None

        self.secuencia("maven", "maven:3.9.11-eclipse-temurin-21",
                       "mvn -o -B validate && mkdir dist && cp pom.xml dist", preparar)


if __name__ == "__main__":
    unittest.main()
