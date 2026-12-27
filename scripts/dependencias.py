"""Caché del operador. El código del proyecto nunca se ejecuta en este proceso."""
import base64
import concurrent.futures
import contextlib
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import time
from urllib.error import HTTPError, URLError
from urllib.request import HTTPRedirectHandler, build_opener

LIMITE = 128 * 1024 ** 2
NPM = re.compile(r"https://registry\.npmjs\.org/(?:@[\w.-]+/)?[\w.-]+/-/[\w.+-]+\.tgz", re.ASCII)
LOCKS = ("npm-shrinkwrap.json", "package-lock.json")
CONFIG = {"package.json", *LOCKS, ".npmrc", "pom.xml", "gradle.properties", "gradle.lockfile",
          "gradle-wrapper.properties", "maven-wrapper.properties", "libs.versions.toml", "maven.config"}


class SinRedireccion(HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None


def descargar(url, destino, maximo=LIMITE):
    # Las únicas llamadas proceden de validadores de rutas de registros públicos.
    try:
        with build_opener(SinRedireccion()).open(url, timeout=25) as respuesta, destino.open("wb") as out:
            while bloque := respuesta.read(131072):
                maximo -= len(bloque)
                if maximo < 0:
                    raise ValueError("La dependencia supera el tamaño permitido.")
                out.write(bloque)
    except HTTPError as error:
        if error.code == 404:
            raise FileNotFoundError("El origen ya no ofrece esta versión.") from None
        raise ValueError(f"El registro autorizado respondió HTTP {error.code}.") from None
    except URLError:
        raise ValueError("No se pudo acceder al registro autorizado.") from None


def sha(ruta, algoritmo="sha256"):
    digest = hashlib.new(algoritmo)
    with ruta.open("rb") as datos:
        while bloque := datos.read(131072):
            digest.update(bloque)
    return digest.hexdigest()


@contextlib.contextmanager
def exclusivo(raiz):
    """El SO libera el bloqueo al terminar el proceso, incluso tras un reinicio."""
    raiz.mkdir(parents=True, exist_ok=True)
    with (raiz / "worker.lock").open("a+b") as archivo:
        if os.name == "nt":
            import msvcrt
            while True:
                try:
                    archivo.seek(0)
                    msvcrt.locking(archivo.fileno(), msvcrt.LK_NBLCK, 1)
                    break
                except OSError:
                    time.sleep(.3)
        else:
            import fcntl
            fcntl.flock(archivo, fcntl.LOCK_EX)
        for parcial in raiz.glob("*.part"):
            parcial.unlink()
        yield


def podar(raiz, cuota):
    entradas = sorted(raiz.glob("*/*.cache"), key=lambda p: p.stat().st_mtime_ns)
    total = sum(p.stat().st_size for p in entradas)
    for archivo in entradas:
        if total <= cuota:
            break
        total -= archivo.stat().st_size
        archivo.unlink()


def atomico(raiz, destino, escribir):
    destino.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(dir=raiz, suffix=".part", delete=False) as salida:
        temporal = Path(salida.name)
    try:
        escribir(temporal)
        os.replace(temporal, destino)
    finally:
        temporal.unlink(missing_ok=True)


def manifiestos(espacio):
    for directorio, carpetas, archivos in os.walk(espacio):
        carpetas[:] = sorted(set(carpetas) - {".git", "node_modules", ".gradle", ".eeasa-runtime", "target", "dist"})
        for nombre in sorted(archivos):
            if nombre in CONFIG or nombre.endswith((".gradle", ".gradle.kts")):
                yield Path(directorio) / nombre


def paquetes(lock):
    datos = json.loads(lock.read_text(encoding="utf-8-sig"))
    if datos.get("lockfileVersion") not in (2, 3) or not isinstance(datos.get("packages"), dict):
        raise ValueError("Se necesita un lockfile npm v2 o v3 con packages.")
    for ruta, item in datos["packages"].items():
        if "node_modules/" not in ruta or item.get("inBundle"):
            continue
        url = item.get("resolved", "")
        if item.get("link") and url and not re.search(r"(^/|\\|:|(?:^|/)\.\.(?:/|$))", url):
            continue
        if not NPM.fullmatch(url) or "/../" in url:
            raise ValueError("npm requiere un paquete sin origen autorizado. Git, URL externas y registros privados no habilitados.")
        sri = item.get("integrity", "").split("-", 1)
        if len(sri) != 2 or sri[0] not in ("sha512", "sha384", "sha256"):
            raise ValueError("Dependencia npm sin integridad SHA-256 o superior en el lockfile.")
        try:
            digest = base64.b64decode(sri[1], validate=True).hex()
            if len(digest) != hashlib.new(sri[0]).digest_size * 2:
                raise ValueError()
        except ValueError:
            raise ValueError("Integridad npm mal formada.") from None
        yield (url, sri[0], digest)


def contenido(raiz, algoritmo, digest):
    return raiz / "npm" / "_cacache" / "content-v2" / algoritmo / digest[:2] / digest[2:4] / digest[4:]


def registrar(traza, url, algoritmo, digest, reutilizado):
    if traza is None:
        return
    recurso = {"uri": url, "algoritmo": algoritmo, "huella": digest, "reutilizado": reutilizado}
    traza["recursos"].append(recurso)


def preparar_npm(raiz, copia, semilla, requeridos, avisar, traza=None):
    def obtener(par):
        url, algoritmo, digest = par
        clave = hashlib.sha256((url + digest).encode()).hexdigest()
        entrada = raiz / "npm" / (clave + ".cache")
        descarga = False
        if not entrada.is_file() or sha(entrada, algoritmo) != digest:
            def proveer(temporal):
                nonlocal descarga
                anterior = contenido(semilla, algoritmo, digest) if semilla else None
                if anterior and anterior.is_file() and sha(anterior, algoritmo) == digest:
                    shutil.copyfile(anterior, temporal)
                else:
                    descarga = True
                    try:
                        descargar(url, temporal)
                    except FileNotFoundError:
                        raise ValueError("Una versión de npm ya no está disponible en el registro.") from None
                if sha(temporal, algoritmo) != digest:
                    raise ValueError("Falló la verificación de integridad de un paquete npm.")
            atomico(raiz, entrada, proveer)
        entrada.touch()
        return descarga, url, algoritmo, digest, entrada

    total = len(requeridos)
    avisar(f"npm · {total} paquetes requeridos por los lockfiles.")
    descargas = 0
    with concurrent.futures.ThreadPoolExecutor(max_workers=6) as pool:
        for i, (nuevo, url, algoritmo, digest, entrada) in enumerate(pool.map(obtener, requeridos), 1):
            destino = contenido(copia, algoritmo, digest)
            if not destino.is_file():
                destino.parent.mkdir(parents=True, exist_ok=True)
                shutil.copyfile(entrada, destino)
            registrar(traza, url, algoritmo, digest, not nuevo)
            descargas += nuevo
            if i % max(25, total // 10) == 0 or i == total:
                avisar(f"npm · {i}/{total} verificados · {i-descargas} reutilizados · {descargas} descargados.")
    return descargas


def preparar(espacio, job, imagen, semilla, raiz, cuota, avisar, validar, traza=None):
    inicio = time.monotonic()
    archivos = list(manifiestos(espacio))
    java = [p for p in archivos if p.name in ("pom.xml", "build.gradle", "build.gradle.kts",
                                              "settings.gradle", "settings.gradle.kts")]
    comando = job["comando"]
    npm = bool(re.search(r"\b(?:npm|npx)\b", comando))
    for archivo in archivos:
        if archivo.name == "package.json":
            paquete = json.loads(archivo.read_text(encoding="utf-8-sig"))
            npm |= any(paquete.get(k) for k in ("dependencies", "devDependencies", "optionalDependencies", "peerDependencies"))
    locks = [p for p in archivos if p.name in LOCKS and
             (p.name == LOCKS[0] or not p.with_name(LOCKS[0]).exists())]
    if traza is not None:
        traza.update(recursos=[], parcial=False, gestores=[])
        if npm:
            traza["gestores"].append("npm")
        if any(p.name == "pom.xml" for p in java):
            traza["gestores"].append("maven")
        if any(p.name != "pom.xml" for p in java):
            traza["gestores"].append("gradle")
    if not npm and not java:
        return None
    if npm and not locks:
        raise ValueError("Falta package-lock.json o npm-shrinkwrap.json para ejecutar npm ci.")
    if not npm:
        locks = []
    huella = hashlib.sha256(b"consta-preparacion-v2")
    meta = json.loads(subprocess.check_output(["docker", "image", "inspect", imagen], timeout=15))[0]
    # El ID inmutable incluye las capas con las versiones de cada herramienta.
    for valor in (meta["Id"], meta["Os"], meta["Architecture"], comando, str(job.get("proyecto", job["id"]))):
        huella.update(valor.encode() + b"\0")
    for archivo in archivos:
        huella.update(archivo.relative_to(espacio).as_posix().encode() + b"\0" + sha(archivo).encode())
        if archivo.name == ".npmrc" and npm:
            for linea in archivo.read_text(encoding="utf-8-sig").splitlines():
                if linea.strip() and not re.fullmatch(
                        r"[;#].*|(?:legacy-peer-deps|strict-peer-deps|install-links|fund|audit|engine-strict)\s*=\s*(?:true|false)"
                        r"|registry\s*=\s*https://registry\.npmjs\.org/?", linea.strip()):
                    raise ValueError("Configuración .npmrc no admitida durante la preparación controlada.")
    if traza is not None:
        traza["plan"] = huella.hexdigest()
    copia = espacio.parent / "dependencias"
    copia.mkdir()
    requeridos = sorted({par for lock in locks for par in paquetes(lock)})
    marca = raiz / "planes" / (huella.hexdigest() + ".cache")
    if npm:
        with exclusivo(raiz):
            try:
                nuevos = preparar_npm(raiz, copia, semilla, requeridos, avisar, traza)
                reutilizar = not nuevos and marca.is_file() and marca.read_bytes() == huella.digest()
                if reutilizar:
                    marca.touch()
            finally:
                podar(raiz, cuota)
        if reutilizar:
            avisar("Preparación npm reutilizada tras comprobar los contenidos.")
        else:
            avisar("Validando npm ci sin red ni scripts de instalación.")
            validar(espacio, locks)
            with exclusivo(raiz):
                atomico(raiz, marca, lambda p: p.write_bytes(huella.digest()))
                podar(raiz, cuota)
    if java:
        from dependencias_java import preparar_java
        preparar_java(espacio, java, imagen, raiz, copia, semilla, avisar, comando, cuota, traza)
    avisar(f"Dependencias preparadas en {time.monotonic()-inicio:.1f} s · huella {huella.hexdigest()[:12]}.")
    return copia
