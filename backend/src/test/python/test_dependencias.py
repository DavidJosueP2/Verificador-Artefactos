"""Pruebas deterministas del almacén, sin acceso a registros ni al daemon Docker."""
import base64
from concurrent.futures import ThreadPoolExecutor
import hashlib
import json
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[4] / "scripts"))
import constructor
import dependencias as d
import dependencias_java as java


def paquete(version):
    return {"resolved": f"https://registry.npmjs.org/ejemplo/-/ejemplo-{version}.tgz",
            "integrity": "sha512-" + base64.b64encode(hashlib.sha512(version.encode()).digest()).decode()}


class DependenciasTest(unittest.TestCase):
    def setUp(self):
        temporal = tempfile.TemporaryDirectory()
        self.addCleanup(temporal.cleanup)
        self.base = Path(temporal.name)
        self.raiz = self.base / "cache"
        self.descargas = []
        self.validaciones = []
        for parche in (patch.object(d, "descargar", self.descargar),
                       patch.object(d.subprocess, "check_output", return_value=b'[{"Id":"imagen","Os":"linux","Architecture":"amd64"}]')):
            parche.start()
            self.addCleanup(parche.stop)

    def descargar(self, url, archivo):
        self.descargas.append(url)
        archivo.write_bytes(url.rsplit("-", 1)[1].split(".tgz")[0].encode())

    def preparar(self, n, versiones=("1",), cuota=100000):
        fuente = self.base / str(n) / "src"
        fuente.mkdir(parents=True)
        (fuente / "package.json").write_text("{}")
        items = {f"node_modules/p{i}": paquete(v) for i, v in enumerate(versiones)}
        (fuente / "package-lock.json").write_text(json.dumps({"lockfileVersion": 3, "packages": items}))
        return d.preparar(fuente, {"id": str(n), "proyecto": "A", "comando": "npm ci"}, "imagen", None,
                          self.raiz, cuota, lambda _: None, lambda *args: self.validaciones.append(n))

    def test_vacia_completa_nueva_version_y_perdida(self):
        self.preparar(0)
        self.preparar(1)
        self.assertEqual(self.validaciones, [0])
        self.preparar(2, ("1", "2"))
        self.preparar(3, ("1", "3"))
        self.assertEqual(len(self.descargas), 3)
        for archivo in self.raiz.glob("npm/*.cache"):
            archivo.write_bytes(b"alterado")
        self.preparar(4)
        for archivo in self.raiz.glob("npm/*.cache"):
            archivo.unlink()
        self.preparar(5)
        self.assertEqual(len(self.descargas), 5)

    def test_concurrencia_y_copia_activa_tras_poda(self):
        with ThreadPoolExecutor(max_workers=3) as pool:
            copias = list(pool.map(self.preparar, range(3)))
        self.assertEqual(len(self.descargas), 1)
        (self.raiz / "incompleto.part").touch()
        self.preparar(4, cuota=0)
        self.assertFalse(list(self.raiz.rglob("*.cache")))
        self.assertFalse(list(self.raiz.glob("*.part")))
        for copia in copias:
            archivo = d.contenido(copia, "sha512", hashlib.sha512(b"1").hexdigest())
            self.assertEqual(archivo.read_bytes(), b"1")

    def test_bloquea_origenes_no_autorizados_y_red(self):
        archivo = self.base / "package-lock.json"
        for url in ("https://registry.npmjs.org.ejemplo.com/p.tgz", "git+ssh://otro/p", "http://localhost/a"):
            archivo.write_text(json.dumps({"lockfileVersion": 3, "packages": {"node_modules/p": {"resolved": url}}}))
            with self.assertRaises(ValueError):
                list(d.paquetes(archivo))
        with self.assertRaises(ValueError):
            constructor.ejecutar(self.base, "node", "imagen", red="bridge")
        for ruta in ("//otro/host.jar", "/a/../b.jar", "/p/a.jar?x=3", "/p/1-SNAPSHOT/a.jar"):
            self.assertIsNone(java.recurso(self.raiz, ruta, [0, 0]))
        self.assertFalse(self.descargas)

    def test_no_publica_una_descarga_integra_solo_en_apariencia(self):
        with patch.object(d, "descargar", lambda url, ruta: ruta.write_bytes(b"mala")):
            with self.assertRaisesRegex(ValueError, "integridad"):
                self.preparar(1)
        self.assertFalse(list(self.raiz.rglob("*.cache")))
        self.assertFalse(list(self.raiz.glob("*.part")))


if __name__ == "__main__":
    unittest.main()
