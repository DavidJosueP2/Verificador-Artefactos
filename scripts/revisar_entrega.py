"""Cliente de la API local para CI y comprobación manual."""
import argparse
import hashlib
import json
import subprocess
import sys
import time
from pathlib import Path
from urllib.error import URLError
from urllib.parse import quote
from urllib.request import urlopen


def revisar(base, archivo, procedencia, firma, timeout):
    partes = ["-F", f"archivo=@{archivo}"]
    for etiqueta, ruta in (("procedencia", procedencia), ("firma", firma)):
        if ruta:
            partes.extend(["-F", f"{etiqueta}=@{ruta}"])
    comando = ["curl", "--fail-with-body", "--silent", "--show-error", "--max-time", "120"]
    recibida = json.loads(subprocess.check_output(comando + partes + [base], text=True))
    vence = time.monotonic() + timeout
    while time.monotonic() < vence:
        try:
            with urlopen(f"{base}/{recibida['id']}", timeout=10) as respuesta:
                revision = json.load(respuesta)
            if revision["estado"] in ("COMPLETADA", "FALLIDA"):
                return revision
        except URLError:
            pass
        time.sleep(2)
    raise TimeoutError(f"La revisión {recibida['id']} no terminó dentro del plazo.")


def main():
    opciones = argparse.ArgumentParser(description=__doc__)
    opciones.add_argument("archivo", type=Path)
    opciones.add_argument("--procedencia", type=Path)
    opciones.add_argument("--firma", type=Path)
    opciones.add_argument("--base", default="http://localhost:8080/verificador-artefactos/api/verificaciones")
    opciones.add_argument("--informe", type=Path, default=Path("informe.json"))
    opciones.add_argument("--evidencias", type=Path)
    opciones.add_argument("--timeout", type=int, default=300)
    opciones.add_argument("--exigir-perfil", action="store_true")
    args = opciones.parse_args()
    revision = revisar(args.base.rstrip("/"), args.archivo, args.procedencia, args.firma, args.timeout)
    args.informe.write_text(json.dumps(revision, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    informe = revision.get("informe") or {}
    if args.evidencias:
        guardar_evidencias(args.base.rstrip("/"), revision["id"], informe.get("evidencias", {}), args.evidencias)
    decision = informe.get("decision", revision["estado"])
    print(f"Resultado {decision} ({revision['id']})")
    for x in informe.get("controles", []):
        print(f"{x['id']} {x['estado']} {x['detalle']}")
    if args.exigir_perfil:
        return 0 if decision == "SATISFACE_PERFIL" else 1
    return 1 if decision in ("FALLIDA", "NO_SATISFACE_PERFIL") or any(
        x["estado"] == "ERROR" for x in informe.get("controles", [])) else 0


def guardar_evidencias(base, revision, evidencias, destino):
    permitidos = {"construccion.json", "firma.constructor.sig", "clave-constructor.pem", "sbom.workspace.cdx.json",
                  "procedencia.json", "firma.sigstore.json", "sbom.cdx.json", "inventario.json",
                  "perfil.json", "verificacion.rego", "evaluacion-opa.json"}
    destino.mkdir(parents=True, exist_ok=True)
    for nombre, huella in evidencias.items():
        if nombre not in permitidos:
            raise ValueError(f"Nombre de evidencia inesperado: {nombre}")
        with urlopen(f"{base}/{revision}/evidencias/{quote(nombre)}", timeout=30) as respuesta:
            datos = respuesta.read(32 * 1024 * 1024 + 1)
        if len(datos) > 32 * 1024 * 1024 or hashlib.sha256(datos).hexdigest() != huella:
            raise ValueError(f"La evidencia descargada no reproduce su huella: {nombre}")
        (destino / nombre).write_bytes(datos)


if __name__ == "__main__":
    sys.exit(main())
