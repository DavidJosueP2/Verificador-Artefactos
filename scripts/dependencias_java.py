"""Preparación en un volumen Docker independiente. Sólo Maven Central puede aportar objetos."""
import hashlib
from pathlib import Path
import re
import shlex
import shutil
import struct
import subprocess
import threading
import uuid
from dependencias import atomico, descargar, exclusivo, podar, registrar, sha

CENTRAL = "https://repo.maven.apache.org/maven2"
RUTA = re.compile(r"/(?:[a-zA-Z0-9_][a-zA-Z0-9._+-]*/)+[a-zA-Z0-9_][a-zA-Z0-9._+-]*\.(?:jar|pom|module|xml|aar|war)(?:\.sha(?:1|256|512)|\.md5)?")
ESPEJO = "http://127.0.0.1:18483"
MAVEN = f"""<settings><mirrors><mirror><id>consta</id><mirrorOf>*</mirrorOf>
<url>{ESPEJO}</url></mirror></mirrors></settings>"""
GRADLE = """
def central = 'http://127.0.0.1:18483'
def soloCentral = { repos ->
    repos.all { r ->
        if (r instanceof MavenArtifactRepository) {
            r.url = central
            r.allowInsecureProtocol = true
        }
    }
}
beforeSettings { s ->
    soloCentral(s.pluginManagement.repositories)
    s.pluginManagement.repositories.maven { url = central; allowInsecureProtocol = true }
    soloCentral(s.dependencyResolutionManagement.repositories)
}
beforeProject { p ->
    soloCentral(p.repositories)
    soloCentral(p.buildscript.repositories)
}
projectsEvaluated {
    rootProject.tasks.register('constaPreparar') {
        doLast {
            rootProject.allprojects.each { p ->
                p.configurations.findAll { it.canBeResolved }.each { it.resolve() }
            }
        }
    }
}
"""


def recurso(raiz, ruta, contadores, traza=None):
    if not RUTA.fullmatch(ruta) or "SNAPSHOT" in ruta or "maven-metadata" in ruta:
        return None
    clave = hashlib.sha256((CENTRAL + ruta).encode()).hexdigest()
    objeto = raiz / "maven" / (clave + ".cache")
    sello = objeto.with_suffix(".sha256.cache")
    if sello.is_file() and objeto.is_file() and sello.read_bytes() == sha(objeto).encode():
        objeto.touch()
        sello.touch()
        registrar(traza, CENTRAL + ruta, "sha256", sello.read_text("ascii"), True)
        contadores[0] += 1
        return objeto
    try:
        atomico(raiz, objeto, lambda p: descargar(CENTRAL + ruta, p))
    except FileNotFoundError:
        return None
    digest = sha(objeto)
    atomico(raiz, sello, lambda p: p.write_bytes(digest.encode()))
    registrar(traza, CENTRAL + ruta, "sha256", digest, False)
    contadores[1] += 1
    return objeto


def tareas(espacio, java, copia, comando):
    pendientes = []
    for gestor, archivos in (("maven", {"pom.xml"}), ("gradle", {"build.gradle", "settings.gradle",
                                                                "build.gradle.kts", "settings.gradle.kts"})):
        carpetas = {p.parent for p in java if p.name in archivos}
        if not carpetas:
            continue
        if gestor == "maven":
            config = copia / ".m2" / "settings.xml"
            contenido = MAVEN
            paso = "mvn -B -ntp -DskipTests package"
            if "mvnw" in comando and not (copia / ".m2/wrapper").is_dir():
                raise ValueError("El wrapper Maven requiere una distribución local verificada. La imagen incluye mvn.")
        else:
            config = copia / "gradle/init.d/consta.gradle"
            contenido = GRADLE
            paso = "gradle --no-daemon --max-workers=2 constaPreparar"
            if "gradlew" in comando and not (copia / "gradle/wrapper/dists").is_dir():
                raise ValueError("El wrapper Gradle requiere su distribución verificada en la semilla. La imagen incluye Gradle 8.3.")
        config.parent.mkdir(parents=True, exist_ok=True)
        config.write_text(contenido, encoding="utf-8")
        for carpeta in sorted(carpetas):
            if any(padre in carpetas for padre in carpeta.parents):
                continue
            relativo = shlex.quote(carpeta.relative_to(espacio).as_posix())
            pendientes.append(f"(cd -- {relativo} && {paso})")
    return " && ".join(pendientes)


