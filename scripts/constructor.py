"""Worker del servidor. El comando del proyecto se ejecuta únicamente en Docker."""
import argparse
import shlex
import dependencias
import entornos
import hashlib
import json
import os
import re
import shutil
import stat
import subprocess
import tarfile
import tempfile
import threading
import time
import uuid
import zipfile
from datetime import datetime, timezone
from pathlib import Path, PurePosixPath
from urllib.parse import urlencode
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


def empaquetar(espacio, salidas, entrega, destinos=None):
    emitidas = []
    escritos = set()
    peso = 0
    with zipfile.ZipFile(entrega, "w", compression=zipfile.ZIP_DEFLATED) as zip_:
        for valor in salidas.splitlines():
            raiz, prefijo = destinos[valor] if destinos else (espacio, "")
            ruta = ruta_relativa(valor[len(prefijo)+1:] if prefijo else valor)
            if ruta.parts[0] == ".eeasa-runtime":
                raise ValueError("Las dependencias temporales no son productos de salida.")
            candidato = raiz
            for parte in ruta.parts:
                candidato = candidato / parte
                if candidato.is_symlink() or en_reparse(candidato):
                    raise ValueError("Hay un enlace en una ruta de salida.")
            if not candidato.exists():
                raise ValueError(f"Falta la salida {valor}.")
            encontrados = recorrer(candidato) if candidato.is_dir() else (candidato,)
            total_anterior = len(escritos)
            for archivo in encontrados:
                nombre = (prefijo + "/" if prefijo else "") + archivo.relative_to(raiz).as_posix()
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
            emitidas.append(valor)
    if not escritos or entrega.stat().st_size > MAX_ENTREGA:
        raise ValueError("La entrega está vacía o supera el tamaño permitido.")
    return emitidas


def huella_archivo(ruta):
    digest = hashlib.sha256()
    with ruta.open("rb") as archivo:
        for bloque in iter(lambda: archivo.read(65536), b""):
            digest.update(bloque)
    return digest.hexdigest()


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


def preparar_volumen(nombre, espacio, cache):
    """Transferir en bloque. Docker conserva en Linux la copia de trabajo de este único job."""
    def propietario(entrada):
        if entrada.name == "proyecto/.eeasa-runtime/npm/_logs":
            return None
        if not (entrada.isfile() or entrada.isdir()):
            raise ValueError("La fuente o la caché contiene una entrada especial.")
        entrada.uid = entrada.gid = 1000
        entrada.uname = entrada.gname = ""
        entrada.mode |= 0o700 if entrada.isdir() else 0o600
        return entrada

    with tempfile.TemporaryFile(dir=espacio.parent) as archivo:
        with tarfile.open(fileobj=archivo, mode="w") as tar:
            tar.add(espacio, "proyecto", filter=propietario)
            if cache:
                runtime = tarfile.TarInfo("proyecto/.eeasa-runtime")
                runtime.type = tarfile.DIRTYPE
                tar.addfile(propietario(runtime))
                for carpeta in ("gradle", "npm", ".m2"):
                    origen = cache / carpeta
                    if origen.is_dir():
                        tar.add(origen, "proyecto/.eeasa-runtime/" + carpeta, filter=propietario)
        archivo.seek(0)
        subprocess.run(["docker", "cp", "-a", "-", nombre + ":/trabajo"], stdin=archivo,
                       capture_output=True, check=True, timeout=120)


