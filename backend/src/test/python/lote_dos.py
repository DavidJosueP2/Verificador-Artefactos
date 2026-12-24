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
    entorno["LOTE_DOS_IMAGEN"] = subprocess.check_output(
        ["docker", "image", "inspect", "--format", "{{.Id}}", "node:18.20.8-bookworm-slim"], text=True).strip()
    entorno["POSTGRES_PASSWORD"] = secrets.token_hex(24)
    entorno["COSIGN_PASSWORD"] = secrets.token_hex(24)
    entorno["VERIFICADOR_CONSTRUCTOR_TOKEN"] = secrets.token_hex(32)
    for herramienta in ("syft", "cosign", "opa"):
        entorno["VERIFICADOR_HERRAMIENTAS_" + herramienta.upper()] = str(BINARIOS / (herramienta + ".exe"))
    with tempfile.TemporaryDirectory(prefix="consta-lote2-") as temporal:
        carpeta = Path(temporal)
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
            entorno["LOTE_DOS_JDBC"] = f"jdbc:postgresql://127.0.0.1:{puerto}/postgres"
            subprocess.run([str(BACKEND / "gradlew.bat"), "test", "--rerun-tasks"], env=entorno, cwd=BACKEND, check=True)
        finally:
            subprocess.run(["docker", "stop", "-t", "2", contenedor], check=True)


def worker(api):
    sys.path.insert(0, str(BACKEND.parent / "scripts"))
    import constructor
    servicio = constructor.Servicio(api, os.environ["VERIFICADOR_CONSTRUCTOR_TOKEN"])
    opciones = SimpleNamespace(trabajo=None, imagen="node:18.20.8-bookworm-slim", cache=None,
                              red="none", syft=os.environ["VERIFICADOR_HERRAMIENTAS_SYFT"])
    constructor.procesar(servicio, servicio.reclamar(), opciones)


if __name__ == "__main__":
    if len(sys.argv) == 2:
        worker(sys.argv[1])
    else:
        ejecutar()
