"""Worker del servidor. El comando del proyecto se ejecuta únicamente en Docker."""
import argparse
import json
import os
import re
import shutil
import stat
import subprocess
import tempfile
import threading
import time
import uuid
import zipfile
from datetime import datetime, timezone
from pathlib import Path, PurePosixPath
from urllib.request import Request, build_opener, HTTPRedirectHandler

MAX_FUENTE = 156 * 1024 * 1024
MAX_EXPANSION = 400 * 1024 * 1024
MAX_ENTREGA = 150 * 1024 * 1024
MAX_LOG = 256 * 1024
MAX_SBOM = 2 * 1024 * 1024
MAX_MANIFIESTOS = 16 * 1024 * 1024
IMAGEN_JAVA = "eeasa-constructor:java17-node18"
MAX_TIEMPO = 12 * 60


class SinRedireccion(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def uid_sandbox():
    uid = os.getuid() if hasattr(os, "getuid") else 1000
    gid = os.getgid() if hasattr(os, "getgid") else 1000
    return f"{uid or 1000}:{gid or 1000}"


def ruta_relativa(nombre):
    normalizada = nombre.rstrip("/")
    if (not normalizada or normalizada.startswith("/") or "\\" in normalizada or ":" in normalizada
            or any(ord(x) < 32 for x in normalizada)):
        raise ValueError("Ruta inválida.")
    partes = normalizada.split("/")
    if any(not p or p in (".", "..") or p.endswith((".", " ")) or
           re.fullmatch(r"(CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])(\..*)?", p, re.I) for p in partes):
        raise ValueError("Ruta ambigua.")
    return PurePosixPath(normalizada)


def descomprimir(fuente, espacio):
    with zipfile.ZipFile(fuente) as zip_:
        info = zip_.infolist()
        if not info or len(info) > 16000 or sum(x.file_size for x in info) > MAX_EXPANSION:
            raise ValueError("El código fuente supera los límites de entrada.")
        raiz = ruta_relativa(info[0].filename).parts[0]
        usadas = set()
        for archivo in info:
            ruta = ruta_relativa(archivo.filename)
            if ruta.parts[0] != raiz or stat.S_ISLNK(archivo.external_attr >> 16):
                raise ValueError("El ZIP de fuente contiene rutas o enlaces no admitidos.")
            if len(ruta.parts) == 1:
                if not archivo.is_dir():
                    raise ValueError("El ZIP de GitHub debe contener una carpeta raíz.")
                continue
            subruta = "/".join(ruta.parts[1:])
            if subruta.split("/")[0] == ".eeasa-runtime" or subruta.casefold() in usadas:
                raise ValueError("Ruta reservada o ambigua.")
            usadas.add(subruta.casefold())
            destino = espacio.joinpath(*ruta.parts[1:])
            if archivo.is_dir():
                destino.mkdir(parents=True, exist_ok=True)
                continue
            destino.parent.mkdir(parents=True, exist_ok=True)
            with zip_.open(archivo) as entrada, destino.open("xb") as salida:
                copiar(entrada, salida, archivo.file_size)
            # Conservar el atributo ejecutable cuando el ZIP lo consigna.
            if archivo.external_attr >> 16 & 0o111:
                destino.chmod(destino.stat().st_mode | 0o111)


def copiar(entrada, salida, limite):
    cantidad = 0
    for bloque in iter(lambda: entrada.read(65536), b""):
        cantidad += len(bloque)
        if cantidad > limite:
            raise ValueError("El archivo supera su límite de tamaño.")
        salida.write(bloque)
    return cantidad


def empaquetar(espacio, salidas, entrega):
    escritos = set()
    peso = 0
    with zipfile.ZipFile(entrega, "w", compression=zipfile.ZIP_DEFLATED) as zip_:
        for valor in salidas.splitlines():
            ruta = ruta_relativa(valor)
            if ruta.parts[0] == ".eeasa-runtime":
                raise ValueError("Las dependencias temporales no son productos de salida.")
            candidato = espacio
            for parte in ruta.parts:
                candidato = candidato / parte
                if candidato.is_symlink() or en_reparse(candidato):
                    raise ValueError("Hay un enlace en una ruta de salida.")
            if not candidato.exists():
                raise ValueError(f"Falta la salida {valor}.")
            encontrados = recorrer(candidato) if candidato.is_dir() else (candidato,)
            total_anterior = len(escritos)
            for archivo in encontrados:
                nombre = archivo.relative_to(espacio).as_posix()
                ruta_relativa(nombre)
                if nombre.casefold() in escritos:
                    raise ValueError("Las salidas contienen rutas duplicadas.")
                escritos.add(nombre.casefold())
                if not archivo.is_file() or archivo.is_symlink() or en_reparse(archivo):
                    raise ValueError("Una salida no es un archivo regular.")
                peso += archivo.stat().st_size
                if peso > MAX_EXPANSION or len(escritos) > 10000:
                    raise ValueError("Demasiados archivos o volumen de salida.")
                zip_.write(archivo, nombre)
            if len(escritos) == total_anterior:
                raise ValueError(f"La salida {valor} está vacía.")
    if not escritos or entrega.stat().st_size > MAX_ENTREGA:
        raise ValueError("La entrega está vacía o supera el tamaño permitido.")


def en_reparse(ruta):
    return bool(getattr(ruta.lstat(), "st_file_attributes", 0) & 0x400) if ruta.exists() else False


def recorrer(carpeta):
    pendientes = [carpeta]
    revisados = 0
    while pendientes:
        with os.scandir(pendientes.pop()) as entradas:
            for entrada in entradas:
                archivo = Path(entrada.path)
                revisados += 1
                if revisados > 20000:
                    raise ValueError("Demasiadas entradas en un directorio de salida.")
                if entrada.is_symlink() or en_reparse(archivo):
                    raise ValueError("La salida contiene enlaces no admitidos.")
                if entrada.is_dir(follow_symlinks=False):
                    pendientes.append(archivo)
                elif entrada.is_file(follow_symlinks=False):
                    yield archivo
                else:
                    raise ValueError("La salida contiene un archivo especial.")


def montaje(origen, destino, lectura=False):
    origen = str(origen.resolve())
    if "," in origen or "\n" in origen:
        raise ValueError("La ruta de trabajo no es apta para un bind de Docker.")
    return ["--mount", f"type=bind,source={origen},destination={destino}" + (",readonly" if lectura else "")]


def ejecutar(espacio, comando, imagen, cache=None, red="none"):
    nombre = "eeasa-build-" + uuid.uuid4().hex
    if red != "none" and not re.fullmatch(r"eeasa-egreso-[a-z0-9-]{1,50}", red):
        raise ValueError("Usa una red de egreso dedicada del operador o el modo sin red.")
    if hasattr(os, "getuid") and os.getuid() == 0:
        # El ZIP ya fue validado y extraído sin enlaces. El contenedor nunca usa UID 0.
        uid, gid = (int(valor) for valor in uid_sandbox().split(":"))
        os.chown(espacio, uid, gid)
        for archivo in espacio.rglob("*"):
            os.chown(archivo, uid, gid, follow_symlinks=False)
    base = ["docker", "run", "--rm", "--name", nombre, "--pull", "never", "--network", red,
            "--user", uid_sandbox(), "--cap-drop", "ALL", "--security-opt", "no-new-privileges",
            "--read-only", "--memory", "2g", "--cpus", "2", "--pids-limit", "160",
            "--tmpfs", "/tmp:rw,nosuid,nodev,size=512m", "--workdir", "/trabajo"]
    base += montaje(espacio, "/trabajo")
    base += ["--env", "HOME=/trabajo/.eeasa-runtime", "--env", "GRADLE_USER_HOME=/trabajo/.eeasa-runtime/gradle",
             "--env", "MAVEN_OPTS=-Duser.home=/trabajo/.eeasa-runtime -Dmaven.repo.local=/trabajo/.eeasa-runtime/.m2/repository",
             "--env", "npm_config_cache=/trabajo/.eeasa-runtime/npm", "--env", "CI=true"]
    if cache:
        base += montaje(cache, "/semilla-eeasa", True)
    preparar = (
        'mkdir -p "$HOME"; '
        'for carpeta in gradle npm .m2; do '
        'if [ -d "/semilla-eeasa/$carpeta" ]; then cp -R "/semilla-eeasa/$carpeta" "$HOME/"; fi; '
        'done; exec bash -euo pipefail -c "$1"'
    )
    salida = bytearray()
    truncada = False
    proceso = subprocess.Popen(base + [imagen, "bash", "-euo", "pipefail", "-c", preparar, "compilar", comando],
                               stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)

    def leer():
        nonlocal truncada
        for bloque in iter(lambda: proceso.stdout.read(4096), b""):
            salida.extend(bloque)
            if len(salida) > MAX_LOG:
                del salida[:-MAX_LOG]
                truncada = True

    colector = threading.Thread(target=leer, daemon=True)
    colector.start()
    try:
        codigo = proceso.wait(timeout=MAX_TIEMPO)
    except subprocess.TimeoutExpired:
        codigo = 124
        subprocess.run(["docker", "rm", "-f", nombre], capture_output=True, timeout=20)
        proceso.kill()
        proceso.wait(timeout=10)
    finally:
        colector.join(timeout=5)
        proceso.stdout.close()
    detalle = salida.decode("utf-8", "replace")
    if truncada:
        detalle = "[Se omitió el comienzo de la salida de compilación por el límite de captura.]\n" + detalle
    if codigo == 124:
        detalle += "\nLa compilación superó el plazo del constructor."
    return codigo, detalle


def manifiestos_spring_angular(espacio):
    ignorar = {".git", ".eeasa-runtime", ".gradle", ".angular", "node_modules", "target", "build", "dist"}
    for directorio, carpetas, nombres in os.walk(espacio):
        carpetas[:] = sorted(set(carpetas) - ignorar)
        carpeta = Path(directorio)
        for nombre in sorted(nombres):
            if (nombre in {"pom.xml", "gradle.lockfile"} or
                    (nombre in {"package.json", "package-lock.json", "npm-shrinkwrap.json"}
                     and ("package-lock.json" in nombres or "npm-shrinkwrap.json" in nombres))):
                yield carpeta / nombre


def sbom_workspace(espacio, base, syft, spring_angular=False):
    manifiesto = espacio / "package.json"
    lock = espacio / "package-lock.json"
    catalogadores = "javascript-lock-cataloger"
    if spring_angular:
        fuentes = manifiestos_spring_angular(espacio)
        catalogadores += ",java-pom-cataloger,java-gradle-lockfile-cataloger"
    else:
        if not manifiesto.is_file() or not lock.is_file():
            return None
        if manifiesto.stat().st_size > MAX_SBOM or lock.stat().st_size > MAX_SBOM:
            raise ValueError("Los manifiestos superan el límite del escaneo.")
        if not json.loads(manifiesto.read_text(encoding="utf-8-sig")).get("workspaces"):
            return None
        fuentes = (manifiesto, lock)
    insumos = base / "manifiestos-workspace"
    insumos.mkdir()
    total = 0
    for cantidad, origen in enumerate(fuentes, 1):
        bytes_ = origen.stat().st_size
        total += bytes_
        if cantidad > 500 or bytes_ > MAX_SBOM or total > MAX_MANIFIESTOS:
            raise ValueError("Los manifiestos superan el límite del escaneo.")
        destino = insumos / origen.relative_to(espacio)
        destino.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(origen, destino)
    salida = base / "sbom.workspace.cdx.json"
    entorno = os.environ.copy()
    entorno.pop("VERIFICADOR_CONSTRUCTOR_TOKEN", None)
    entorno["SYFT_CHECK_FOR_APP_UPDATE"] = "false"
    entorno["SYFT_JAVA_USE_NETWORK"] = "false"
    entorno["SYFT_JAVA_USE_MAVEN_LOCAL_REPOSITORY"] = "false"
    subprocess.run([syft, "scan", "dir:" + str(insumos.resolve()),
                    "--override-default-catalogers", catalogadores,
                    "-o", "cyclonedx-json=" + str(salida.resolve())],
                   stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
                   timeout=90, check=True, env=entorno, cwd=base.resolve())
    if salida.stat().st_size > MAX_SBOM:
        raise ValueError("El SBOM supera el límite de evidencia.")
    bom = json.loads(salida.read_bytes())
    if bom.get("bomFormat") != "CycloneDX" or not bom.get("components"):
        raise ValueError("Syft no produjo componentes de los manifiestos del repositorio.")
    return salida


class Servicio:
    def __init__(self, url, secreto):
        if len(secreto) < 32:
            raise ValueError("Define VERIFICADOR_CONSTRUCTOR_TOKEN en el proceso del constructor.")
        self.url = url.rstrip("/")
        self.secreto = secreto
        self.http = build_opener(SinRedireccion())

    def peticion(self, ruta, metodo="GET", reclamo=None, datos=None, contenido=None, longitud=None):
        headers = {"Authorization": f"Bearer {self.secreto}"}
        if reclamo:
            headers["X-Reclamo"] = str(uuid.UUID(reclamo))
        if contenido:
            headers["Content-Type"] = contenido
            headers["Content-Length"] = str(longitud)
        return self.http.open(Request(self.url + ruta, data=datos, method=metodo, headers=headers), timeout=150)

    def reclamar(self):
        with self.peticion("/reclamar", "POST") as respuesta:
            return None if respuesta.status == 204 else json.load(respuesta)

    def fuente(self, job, destino):
        id_ = str(uuid.UUID(job["id"]))
        with self.peticion(f"/{id_}/fuente", reclamo=job["reclamo"]) as remoto, destino.open("wb") as local:
            copiar(remoto, local, MAX_FUENTE)

    def publicar(self, job, bitacora, entrega=None, sbom=None):
        id_ = str(uuid.UUID(job["id"]))
        frontera = "eeasa-" + uuid.uuid4().hex
        prefijo = (f"--{frontera}\r\nContent-Disposition: form-data; name=\"bitacora\"\r\n"
                   "Content-Type: text/plain; charset=UTF-8\r\n\r\n").encode() + bitacora.encode("utf-8") + b"\r\n"
        partes = []
        if entrega is not None:
            partes.append(("entrega", entrega, "application/zip"))
        if sbom is not None:
            partes.append(("sbomWorkspace", sbom, "application/json"))
        archivos = [
            ((f"--{frontera}\r\nContent-Disposition: form-data; name=\"{nombre}\"; filename=\"{ruta.name}\"\r\n"
              f"Content-Type: {tipo}\r\n\r\n").encode(), ruta)
            for nombre, ruta, tipo in partes
        ]
        cierre = (f"--{frontera}--\r\n").encode()
        longitud = len(prefijo) + len(cierre) + sum(len(h) + ruta.stat().st_size + 2 for h, ruta in archivos)

        def datos():
            yield prefijo
            for encabezado, ruta in archivos:
                yield encabezado
                with ruta.open("rb") as archivo:
                    yield from iter(lambda: archivo.read(65536), b"")
                yield b"\r\n"
            yield cierre

        with self.peticion(f"/{id_}/resultado", "POST", job["reclamo"], datos(),
                           f"multipart/form-data; boundary={frontera}", longitud):
            pass


def procesar(servicio, job, args):
    with tempfile.TemporaryDirectory(prefix="eeasa-worker-", dir=args.trabajo) as temporal:
        base = Path(temporal)
        espacio = base / "fuente"
        espacio.mkdir()
        fuente = base / "fuente.zip"
        entrega = base / "entrega.zip"
        bitacora = []
        sbom = None
        spring_angular = job.get("perfil") == "spring-angular"
        imagen = args.imagen_java if spring_angular else args.imagen
        cache = (args.cache_java or args.cache) if spring_angular else args.cache
        try:
            bitacora.append(evento("Descarga del código fuente de la revisión."))
            servicio.fuente(job, fuente)
            descomprimir(fuente, espacio)
            bitacora.append(evento("Lectura de los manifiestos para el SBOM."))
            try:
                sbom = sbom_workspace(espacio, base, args.syft, spring_angular)
            except (OSError, AttributeError, ValueError, subprocess.SubprocessError):
                bitacora.append(evento("Syft no pudo catalogar los manifiestos del repositorio."))
            bitacora.append(evento("Inicio del comando de compilación."))
            codigo, salida = ejecutar(espacio, job["comando"], imagen, cache, args.red)
            if salida:
                bitacora.append(salida.rstrip())
            bitacora.append(evento(f"Código de salida de la compilación: {codigo}."))
            if codigo != 0:
                servicio.publicar(job, "\n".join(bitacora))
                return
            bitacora.append(evento("Empaquetado de las salidas configuradas."))
            empaquetar(espacio, job["salidas"], entrega)
        except (OSError, ValueError, subprocess.SubprocessError, zipfile.BadZipFile) as error:
            # Registrar el tipo de fallo sin copiar URLs firmadas ni rutas privadas del host.
            detalle = str(error) if isinstance(error, ValueError) else type(error).__name__
            bitacora.append(evento("No se pudo producir la entrega. " + detalle))
            servicio.publicar(job, "\n".join(bitacora))
            return
        bitacora.append(evento("Entrega preparada para el verificador."))
        servicio.publicar(job, "\n".join(bitacora), entrega, sbom)


def evento(mensaje):
    return f"[{datetime.now(timezone.utc).isoformat(timespec='seconds')}] {mensaje}"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--api", default="http://127.0.0.1:8080/verificador-artefactos/api/constructor")
    parser.add_argument("--imagen", default=IMAGEN_JAVA)
    parser.add_argument("--imagen-java", default=IMAGEN_JAVA, help="Imagen para el perfil Spring Boot y Angular")
    parser.add_argument("--cache", type=Path)
    parser.add_argument("--cache-java", type=Path, help="Caché de solo lectura para el perfil Spring Boot y Angular")
    parser.add_argument("--trabajo", type=Path, help="Directorio del servidor para los archivos temporales de compilación")
    parser.add_argument("--red", default="none")
    parser.add_argument("--syft", default=os.environ.get("VERIFICADOR_HERRAMIENTAS_SYFT", "syft"))
    args = parser.parse_args()
    syft_local = shutil.which(args.syft)
    if syft_local:
        args.syft = str(Path(syft_local).resolve())
    if args.trabajo is not None:
        args.trabajo.mkdir(parents=True, exist_ok=True)
    servicio = Servicio(args.api, os.environ.get("VERIFICADOR_CONSTRUCTOR_TOKEN", ""))
    print(f"Constructor EEASA preparado con {args.imagen}.", flush=True)
    while True:
        try:
            trabajo = servicio.reclamar()
            if trabajo:
                print(f"Construcción {trabajo['id']}.", flush=True)
                procesar(servicio, trabajo, args)
            else:
                time.sleep(3)
        except (OSError, ValueError) as error:
            print(f"Constructor en espera tras {type(error).__name__}.", flush=True)
            time.sleep(10)


if __name__ == "__main__":
    main()