def recuperar_salidas(nombre, salidas, destino):
    """Leer únicamente los productos autorizados del contenedor detenido, sin extraer enlaces."""
    destino.mkdir()
    total = 0
    cantidad = 0
    for valor in salidas.splitlines():
        raiz = ruta_relativa(valor)
        if raiz.parts[0] == ".eeasa-runtime":
            raise ValueError("Las dependencias temporales no son productos de salida.")
        origen = f"{nombre}:/trabajo/proyecto/{raiz}"
        with subprocess.Popen(["docker", "cp", origen, "-"], stdout=subprocess.PIPE,
                              stderr=subprocess.DEVNULL) as proceso:
            limite = threading.Timer(90, proceso.kill)
            limite.start()
            try:
                with tarfile.open(fileobj=proceso.stdout, mode="r|") as tar:
                    for entrada in tar:
                        ruta = ruta_relativa(entrada.name)
                        if ruta.parts[0] != raiz.name or not (entrada.isfile() or entrada.isdir()):
                            raise ValueError("Salida fuera de la ruta autorizada o con enlaces.")
                        cantidad += 1
                        total += entrada.size
                        if cantidad > 20000 or total > MAX_EXPANSION:
                            raise ValueError("Demasiados archivos o volumen de salida.")
                        if entrada.isfile():
                            archivo = destino / raiz.parent / ruta
                            archivo.parent.mkdir(parents=True, exist_ok=True)
                            with tar.extractfile(entrada) as datos, archivo.open("xb") as salida:
                                copiar(datos, salida, entrada.size)
                if proceso.wait(timeout=10) != 0:
                    raise ValueError("No se pudo recuperar una de las salidas configuradas.")
            except tarfile.TarError as error:
                raise ValueError(f"Falta la salida {valor} o no se pudo leer.") from error
            finally:
                limite.cancel()
                if proceso.poll() is None:
                    proceso.kill()


def ejecutar(espacio, comando, imagen, cache=None, red="none", salidas=None, progreso=None):
    nombre = "eeasa-build-" + uuid.uuid4().hex
    if red != "none":
        raise ValueError("La compilación requiere --red none.")
    volumen = os.name == "nt" and salidas is not None
    if hasattr(os, "getuid") and os.getuid() == 0:
        uid, gid = (int(valor) for valor in uid_sandbox().split(":"))
        os.chown(espacio, uid, gid)
        for archivo in espacio.rglob("*"):
            os.chown(archivo, uid, gid, follow_symlinks=False)
    trabajo = "/trabajo/proyecto" if volumen else "/trabajo"
    runtime = trabajo + "/.eeasa-runtime"
    base = ["docker", "create", "--name", nombre, "--pull", "never", "--network", red,
            "--user", uid_sandbox(), "--cap-drop", "ALL", "--security-opt", "no-new-privileges",
            "--read-only", "--memory", "2g", "--cpus", "2", "--pids-limit", "160",
            "--tmpfs", "/tmp:rw,nosuid,nodev,size=512m", "--workdir", trabajo,
            "--env", "HOME=" + runtime, "--env", "GRADLE_USER_HOME=" + runtime + "/gradle",
            "--env", "MAVEN_OPTS=-Duser.home=" + runtime + " -Dmaven.repo.local=" + runtime + "/.m2/repository",
            "--env", "npm_config_cache=" + runtime + "/npm", "--env", "CI=true"]
    if red == "none":
        # Evitar reintentos de npm contra un registro inaccesible en el contenedor aislado.
        base += ["--env", "npm_config_offline=true"]
    if volumen:
        base += ["--volume", "/trabajo"]
    else:
        base += montaje(espacio, trabajo)
        if cache:
            base += montaje(cache, "/semilla-eeasa", True)
    preparar = (
        'mkdir -p "$HOME"; '
        'for carpeta in gradle npm .m2; do '
        'if [ -d "/semilla-eeasa/$carpeta" ]; then cp -R "/semilla-eeasa/$carpeta" "$HOME/"; fi; '
        'done; exec bash -euo pipefail -c "$1"'
    )
    try:
        subprocess.run(base + ["--entrypoint", "bash", imagen, "-euo", "pipefail", "-c", preparar, "compilar", comando],
                       capture_output=True, timeout=45, check=True)
        if volumen:
            preparar_volumen(nombre, espacio, cache)
        if progreso:
            progreso.etapa("COMPILACION", "Inicio del comando de compilación.")
        codigo, salida = compilar(nombre, progreso)
        if progreso:
            progreso.terminar_comando(codigo, salida)
        if codigo == 0 and volumen and salidas:
            if progreso:
                progreso.etapa("SALIDAS", "Recuperación de las salidas configuradas.")
            recuperar_salidas(nombre, salidas, espacio.parent / "salidas")
        return codigo, salida
    finally:
        subprocess.run(["docker", "rm", "-fv", nombre], capture_output=True, timeout=30)


