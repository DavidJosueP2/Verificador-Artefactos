"""Prueba sintética del canal privado con PostgreSQL, Cosign, OPA, Syft y Docker locales."""
import base64
import hashlib
import os
from pathlib import Path
import secrets
import subprocess
import tempfile
import sys
from types import SimpleNamespace

BACKEND = Path(__file__).resolve().parents[3]
BINARIOS = BACKEND / "data" / "herramientas-piloto"


def ejecutar():
    entorno = os.environ.copy()
    entorno["CONSTA_PRUEBA_IMAGEN_NPM"] = subprocess.check_output(
        ["docker", "image", "inspect", "--format", "{{.Id}}", "node:18.20.8-bookworm-slim"], text=True).strip()
    entorno["POSTGRES_PASSWORD"] = secrets.token_hex(24)
    entorno["COSIGN_PASSWORD"] = secrets.token_hex(24)
    entorno["VERIFICADOR_CONSTRUCTOR_TOKEN"] = secrets.token_hex(32)
    for herramienta in ("syft", "cosign", "opa"):
        entorno["VERIFICADOR_HERRAMIENTAS_" + herramienta.upper()] = str(BINARIOS / (herramienta + ".exe"))
    with tempfile.TemporaryDirectory(prefix="consta-integracion-") as temporal:
        carpeta = Path(temporal)
        entorno["CONSTA_PRUEBA_CACHE"] = str(carpeta / "dependencias")
        subprocess.run([entorno["VERIFICADOR_HERRAMIENTAS_COSIGN"], "generate-key-pair"],
                       env=entorno, cwd=carpeta, check=True)
        publica = carpeta / "cosign.pub"
        der = base64.b64decode("".join(publica.read_text().splitlines()[1:-1]))
        entorno.update(VERIFICADOR_CONSTRUCTOR_FIRMA_HUELLA=hashlib.sha256(der).hexdigest(),
                       VERIFICADOR_CONSTRUCTOR_FIRMA_PRIVADA=str(carpeta / "cosign.key"),
                       VERIFICADOR_CONSTRUCTOR_FIRMA_PUBLICA=str(publica),
                       VERIFICADOR_CONSTRUCTOR_FIRMA_PASSWORD=entorno.pop("COSIGN_PASSWORD"),
                       SPRING_DATASOURCE_USERNAME="postgres",
                       SPRING_DATASOURCE_PASSWORD=entorno["POSTGRES_PASSWORD"])
        contenedor = subprocess.check_output([
            "docker", "run", "--rm", "--detach", "--pull", "never", "-e", "POSTGRES_PASSWORD",
            "--publish", "127.0.0.1::5432", "postgres:16.13-alpine"
        ], env=entorno, text=True).strip()
        try:
            puerto = subprocess.check_output(["docker", "port", contenedor, "5432/tcp"], text=True).strip().split(":")[-1]
            entorno["CONSTA_PRUEBA_JDBC"] = f"jdbc:postgresql://127.0.0.1:{puerto}/postgres"
            subprocess.run([str(BACKEND / "gradlew.bat"), "test", "--rerun-tasks"], env=entorno, cwd=BACKEND, check=True)
        finally:
            subprocess.run(["docker", "stop", "-t", "2", contenedor], check=True)


def worker(api):
    sys.path.insert(0, str(BACKEND.parent / "scripts"))
    import constructor
    servicio = constructor.Servicio(api, os.environ["VERIFICADOR_CONSTRUCTOR_TOKEN"])
    opciones = SimpleNamespace(trabajo=None, imagen="node:18.20.8-bookworm-slim", cache=None,
                              red="none", dependencias=Path(os.environ["CONSTA_PRUEBA_CACHE"]), syft=os.environ["VERIFICADOR_HERRAMIENTAS_SYFT"])
    # Paquete sintético de contenido fijo, con la integridad esperada en la fuente Java de la prueba.
    from unittest.mock import patch
    paquete = base64.b64decode(
        "H4sIAAAAAAAC/+3Tuw6CMBiG4c5eBelsEBAZNF5MI41BhRIOhsR47/54iAmLi5Ko77P87dehQ/uVZrM3Wzsrb9Pf1a5QbxaI"
        "JI6vUwynHM6f6z4PwyRaKC9QI2jrxlRyvfpPJ12Y3OqlTm3u9FQfbVVnrpAg9AM/kCQ3Wb/NitR28j30WeF33Hs/ezzvJ+"
        "542X8p+6D/ktH/MeQubQ/Wt13pqqb21l4crSbUAgAAAAAAAAAAAAAA4GtcADKB1hAAKAAA")

    def descarga_sintetica(url, destino):
        if url != "https://registry.npmjs.org/demo/-/demo-1.0.0.tgz":
            raise ValueError("Origen fuera del caso sintético.")
        destino.write_bytes(paquete)

    with patch.object(constructor.dependencias, "descargar", descarga_sintetica):
        constructor.procesar(servicio, servicio.reclamar(), opciones)


if __name__ == "__main__":
    if len(sys.argv) == 2:
        worker(sys.argv[1])
    else:
        ejecutar()
