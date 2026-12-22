"""Genera el Statement Build v1 del workflow de ejemplo."""
import argparse
import hashlib
import json
import os
from pathlib import Path


def main():
    opciones = argparse.ArgumentParser(description=__doc__)
    opciones.add_argument("entrega", type=Path)
    opciones.add_argument("salida", type=Path)
    args = opciones.parse_args()
    parametros = {k: os.environ[v] for k, v in (
        ("repository", "GITHUB_REPOSITORY"), ("ref", "GITHUB_REF"), ("revision", "GITHUB_SHA"))}
    recurso = f"https://github.com/{parametros['repository']}"
    with args.entrega.open("rb") as archivo:
        huella = hashlib.file_digest(archivo, "sha256").hexdigest()
    construccion = {
        "_type": "https://in-toto.io/Statement/v1",
        "subject": [{"name": args.entrega.name, "digest": {"sha256": huella}}],
        "predicateType": "https://slsa.dev/provenance/v1",
        "predicate": {
            "buildDefinition": {
                "buildType": f"{recurso}/.github/workflows/verificar.yml#entrega-war-angular-v1",
                "externalParameters": parametros,
                "resolvedDependencies": [
                    {"uri": f"git+{recurso}@{parametros['ref']}", "digest": {"gitCommit": parametros["revision"]}}
                ],
            },
            "runDetails": {
                "builder": {"id": f"{recurso}/.github/workflows/verificar.yml#github-actions"},
                "metadata": {
                    "invocationId": f"{recurso}/actions/runs/{os.environ['GITHUB_RUN_ID']}/attempts/{os.environ['GITHUB_RUN_ATTEMPT']}"
                },
            }
        }
    }
    args.salida.write_text(json.dumps(construccion, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