def compilar(nombre, progreso):
    salida = bytearray()
    truncada = False
    proceso = subprocess.Popen(["docker", "start", "-a", nombre],
                               stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)

    def leer():
        nonlocal truncada
        for bloque in iter(lambda: proceso.stdout.read1(4096), b""):
            salida.extend(bloque)
            if progreso:
                progreso.actualizar(salida)
            if len(salida) > MAX_LOG:
                del salida[:-MAX_LOG]
                truncada = True

    colector = threading.Thread(target=leer, daemon=True)
    colector.start()
    try:
        codigo = proceso.wait(timeout=MAX_TIEMPO)
    except subprocess.TimeoutExpired:
        codigo = 124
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
    fuentes = list(manifiestos_spring_angular(espacio))
    if not fuentes:
        return None
    catalogadores = "javascript-lock-cataloger"
    if spring_angular or any(p.name in ("pom.xml", "gradle.lockfile") for p in fuentes):
        catalogadores += ",java-pom-cataloger,java-gradle-lockfile-cataloger"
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


def imagen_id(imagen):
    try:
        return subprocess.check_output(
            ["docker", "image", "inspect", "--format", "{{.Id}}", imagen],
            stderr=subprocess.DEVNULL, timeout=10, text=True).strip()
    except (OSError, subprocess.SubprocessError):
        return ""


class Servicio:
    def __init__(self, url, secreto):
        if len(secreto) < 32:
            raise ValueError("Define VERIFICADOR_CONSTRUCTOR_TOKEN en el proceso del constructor.")
        self.url = url.rstrip("/")
        self.secreto = secreto
        self.http = build_opener(SinRedireccion())

    def peticion(self, ruta, metodo="GET", reclamo=None, datos=None, contenido=None, longitud=None, timeout=150):
        headers = {"Authorization": f"Bearer {self.secreto}"}
        if reclamo:
            headers["X-Reclamo"] = str(uuid.UUID(reclamo))
        if contenido:
            headers["Content-Type"] = contenido
            headers["Content-Length"] = str(longitud)
        return self.http.open(Request(self.url + ruta, data=datos, method=metodo, headers=headers), timeout=timeout)

    def reclamar(self, opciones=None):
        ruta = "/reclamar"
        if opciones and time.monotonic() >= getattr(self, "proximo_informe", 0):
            ruta += "?" + urlencode({"imagenNpm": imagen_id(opciones.imagen),
                                     "imagenJava": imagen_id(opciones.imagen_java)})
            self.proximo_informe = time.monotonic() + 60
        with self.peticion(ruta, "POST") as respuesta:
            return None if respuesta.status == 204 else json.load(respuesta)

    def progreso(self, job, etapa, bitacora):
        campos = {"etapa": etapa}
        if bitacora:
            campos["bitacora"] = bitacora
        datos = urlencode(campos).encode("ascii")
        ruta = f"/{uuid.UUID(job['id'])}/progreso"
        with self.peticion(ruta, "POST", job["reclamo"], datos, "application/x-www-form-urlencoded",
                           len(datos), timeout=3):
            pass

    def fuente(self, job, destino):
        id_ = str(uuid.UUID(job["id"]))
        with self.peticion(f"/{id_}/fuente", reclamo=job["reclamo"]) as remoto, destino.open("wb") as local:
            copiar(remoto, local, MAX_FUENTE)

    def publicar(self, job, bitacora, entrega=None, sbom=None, recibo=None):
        id_ = str(uuid.UUID(job["id"]))
        frontera = "eeasa-" + uuid.uuid4().hex
        prefijo = (f"--{frontera}\r\nContent-Disposition: form-data; name=\"bitacora\"\r\n"
                   "Content-Type: text/plain; charset=UTF-8\r\n\r\n").encode() + bitacora.encode("utf-8") + b"\r\n"
        partes = []
        for campo, valor in (recibo or {}).items():
            if campo == "ejecucion":
                partes.append((campo, valor, "application/json"))
                continue
            prefijo += (f'--{frontera}\r\nContent-Disposition: form-data; name="{campo}"\r\n\r\n'
                        f'{valor}\r\n').encode("ascii")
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


