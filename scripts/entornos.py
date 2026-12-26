"""Catálogo cerrado del worker. Ninguna receta ni ruta procede del proyecto compilado."""
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile
import threading
import time

VERSIONES = {18: "18.20.8", 20: "20.19.5", 22: "22.22.3", 24: "24.11.0"}
NODOS = {f"node{n}": f"node:{v}-bookworm-slim" for n, v in VERSIONES.items()}
JAVA = {f"java{j}-node{n}": (j, n) for j in (17, 21) for n in VERSIONES}
JAVA["gradle21-node22"] = (21, 22)
HERRAMIENTAS = {f"maven{j}": f"maven:3.9.11-eclipse-temurin-{j}" for j in (17, 21)}
HERRAMIENTAS.update(gradle17="gradle:8.3.0-jdk17", gradle21="gradle:8.14.3-jdk21")
INFRA = Path(__file__).resolve().parents[1] / "infra"
DIGEST = re.compile(r"sha256:[a-f0-9]{64}")


def etiqueta(id_):
    if id_ in HERRAMIENTAS:
        return HERRAMIENTAS[id_]
    if id_ in NODOS:
        return NODOS[id_]
    if id_ in JAVA:
        return "eeasa-constructor:" + id_
    raise ValueError("Entorno ajeno al catálogo.")


def docker(*args, timeout=900, entrada=None):
    return subprocess.run(["docker", *args], check=True, timeout=timeout, input=entrada,
                          stdout=subprocess.PIPE, stderr=subprocess.PIPE).stdout.decode("utf8", "replace").strip()


def identificar(nombre):
    try:
        valor = docker("image", "inspect", "--format", "{{.Id}}", nombre, timeout=15)
    except subprocess.CalledProcessError as error:
        if b"no such image" not in error.stderr.lower() and b"no such object" not in error.stderr.lower():
            raise
        return None
    if not DIGEST.fullmatch(valor):
        raise ValueError("Docker no devolvió la huella de imagen.")
    return valor


def receta(id_):
    if id_ == "java21-node22":
        return (INFRA / "overleaf.Dockerfile").read_bytes()
    jdk, node = JAVA[id_]
    gradle = "8.3.0" if jdk == 17 else "8.14.3"
    base = (INFRA / "constructor.Dockerfile").read_text(encoding="utf8")
    return (base.replace(NODOS["node18"], NODOS[f"node{node}"])
            .replace("eclipse-temurin-17", f"eclipse-temurin-{jdk}")
            .replace("gradle:8.3.0-jdk17", f"gradle:{gradle}-jdk{jdk}")).encode("utf8")


def checksum(archivo):
    sha = hashlib.sha256()
    with archivo.open("rb") as datos:
        for bloque in iter(lambda: datos.read(1024 * 1024), b""):
            sha.update(bloque)
    return sha.hexdigest()


