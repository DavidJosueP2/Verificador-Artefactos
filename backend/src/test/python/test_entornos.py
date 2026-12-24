import contextlib
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch
import uuid

sys.path.insert(0, str(Path(__file__).resolve().parents[4] / "scripts"))
import entornos as e


class Servicio:
    def __init__(self):
        self.informes = []

    def peticion(self, ruta, metodo, **kwargs):
        self.informes.append(json.loads(kwargs["datos"]))
        return contextlib.nullcontext()


class Catalogo(unittest.TestCase):
    def setUp(self):
        temporal = tempfile.TemporaryDirectory()
        self.addCleanup(temporal.cleanup)
        self.servicio = Servicio()
        self.gestor = e.Gestor(self.servicio, Path(temporal.name))
        self.imagen = "sha256:" + "b" * 64
        self.item = dict(id="node22", solicitud=1, imagen=self.imagen)

    def test_rechaza_inyeccion_y_usa_solo_recetas_propias(self):
        with self.assertRaises(ValueError):
            self.gestor.asegurar(dict(id="../../otro",solicitud=1))
        self.assertIn(b"gradle:8.14.3-jdk21", e.receta("gradle21-node22"))
        self.assertIn(b"node:20.19.5-bookworm-slim", e.receta("java17-node20"))
        self.assertIn(b"eclipse-temurin-21", e.receta("java21-node22"))

    def test_sin_copia_descarga_o_construye(self):
        with patch.object(e,"identificar",side_effect=[None,self.imagen]), patch.object(e,"docker") as cli:
            self.assertEqual(self.gestor.recuperar(self.item,lambda _:None),self.imagen)
            cli.assert_called_once_with("image","pull",e.NODOS["node22"])
        with patch.object(e,"identificar",return_value=self.imagen), patch.object(e,"docker") as cli:
            self.gestor.recuperar(dict(id="java21-node22"),lambda _:None)
            self.assertEqual(cli.call_args.args, ("build","--tag","eeasa-constructor:java21-node22","-"))
            self.assertEqual(cli.call_args.kwargs["entrada"],e.receta("java21-node22"))

    def test_archivo_alterado_no_se_carga(self):
        tar, meta = self.gestor.copia("node22")
        tar.parent.mkdir()
        tar.write_bytes(b"invalido")
        meta.write_text(json.dumps(dict(imagen=self.imagen,sha256=hashlib.sha256(b"valido").hexdigest())))
        with patch.object(e,"identificar",side_effect=[None,self.imagen]),patch.object(e,"docker") as cli:
            self.gestor.recuperar(self.item,lambda _:None)
            cli.assert_called_once_with("image","pull",e.NODOS["node22"])

    def test_etiqueta_eliminada_reutiliza_la_huella_local(self):
        with patch.object(e,"identificar",return_value=self.imagen), patch.object(e,"docker") as cli:
            self.gestor.recuperar(self.item,lambda _:None)
            cli.assert_called_once_with("image","tag",self.imagen,e.etiqueta("node22"))

    def test_error_de_respaldo_es_visible(self):
        with patch.object(e,"identificar",return_value=self.imagen), patch.object(e,"docker",side_effect=OSError):
            self.gestor.asegurar(self.item)
        self.assertEqual(self.servicio.informes[-1]["estado"],"SIN_RESPALDO")

    @unittest.skipUnless(os.getenv("CONSTA_PRUEBA_DOCKER")=="1","Prueba opcional con Docker local")
    def test_eliminacion_y_recuperacion_con_docker_real(self):
        nombre = "consta-prueba-entorno:" + uuid.uuid4().hex
        self.assertIsNone(e.identificar(nombre))
        e.docker("build","--tag",nombre,"-",entrada=("FROM scratch\nLABEL prueba="+nombre+"\n").encode())
        try:
            with patch.dict(e.NODOS, {"node22":nombre}):
                imagen = e.identificar(nombre)
                self.item["imagen"] = imagen
                self.gestor.asegurar(self.item)
                self.assertTrue(self.servicio.informes[-1]["respaldo"])
                e.docker("image","rm",nombre)
                self.assertIsNone(e.identificar(nombre))
                self.assertIsNone(e.identificar(imagen))
                nuevo = e.Gestor(self.servicio,self.gestor.raiz)
                self.assertEqual(nuevo.asegurar(self.item),imagen)
                self.assertEqual(e.identificar(nombre),imagen)
                self.assertIn("RESTAURANDO",[x["estado"] for x in self.servicio.informes])
        finally:
            if e.identificar(nombre):
                e.docker("image","rm",nombre)