class Progreso:
    """Una sola secuencia de avisos. Los fallos de telemetría no interrumpen el trabajo."""

    def __init__(self, servicio, job, bitacora):
        self.servicio = servicio
        self.job = job
        self.bitacora = bitacora
        self.fase = "DESCARGA"
        self.salida = b""
        self.cambio = threading.Event()
        self.fin = threading.Event()
        self.hilo = threading.Thread(target=self.informar, daemon=True)

    def etapa(self, fase, mensaje):
        self.bitacora.append(evento(mensaje))
        self.fase = fase
        self.cambio.set()

    def actualizar(self, salida):
        self.salida = bytes(salida[-12000:])

    def terminar_comando(self, codigo, salida):
        self.salida = b""
        if salida:
            self.bitacora.append(salida.rstrip())
        self.bitacora.append(evento(f"Código de salida de la compilación: {codigo}."))

    def informar(self):
        anterior = None
        while True:
            self.cambio.wait(4)
            self.cambio.clear()
            ultimo = self.fin.is_set()
            fase = self.fase
            texto = "\n".join(self.bitacora)
            if fase == "COMPILACION" and self.salida:
                texto += "\n" + self.salida.decode("utf-8", "replace")
            texto = texto[-16000:]
            try:
                self.servicio.progreso(self.job, fase, texto if texto != anterior else None)
                anterior = texto
            except OSError:
                pass
            if ultimo:
                return

    def __enter__(self):
        self.hilo.start()
        return self

    def __exit__(self, *error):
        self.fin.set()
        self.cambio.set()
        self.hilo.join(timeout=4)


def validar_npm(espacio, locks, imagen):
    # Una copia desechable evita instalar node_modules o alterar fuentes de la compilación.
    prueba = espacio.parent / "validacion"
    for archivo in dependencias.manifiestos(espacio):
        destino = prueba / archivo.relative_to(espacio)
        destino.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(archivo, destino)
    try:
        pasos = ["(cd -- " + shlex.quote(lock.parent.relative_to(espacio).as_posix()) +
                 " && npm ci --offline --dry-run --ignore-scripts --no-audit --no-fund --registry=https://registry.npmjs.org/)"
                 for lock in locks]
        codigo, _ = ejecutar(prueba, " && ".join(pasos), imagen, salidas="")
        if codigo:
            raise ValueError("npm ci offline falló. Revisa compatibilidad del lockfile, dependencias locales y versión de npm.")
    finally:
        shutil.rmtree(prueba)


def guardar_ejecucion(base, modulos):
    # Acotar el conjunto antes de enviarlo. La falta de cobertura queda explícita.
    restante = 900 * 1024
    for modulo in modulos:
        # Las solicitudes repetidas de un mismo objeto (HEAD/GET) conservan una identidad.
        unicos = {}
        for recurso in modulo["recursos"]:
            clave = (recurso["uri"], recurso["algoritmo"], recurso["huella"])
            unicos.setdefault(clave, recurso)
        recursos = modulo["recursos"] = list(unicos.values())
        for indice, recurso in enumerate(recursos):
            restante -= len(json.dumps(recurso)) + 2
            if restante < 0:
                modulo["parcial"] = True
                del recursos[indice:]
                break
    archivo = base / "ejecucion.json"
    archivo.write_text(json.dumps(modulos, separators=(",", ":")), encoding="utf-8")
    return archivo