class Gestor:
    def __init__(self, servicio, raiz=None):
        self.servicio = servicio
        self.raiz = raiz or Path.home() / ".consta" / "imagenes"
        self.lock = threading.Lock()
        self.verificados = set()
        self.siguiente = {}
        self.plan = {}

    def informar(self, item, estado, imagen=None, respaldo=False):
        datos = json.dumps(dict(estado=estado, imagen=imagen, respaldo=respaldo,
                                solicitud=item["solicitud"])).encode()
        with self.servicio.peticion("/entornos/" + item["id"], "POST", datos=datos,
                                    contenido="application/json", longitud=len(datos), timeout=10):
            pass

    def copia(self, id_):
        carpeta = self.raiz / id_
        return carpeta / "imagen.tar", carpeta / "respaldo.json"

    def respaldar(self, id_, imagen):
        archivo, meta = self.copia(id_)
        archivo.parent.mkdir(parents=True, exist_ok=True)
        # La copia es externa a Docker y al espacio que se monta en las compilaciones.
        with tempfile.TemporaryDirectory(dir=archivo.parent) as temporal:
            tar = Path(temporal) / "imagen.tar"
            info = Path(temporal) / "respaldo.json"
            docker("image", "save", "--output", str(tar), etiqueta(id_))
            if identificar(etiqueta(id_)) != imagen:
                raise ValueError("La imagen cambió al respaldarla.")
            info.write_text(json.dumps({"imagen": imagen, "sha256": checksum(tar)}), encoding="utf8")
            os.replace(tar, archivo)
            os.replace(info, meta)
        self.verificados.add((id_, imagen, archivo.stat().st_mtime_ns))

    def respaldo_valido(self, id_, imagen=None, verificar=False):
        archivo, meta = self.copia(id_)
        try:
            datos = json.loads(meta.read_text(encoding="utf8"))
            if not DIGEST.fullmatch(datos["imagen"]) or (imagen and imagen != datos["imagen"]):
                return False
            llave = (id_, datos["imagen"], archivo.stat().st_mtime_ns)
            if verificar or llave not in self.verificados:
                if checksum(archivo) != datos["sha256"]:
                    return False
                self.verificados.add(llave)
            return True
        except (OSError, ValueError, KeyError, TypeError):
            return False

    def recuperar(self, item, avisar):
        id_ = item["id"]
        nombre = etiqueta(id_)
        anterior = item.get("imagen")
        if anterior and not DIGEST.fullmatch(anterior):
            raise ValueError("Identificador de imagen inválido.")
        # Si solo se eliminó la etiqueta, no se necesita descargar ni cargar el archivo.
        if anterior and identificar(anterior) == anterior:
            avisar("RESTAURANDO")
            docker("image", "tag", anterior, nombre)
        elif self.respaldo_valido(id_, anterior, verificar=True):
            avisar("RESTAURANDO")
            docker("image", "load", "--input", str(self.copia(id_)[0]))
        elif id_ in NODOS or id_ in HERRAMIENTAS:
            avisar("DESCARGANDO")
            docker("image", "pull", nombre)
        else:
            avisar("CONSTRUYENDO")
            # Un Dockerfile de infraestructura por stdin, sin contexto del repositorio.
            docker("build", "--tag", nombre, "-", entrada=receta(id_))
        imagen = identificar(nombre)
        if not imagen:
            raise ValueError("No se pudo recuperar la imagen.")
        return imagen

    def asegurar(self, item, progreso=None):
        id_ = item["id"]
        nombre = etiqueta(id_)

        def avisar(estado, imagen=None, respaldo=False):
            if progreso:
                progreso(estado)
            self.informar(item, estado, imagen, respaldo)

        with self.lock:
            imagen = identificar(nombre)
            if not imagen:
                imagen = self.recuperar(item, avisar)
            if not self.respaldo_valido(id_, imagen):
                avisar("RESPALDANDO", imagen)
                try:
                    self.respaldar(id_, imagen)
                except (OSError, ValueError, subprocess.SubprocessError):
                    avisar("SIN_RESPALDO", imagen)
                    return imagen
            avisar("LISTO", imagen, True)
            return imagen

    def sincronizar(self):
        with self.servicio.peticion("/entornos", timeout=10) as respuesta:
            plan = json.load(respuesta)
        self.plan = {item["id"]: item for item in plan if item["id"] in NODOS or item["id"] in JAVA or item["id"] in HERRAMIENTAS}
        for item in self.plan.values():
            id_ = item["id"]
            version, hasta = self.siguiente.get(id_, (0, 0))
            if version == item["solicitud"] and time.monotonic() < hasta:
                continue
            intervalo = 20
            try:
                self.asegurar(item)
            except (OSError, ValueError, subprocess.SubprocessError) as error:
                print(f"Entorno {id_}: {type(error).__name__}. Se reintentará.", flush=True)
                self.informar(item, "ERROR")
                intervalo = 60
            self.siguiente[id_] = (item["solicitud"], time.monotonic() + intervalo)

    def ejecutar(self):
        while True:
            try:
                self.sincronizar()
            except (OSError, ValueError, KeyError, TypeError, subprocess.SubprocessError) as error:
                print(f"Catálogo en espera tras {type(error).__name__}.", flush=True)
            time.sleep(5)