def preparar_java(espacio, java, imagen, raiz, copia, semilla, avisar, comando, cuota, traza=None):
    from constructor import preparar_volumen, recuperar_salidas
    # No copiar ajustes, credenciales, init scripts ni repositorios privados del operador.
    for carpeta in ("gradle/wrapper/dists", ".m2/wrapper/dists"):
        if semilla and (semilla / carpeta).is_dir():
            shutil.copytree(semilla / carpeta, copia / carpeta)
            if traza is not None and ((carpeta.startswith("gradle") and "gradlew" in comando)
                                      or (carpeta.startswith(".m2") and "mvnw" in comando)):
                traza["parcial"] = True
    pasos = tareas(espacio, java, copia, comando)
    nombre = "consta-java-" + uuid.uuid4().hex
    trabajo = "/trabajo/proyecto"
    home = trabajo + "/.eeasa-runtime"
    script = Path(__file__).with_name("Espejo.java").read_text(encoding="utf-8")
    exportar = 'mkdir .consta-export; for d in .m2 gradle; do if [ -d "$HOME/$d" ]; then mv "$HOME/$d" .consta-export/; fi; done'
    argumentos = ["docker", "create", "-i", "--name", nombre, "--pull", "never", "--network", "none",
                  "--read-only", "--user", "1000:1000", "--cap-drop", "ALL", "--security-opt", "no-new-privileges",
                  "--memory", "2g", "--cpus", "2", "--pids-limit", "160", "--tmpfs", "/tmp:rw,nosuid,nodev,size=512m",
                  "--volume", "/trabajo", "--workdir", trabajo, "--env", "HOME=" + home,
                  "--env", "GRADLE_USER_HOME=" + home + "/gradle",
                  "--env", "MAVEN_OPTS=-Duser.home=" + home + " -Dmaven.repo.local=" + home + "/.m2/repository",
                  "--entrypoint", "bash", imagen, "-ec",
                  'printf "%s" "$1" > /tmp/Espejo.java; exec java /tmp/Espejo.java "$2"',
                  "espejo", script, pasos + " || exit 1; " + exportar]
    avisar("Resolución Java aislada · Maven Central · sin red en el contenedor.")
    contadores = [0, 0]
    try:
        subprocess.run(argumentos, check=True, capture_output=True, timeout=45)
        preparar_volumen(nombre, espacio, copia)
        with subprocess.Popen(["docker", "start", "-ai", nombre], stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                              stderr=subprocess.DEVNULL) as proceso:
            limite = threading.Timer(720, proceso.kill)
            limite.start()
            try:
                enviados = 0
                for i in range(4000):
                    linea = proceso.stdout.readline(1025)
                    if not linea:
                        break
                    if len(linea) > 1024:
                        raise ValueError("Solicitud de dependencia Java inválida.")
                    with exclusivo(raiz):
                        archivo = recurso(raiz, linea.decode("ascii", "replace").strip(), contadores, traza)
                        cantidad = archivo.stat().st_size if archivo else 0
                        enviados += cantidad
                        if enviados > 1024 ** 3:
                            raise ValueError("La preparación Java supera el límite de transferencia.")
                        proceso.stdin.write(struct.pack(">I", cantidad))
                        if archivo:
                            with archivo.open("rb") as datos:
                                shutil.copyfileobj(datos, proceso.stdin)
                    proceso.stdin.flush()
                    if (i + 1) % 25 == 0:
                        avisar(f"Java · {contadores[0]} recursos reutilizados · {contadores[1]} descargados.")
                else:
                    raise ValueError("Demasiadas peticiones de dependencias Java.")
                if proceso.wait(timeout=15):
                    raise ValueError("No fue posible resolver Java con Maven Central y las herramientas de la imagen. Revisa plugins, perfiles, repositorios y versiones fijas.")
            finally:
                limite.cancel()
                if proceso.poll() is None:
                    proceso.kill()
        salida = espacio.parent / "java-preparado"
        recuperar_salidas(nombre, ".consta-export", salida)
        # El código Java sólo puede influir en esta copia efímera. Nunca se promueve a caché común.
        for carpeta in ("gradle", ".m2"):
            origen = salida / ".consta-export" / carpeta
            if origen.is_dir():
                shutil.copytree(origen, copia / carpeta, dirs_exist_ok=True)
        avisar(f"Java preparado · {contadores[0]} recursos reutilizados · {contadores[1]} descargados.")
    finally:
        with exclusivo(raiz):
            podar(raiz, cuota)
        subprocess.run(["docker", "rm", "-fv", nombre], capture_output=True, timeout=30)