def compilar_modulo(tarea, espacio, args, progreso, spring_angular, modulos):
    imagen = args.imagen_java if spring_angular else args.imagen
    cache = (args.cache_java or args.cache) if spring_angular else args.cache
    if not tarea.get("autorizacion") and not tarea.get("entorno") and not spring_angular and re.search(r"\b(?:gradlew?|mvnw?)\b", tarea["comando"]):
        imagen = args.imagen_java
        cache = args.cache_java or args.cache
    gestor = getattr(args, "gestor", None)
    # Las vinculaciones anteriores conservan el perfil y la etiqueta del lanzador.
    id_entorno = tarea.get("entorno") or (gestor and next(
        (i for i in gestor.plan if entornos.etiqueta(i) == imagen), None))
    if id_entorno:
        imagen = entornos.etiqueta(id_entorno)
        digest = entornos.identificar(imagen)
        if not digest:
            item = gestor.plan.get(id_entorno)
            if not item:
                gestor.sincronizar()
                item = gestor.plan.get(id_entorno)
            if not item:
                raise ValueError("Entorno no disponible en el catálogo.")
            digest = gestor.asegurar(item, lambda estado: progreso.etapa(
                "PREPARACION", f"Entorno {id_entorno} · {estado.lower()}"))
        if tarea.get("autorizacion") and digest != tarea.get("imagenAutorizada"):
            raise ValueError("La imagen recuperada cambió. Revisa la autorización antes de firmar.")
        imagen = digest
    elif tarea.get("autorizacion"):
        if not tarea.get("imagenAutorizada") or imagen_id(imagen) != tarea["imagenAutorizada"]:
            raise ValueError("La imagen del constructor cambió. Revisa la autorización.")
        imagen = tarea["imagenAutorizada"]
    raiz = getattr(args, "dependencias", Path.home() / ".consta" / "dependencias")
    traza = {"directorio": tarea.get("directorio", ""), "imagen": imagen, "red": args.red,
             "sha256Comando": hashlib.sha256(tarea["comando"].encode()).hexdigest(),
             "sha256Salidas": hashlib.sha256(tarea["salidas"].encode()).hexdigest()}
    cache = dependencias.preparar(
        espacio, tarea, imagen, cache, raiz, getattr(args, "cuota_mib", 4096) * 1024 ** 2,
        lambda mensaje: progreso.etapa("PREPARACION", mensaje),
        lambda *datos: validar_npm(*datos, imagen), traza)
    codigo, _ = ejecutar(espacio, tarea["comando"], imagen, cache, args.red, tarea["salidas"], progreso)
    if codigo != 0:
        raise ValueError("Falló la compilación sin red de " + tarea.get("nombre","la entrega") + ".")
    modulos.append(traza)
    return imagen



def procesar(servicio, job, args):
    with tempfile.TemporaryDirectory(prefix="eeasa-worker-", dir=args.trabajo) as temporal:
        base = Path(temporal)
        espacio = base / "fuente"
        espacio.mkdir()
        fuente = base / "fuente.zip"
        entrega = base / "entrega.zip"
        bitacora = []
        sbom = None
        sha_sbom = None
        spring_angular = job.get("perfil") == "spring-angular"
        imagen = args.imagen_java if spring_angular else args.imagen
        cache = (args.cache_java or args.cache) if spring_angular else args.cache
        try:
            with Progreso(servicio, job, bitacora) as progreso:
                progreso.etapa("DESCARGA", "Descarga del código fuente de la revisión.")
                servicio.fuente(job, fuente)
                sha_fuente = huella_archivo(fuente)
                descomprimir(fuente, espacio)
                progreso.etapa("MANIFIESTOS", "Lectura de los manifiestos para el SBOM.")
                try:
                    sbom = sbom_workspace(espacio, base, args.syft, spring_angular)
                    if sbom is not None:
                        sha_sbom = huella_archivo(sbom)
                except (OSError, AttributeError, ValueError, subprocess.SubprocessError):
                    bitacora.append(evento("Syft no pudo catalogar los manifiestos del repositorio."))
                progreso.etapa("PREPARACION", "Preparación de dependencias sin scripts npm.")
                destinos = {}
                modulos = []
                if job.get("componentes"):
                    imagenes = []
                    for indice, componente in enumerate(job["componentes"]):
                        progreso.etapa("PREPARACION", f"{indice+1}/{len(job['componentes'])} · {componente['nombre']} · {componente['entorno']}")
                        modulo = base / str(indice) / "fuente"
                        modulo.parent.mkdir()
                        carpeta = componente["directorio"]
                        origen = espacio / ruta_relativa(carpeta) if carpeta else espacio
                        if not origen.is_dir():
                            raise ValueError("No existe el directorio de " + componente["nombre"])
                        shutil.copytree(origen, modulo)
                        tarea = dict(componente, id=job["id"], proyecto=job["proyecto"])
                        if job.get("autorizacion"):
                            tarea.update(autorizacion=job["autorizacion"], imagenAutorizada=job["huellas"][indice])
                        digest = compilar_modulo(tarea, modulo, args, progreso, not componente["entorno"].startswith("node"), modulos)
                        imagenes.append(digest)
                        for salida in componente["salidas"].splitlines():
                            nombre = carpeta + "/" + salida if carpeta else salida
                            destinos[nombre] = (modulo.parent / "salidas" if os.name=="nt" else modulo, carpeta)
                    imagen = "sha256:" + hashlib.sha256("\n".join(imagenes).encode()).hexdigest()
                    if job.get("autorizacion") and imagen != job["imagenAutorizada"]:
                        raise ValueError("El conjunto de imágenes no coincide con la autorización.")
                else:
                    imagen = compilar_modulo(job, espacio, args, progreso, spring_angular, modulos)
                progreso.etapa("EMPAQUETADO", "Empaquetado de las salidas configuradas.")
                emitidas = empaquetar(base / "salidas" if os.name == "nt" else espacio, job["salidas"], entrega, destinos)
                recibo = {
                    "trabajo": str(uuid.UUID(job["id"])),
                    "sha256Fuente": sha_fuente,
                    "sha256Producto": huella_archivo(entrega),
                    "sha256Salidas": hashlib.sha256("\n".join(emitidas).encode("utf-8")).hexdigest(),
                }
                if sha_sbom is not None:
                    recibo["sha256SbomWorkspace"] = sha_sbom
                    recibo["momentoSbom"] = "antes-del-comando"
                if job.get("autorizacion"):
                    recibo.update(imagen=imagen, autorizacion=job["autorizacion"],
                                  ejecucion=guardar_ejecucion(base, modulos))
                progreso.etapa("ENVIO", "Entrega preparada para el verificador.")
        except (OSError, ValueError, TypeError, AttributeError, subprocess.SubprocessError, zipfile.BadZipFile) as error:
            # Registrar el tipo de fallo sin copiar URLs firmadas ni rutas privadas del host.
            detalle = str(error) if isinstance(error, ValueError) else type(error).__name__
            bitacora.append(evento("No se pudo producir la entrega. " + detalle))
            servicio.publicar(job, "\n".join(bitacora))
            return
        servicio.publicar(job, "\n".join(bitacora), entrega, sbom, recibo)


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
    parser.add_argument("--dependencias", type=Path, default=Path.home() / ".consta" / "dependencias")
    parser.add_argument("--cuota-mib", type=int, default=4096)
    parser.add_argument("--red", choices=["none"], default="none")
    parser.add_argument("--syft", default=os.environ.get("VERIFICADOR_HERRAMIENTAS_SYFT", "syft"))
    args = parser.parse_args()
    syft_local = shutil.which(args.syft)
    if syft_local:
        args.syft = str(Path(syft_local).resolve())
    if args.trabajo is not None:
        args.trabajo.mkdir(parents=True, exist_ok=True)
    servicio = Servicio(args.api, os.environ.get("VERIFICADOR_CONSTRUCTOR_TOKEN", ""))
    args.gestor = entornos.Gestor(servicio)
    threading.Thread(target=args.gestor.ejecutar, name="catalogo", daemon=True).start()
    print(f"Constructor EEASA preparado con {args.imagen}.", flush=True)
    while True:
        try:
            trabajo = servicio.reclamar(args)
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
