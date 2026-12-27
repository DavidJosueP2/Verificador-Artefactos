# Consta Origen · Verificador de artefactos

## Arranque del piloto local en Windows

Desde la raíz del repositorio, ejecuta `./iniciar.ps1` en PowerShell. El script reutiliza los servicios disponibles, inicia los que faltan en segundo plano y muestra el diagnóstico. Abre [Proyectos](http://localhost:4200/proyectos). Si cambia la URL temporal de Cloudflare, copia la dirección de webhook que imprime el script en la configuración de la GitHub App.

Usa `./iniciar.ps1 -Estado` para consultar sin arrancar nada o `./iniciar.ps1 -SinTunel` para omitir Cloudflare. Los registros de los procesos iniciados se guardan en `backend/data/inicio/`. El código de salida 1 indica comprobaciones pendientes.

Este arranque presupone el entorno del piloto ya instalado, incluido `.env`, las dependencias de Angular y los lanzadores privados de firma y constructor en `backend/data/frontend-select-qa/`. Estos archivos locales no se incluyen en un clon nuevo.

Marco de verificación previa a la liberación de software para la tesis de EEASA. La aplicación vincula repositorios de GitHub, obtiene las salidas de compilación en un WAR, JAR o ZIP y conserva el veredicto, las versiones del perfil y las huellas de las evidencias.

[Continuidad de la tesis y decisiones del software](docs/continuidad-tesis.md) · [Guía para implementar los siguientes controles](docs/implementacion-controles.md) · [Selección y validación de controles](docs/lote-4-controles.md)

## Inicio local

Desde la raíz del monorepo, con Docker Desktop iniciado:

```powershell
docker compose up -d --build
docker compose ps
```

- [Proyectos](http://localhost:4200/proyectos) — vinculación de repositorios, historial, pull requests y expedientes con resultado, SBOM, evidencias y bitácora.
- [Catálogo JSON](http://localhost:8080/verificador-artefactos/api/verificaciones/catalogo) — 64 unidades, 135 controles derivados y enlaces a las 333 candidaturas. El campo `disponible` indica si el motor implementa una comprobación para el perfil actual.
- PostgreSQL local en `localhost:5433`, base y usuario `verificador`. La contraseña y los puertos se pueden configurar copiando `.env.example` a `.env`.

`docker compose down` detiene los servicios y conserva los volúmenes. Los expedientes y los datos de PostgreSQL tienen volúmenes distintos. Mantén ambos al trasladar un entorno. El servicio está pensado para uso local y el Compose publica sus puertos en loopback. El acceso institucional requerirá autenticación, permisos y una política de retención acordada.

## Controles del perfil

Las nuevas construcciones de **Servidor propio** autorizadas con clave interna emplean el perfil `/4` con veintisiete controles. El operador configura repositorios, comandos, referencias y salidas. Actualiza el worker junto con el backend para registrar la fuente, ejecución, dependencias observables, producto, publicación, autoridad de emisión y huella del SBOM generado antes del comando. Los expedientes históricos `/1`, `/2` y `/3` conservan sus contratos de diez, quince y veinte controles. Las entregas de Actions y las cargas de diagnóstico emplean su contrato de diez controles.

[Selección, versiones, evidencias y reproducción del segundo lote](docs/lote-2-controles.md)

### Primer lote

| Control | Comprobación del perfil local | Evidencia o herramienta |
|---|---|---|
| CV-B08.1 | Tipo exacto del predicado Build v1 | Statement de procedencia |
| CV-B07.1 | Estructuras exigidas de Statement y objetos principales de Build v1 | Procedencia |
| CV-B07.2 | Identidad explícita del constructor mediante URI | `runDetails.builder.id` |
| CV-B04.1 | Correspondencia por nombre único y SHA-256 del objeto recibido | Sujeto declarado y bytes del archivo |
| CV-B14.2 | Autenticación de los bytes originales de la declaración | Cosign con clave interna y pin SHA-256, o bundle Sigstore según el perfil |
| CV-B15.3 | Pareja autorizada de firmante autenticado y constructor | OPA y perfil local |
| CV-B17.1 | Tipo de construcción y parámetros esperados coincidentes | OPA con comparación exacta |
| CV-B17.2 | Detección de claves externas imprevistas | OPA |
| LOCAL-01 | Legibilidad y límites del contenedor, inventario de rutas y huellas observadas | ZIP/JAR/WAR y SHA-256 |
| LOCAL-02 | Emisión de un SBOM CycloneDX del material escaneado | Syft |

Los ocho controles SLSA se aplican con el alcance de este perfil, que admite una declaración Build v1 relativa al archivo recibido y una expectativa exacta de invocación. La salida agregada se refiere a ese perfil. El catálogo indica la disponibilidad de las comprobaciones del motor. El perfil no declara un nivel Build o Source. La huella de un ZIP identifica los bytes del conjunto recibido. La cobertura de lo que **debía** formar parte de esa versión requerirá un manifiesto autorizado independiente y la trazabilidad de cada ejecución. El SBOM describe lo descubierto durante el análisis. Syft no se usa para afirmar exhaustividad ni para deducir dependencias de JavaScript cuya información de origen no está en la entrega.

Los resultados distinguen `ACREDITADO`, `REFUTADO`, `INDETERMINADO`, `NO_APLICA` y `ERROR`. Un control acreditado del formato o de la huella expresa lo observado contra el mensaje recibido. La confianza en las afirmaciones del mensaje también exige comprobar su firma. Si falta firma o perfil confiable, la decisión agregada queda indeterminada salvo que otra evidencia ya refute una condición. Un fallo de Cosign puede deberse a firma, identidad o conectividad a Sigstore. Se conserva como firma no acreditada y bloquea la aceptación del perfil.

### Segundo lote de Servidor propio

| Control | Afirmación comprobada | Referencia |
|---|---|---|
| CV-T01.2 | Origen admitido para el paquete | Proyecto, ID autorizado y repositorio de la instalación |
| CV-B19.1 | Resolución de la fuente principal | Commit del ZIP descargado y huellas del servidor y del worker |
| CV-B21.1 | Invocación y tiempos presentes | UUID y eventos de la cola |
| CV-B04.2 | Producto emitido por el trabajo | Recibo de empaquetado, raíces autorizadas e inventario |
| CV-B09.1 | Recuperación de la procedencia para el propietario | Huella de recepción, canal e índice de publicación del expediente |

### Emisión, proceso, dependencias y distribución

| Control | Afirmación comprobada | Referencia |
|---|---|---|
| CV-B03.1 | Emisión del Statement por la ejecución | Evento del servicio y huellas de producto y mensaje |
| CV-B03.2 | Descripción del proceso de producción | Plan aprobado, recibo por componente y fuente |
| CV-B20.1 | Registro de dependencias observadas | Imágenes y recursos de preparación npm, Maven y Gradle |
| CV-B10.2 | Resolución del acompañante | Asociación única en el índice privado de publicación |
| CV-B11.1 | Conservación de la declaración durante el intervalo observado | Constancia previa de publicación y lectura posterior |

La declaración incorpora los recursos registrados durante la preparación aislada. El alcance de mejor esfuerzo depende de las entradas observables y el registro de cada componente. El índice de publicación se fija al registrar la revisión. Las fichas y evidencias se consultan desde el expediente autorizado. [Selección, especificaciones y reproducción](docs/lote-3-controles.md).

### Contrato, autoría y cobertura de la procedencia

| Control | Afirmación comprobada | Referencia |
|---|---|---|
| CV-B18.1 | Contrato suficiente de inicio y entradas | Documento versionado, esquemas y aprobación |
| CV-B18.2 | Justificación de los valores internos e implícitos | Clasificación, constantes, fuente y plan por componente |
| CV-B12.2 | Autoridad de generación del Statement | Evento del servicio, canal privado y constancias de plataforma |
| CV-B13.3 | Transparencia del origen de los campos | Mapa publicado y registro de emisión |
| CV-B21.2 | Justificación y asociación de productos secundarios | Criterio de conservación y huella del SBOM de origen |
| CV-B13.2 | Autoría y contraste de los campos presentes | Controles previos y mapa contemporáneo de orígenes |
| CV-B06.2 | Cobertura de las categorías observables | Contrato y constancias del trabajo |

El tipo de construcción mantiene su URN y tiene un [contrato público local](http://localhost:8080/verificador-artefactos/api/verificaciones/tipos-construccion/constructor-contenedor/v1/1.0.0) con esquemas, instrucciones, ejemplo, origen de campos y propósito de los productos secundarios. El expediente fija la copia exacta del documento como `contrato-construccion.json`. En la nueva serie se conserva también la huella del SBOM calculada por el worker antes del comando y se coteja con los bytes recibidos y el descriptor firmado. El alcance corresponde a las categorías observables del tipo local. [Criterios, límites y validación](docs/lote-4-controles.md).

### Política y confianza

Los valores `VERIFICADOR_CONFIANZA_*` se configuran en el servicio, desde información aprobada por el operador. No se toman de la carga. `IDENTIDAD` es la URI exacta del firmante, `EMISOR` es el emisor OIDC, `CONSTRUCTOR` es el `builder.id` permitido, `TIPO` es el `buildType` permitido y `PARAMETROS` es el objeto JSON con las expectativas. La política compara por igualdad y el conjunto de claves es cerrado. La CLI conserva las comprobaciones ordinarias de Sigstore. La declaración se adjunta como los mismos bytes que se firmaron. Cambiar su formato después de firmarla invalida la verificación.

## GitHub App en local

En [Proyectos](http://localhost:4200/proyectos), conecta tu cuenta de GitHub, autoriza los repositorios de la instalación y pulsa **Agregar proyecto**. Abre el proyecto para consultar por separado el resumen, el historial, los pull requests asociados y la configuración. Cada revisión tiene un expediente con el resultado y una página de evidencias descargables.

El check **EEASA / Verificación de artefactos** lleva al expediente de la revisión en el verificador. El backend genera ese enlace a partir de `GITHUB_UI_URL`, que debe contener la dirección del frontend. Para las pruebas en el mismo equipo, usa `http://localhost:4200`.

El resumen muestra la rama y el commit registrados para la última revisión. Para dar al proyecto su propio icono, añade `.github/project-icon.svg` o `.github/project-icon.png` a la rama predeterminada, o indica la ruta de una imagen en **Configuración**. La GitHub App necesita permiso de lectura de contenidos para obtener el archivo.

La interfaz, el worker y PostgreSQL se quedan en tu equipo. GitHub necesita una URL HTTPS accesible para entregar los webhooks. Abre un túnel **solamente al puerto 8081**, que publica una única ruta para webhooks. El puerto 4200 queda para la interfaz y el 8080 para la API local.

Para iniciar Spring Boot directamente en Windows, ejecuta `.\gradlew.bat bootRun` desde `backend/`. Esta tarea lee el `.env` de la raíz y admite la ruta de llave usada en Compose o una ruta absoluta de Windows. Para iniciar Angular, ejecuta `npm start` desde `frontend/` y abre `http://localhost:4200`, el mismo origen que figura en el callback de GitHub.

Con el backend activo en `127.0.0.1:8080`, ejecuta `python scripts/webhook_local.py` desde la raíz y apunta Cloudflare a `http://127.0.0.1:8081`. Si cambia la URL HTTPS de Cloudflare, actualiza el endpoint de webhook de la GitHub App. El callback para iniciar sesión sigue en Angular.

### Registrar la integración una vez

1. Levanta los servicios con `docker compose up -d --build`. Con Cloudflare Tunnel instalado, puedes abrir un túnel de desarrollo con `cloudflared tunnel --url http://127.0.0.1:8081`. Para una URL estable puedes usar un túnel administrado. Si cambia el dominio del túnel temporal, actualiza el webhook.
2. En GitHub crea una **GitHub App** en `Settings → Developer settings → GitHub Apps`. Configura el callback de usuario en `http://localhost:4200/verificador-artefactos/api/github/callback`. Indica como Webhook URL `https://TU-TUNEL/verificador-artefactos/api/github/webhook` y usa un secreto aleatorio de alta entropía. La sesión se inicia desde `http://localhost:4200/proyectos` con el mismo origen del callback.
3. En permisos de repositorio asigna **Actions: Read**, **Pull requests: Read and write** y **Checks: Read and write**. GitHub añade Metadata de lectura. Suscríbete a **Workflow run**. El servicio también usa los eventos de instalación y retirada de repositorios para pausar vínculos. Conserva sin permisos de escritura los contenidos y los workflows.
4. Obtén el App ID, el Client ID, el Client Secret y la llave privada de la app. Copia `.env.example` a `.env` y configura estos valores. Genera la llave PKCS#8 y guárdala en `.github/credentials/`, carpeta excluida de Git.

```powershell
New-Item -ItemType Directory -Force .github/credentials
openssl pkcs8 -topk8 -nocrypt -in RUTA_A_LA_LLAVE_DESCARGADA.pem -out .github/credentials/app.pkcs8.pem
```

```dotenv
GITHUB_APP_ID=123456
GITHUB_APP_SLUG=nombre-de-la-app
GITHUB_CLIENT_ID=Iv...
GITHUB_CLIENT_SECRET=...
GITHUB_WEBHOOK_SECRET=...
GITHUB_PRIVATE_KEY_FILE=/app/github-config/credentials/app.pkcs8.pem
GITHUB_UI_URL=http://localhost:4200
```

5. Recrea el backend con `docker compose up -d --build backend`. En **Proyectos** pulsa **Continuar con GitHub** y luego **Configurar instalación en GitHub**. Autoriza los repositorios del piloto, pulsa **Actualizar lista** y elige el repositorio. Si seleccionas **Servidor propio**, guarda el comando y las salidas. Puedes pulsar **Compilar ahora** o abrir un PR de una rama del repositorio.

El callback usa PKCE y un estado de un solo uso. Los tokens de usuario se guardan en la sesión local. El worker solicita tokens de instalación acotados al repositorio y la descarga temporal del artefacto se hace sin enviar ese token al servidor de archivos. GitHub firma cada webhook con HMAC-SHA256. Cerrar sesión deja activos los proyectos vinculados. Usa **Pausar** para detener nuevas revisiones de un proyecto.

### Contrato del repositorio vinculado

El [workflow de ejemplo](.github/workflows/verificar.yml) compila WAR y Angular, arma `entrega.zip` y publica `eeasa-entrega-<número-de-intento>`. En otro repositorio puedes enlazar cualquier workflow activo que produzca el mismo contrato. Por ejemplo, después de copiar la entrega a una carpeta `entrega/`, agrega un paso como este a la compilación que ya usa el proyecto.

```yaml
- uses: actions/upload-artifact@v4.6.2
  with:
    name: eeasa-entrega-${{ github.run_attempt }}
    path: entrega/
    if-no-files-found: error
```

En la raíz de ese artefacto debe haber un único WAR, JAR o ZIP y, opcionalmente, `procedencia.json` y `firma.sigstore.json`. Usa un nombre diferente por intento, con `{intento}` en el patrón guardado en la aplicación. En el ejemplo usa **Re-run all jobs** si quieres que la compilación y publicación se repitan para un intento. El bot espera `workflow_run.completed`, comprueba instalación, repositorio, workflow e intento y deduplica entregas repetidas.

- **Durante un PR**, el workflow se dispara con `pull_request` y el check aparece tras la compilación, antes de fusionar. En forks se aplican las autorizaciones de GitHub para ejecutar Actions y la disponibilidad del commit para Checks.
- **Comentario del PR.** Al finalizar una revisión asociada al commit actual de un PR abierto, el bot publica el veredicto, el commit, el total de controles acreditados si se generó un informe y un enlace al expediente. Las revisiones siguientes actualizan el mismo comentario. En instalaciones existentes, el propietario debe [aprobar el permiso de escritura en Pull requests](https://docs.github.com/en/apps/using-github-apps/approving-updated-permissions-for-a-github-app). El enlace usa `GITHUB_UI_URL`, el mismo origen que usa el check.
- **Firma**, el ejemplo puede emitir una declaración firmada en pushes a la rama predeterminada si habilitas `FIRMA_PUBLICA_SIGSTORE=true` en Actions. Eso registra la identidad y metadatos de firma en el servicio de transparencia público de Sigstore. Para ese flujo la app calcula la identidad y las expectativas a partir del workflow, rama y commit obtenidos de GitHub. En el PR el perfil es preliminar. Un check neutral informa que la evidencia quedó indeterminada. La app verifica entregas sin desplegar una vista previa de las aplicaciones.
- **Disponibilidad**, la revisión solo avanza cuando el túnel y el backend están disponibles. Si GitHub muestra un intento de webhook fallido, puedes reenviarlo desde las entregas recientes de la app o repetir la compilación. Los trabajos que ya llegaron al backend se conservan en PostgreSQL.

Referencias. [Prueba de webhooks en local](https://docs.github.com/en/webhooks/testing-and-troubleshooting-webhooks/testing-webhooks), [permisos de GitHub Apps](https://docs.github.com/en/apps/creating-github-apps/registering-a-github-app/choosing-permissions-for-a-github-app) y [Checks API](https://docs.github.com/en/rest/checks/runs#create-a-check-run).

### Compilar en el servidor

En **Proyectos** selecciona **Servidor propio** y registra el comando y las rutas de salida. El botón **Compilar ahora** usa el último commit de la rama predeterminada. Los eventos de apertura, reapertura y actualización de un PR del **mismo repositorio** usan el commit de ese PR y publican un check. Para este modo añade a la GitHub App **Contents: Read** y la suscripción **Pull request**. El modo GitHub Actions sigue disponible para proyectos que ya publican artefactos.

El backend descarga el ZIP de fuentes por SHA mediante la instalación de GitHub. Un worker del servidor lo recibe y ejecuta el comando en un contenedor efímero. Después empaqueta solo las rutas configuradas y las envía al verificador. El backend genera un Statement Build v1 con el commit y la huella de la entrega. El worker ejecuta Syft sobre los lockfiles npm, POM y bloqueos Gradle disponibles en el commit antes de compilar y envía `sbom.workspace.cdx.json`. El Statement vincula el SBOM como subproducto con su SHA-256. El escaneo de la entrega produce por separado `sbom.cdx.json`. La lista del workspace puede contener dependencias de desarrollo y opcionales.

Desde la raíz del monorepo:

```powershell
docker build -t eeasa-constructor:java17-node18 -f infra/constructor.Dockerfile infra
docker compose up -d --build
$env:VERIFICADOR_CONSTRUCTOR_TOKEN = ((Select-String -Path .env -Pattern '^VERIFICADOR_CONSTRUCTOR_TOKEN=(.+)$' | Select-Object -First 1).Matches[0].Groups[1].Value)
python scripts/constructor.py
```

Define el mismo `VERIFICADOR_CONSTRUCTOR_TOKEN`, de al menos 32 caracteres aleatorios, en `.env` para Docker Compose y como variable de entorno del proceso Python. El worker usa Python 3.9 o posterior y el cliente Docker del **servidor de compilación**. El backend web no monta el socket Docker. En un servidor permanente se puede ejecutar el worker como servicio del sistema con un usuario de operación dedicado. El relay público expone el webhook de GitHub. La API del constructor queda en el puerto privado/local del backend.

Mantén el worker en ejecución junto al backend. En **Resultado** puedes ver el turno en la cola, la etapa que comunica el worker, el tiempo transcurrido y las últimas líneas del comando. Si pasan 20 segundos sin contacto aparece un aviso. **Bitácora** se actualiza durante la compilación. Cuando llega la entrega, el evaluador indica el control en curso y cuántos ha terminado del perfil aplicable. El informe separa la espera, la construcción, el registro y la verificación.

### Perfil de firma interna del constructor

En el servidor de verificación, el operador genera el par cifrado con `cosign generate-key-pair --output-key-prefix RUTA_PROTEGIDA` o instala el par aprovisionado por EEASA. Guarda la clave privada fuera del repositorio y del espacio de trabajo de compilación. La contraseña se proporciona desde el almacén de secretos del proceso. El pin es el SHA-256 en hexadecimal del DER de la clave pública PEM (`SubjectPublicKeyInfo`). Los ejecutables se pueden configurar con `VERIFICADOR_HERRAMIENTAS_COSIGN`, `VERIFICADOR_HERRAMIENTAS_OPA` y `VERIFICADOR_HERRAMIENTAS_SYFT`. En el worker, `--syft RUTA` también selecciona el ejecutable.

| Variable del entorno del backend | Valor |
|---|---|
| `VERIFICADOR_CONSTRUCTOR_FIRMA_PRIVADA` | Ruta absoluta al archivo cifrado de Cosign |
| `VERIFICADOR_CONSTRUCTOR_FIRMA_PUBLICA` | Ruta absoluta al PEM de la clave pública |
| `VERIFICADOR_CONSTRUCTOR_FIRMA_PASSWORD` | Contraseña entregada al proceso por el almacén de secretos |
| `VERIFICADOR_CONSTRUCTOR_FIRMA_HUELLA` | Huella pública SHA-256 autorizada por el operador |

### Compilación por componentes

En **Configuración → Servidor propio** añade una fila por componente. El directorio de trabajo vacío indica la raíz. Cada paso recibe su propia copia del directorio seleccionado, prepara sus dependencias y compila sin red. Los pasos se ejecutan en orden y no comparten los archivos generados. Si falta una salida o falla un comando, se cancela la entrega completa. Los directorios de salida se indican respecto al directorio de trabajo. Se conserva el prefijo de cada módulo en el ZIP final. Los proyectos admiten hasta doce componentes y doce rutas de salida en total, sin solapamientos.

| Componente | Directorio | Entorno | Comando | Salida |
|---|---|---|---|---|
| Backend | backend | Maven con Java 21 | `mvn -B -o -DskipTests package` | `target/Backend-0.0.1-SNAPSHOT.jar` |
| Frontend | frontend | Node 22 | `npm ci --offline --no-audit --no-fund && npm run build` | `dist/frontend/browser` |

En FORIS, deja el directorio vacío en ambos componentes para acceder al archivo de bloqueo compartido. Usa `npm ci --offline --no-audit --no-fund && npm run build --workspace apps/api` para la API y cambia el último argumento a `apps/web` para la web. Las salidas son `apps/api/dist` y `apps/web/dist`. Verifica si algún paquete compartido requiere un paso previo y añádelo al comando correspondiente.

La interfaz propone versiones leyendo manifiestos de la rama predeterminada. Puedes ajustar la selección antes de guardar. En **Entornos** puedes preparar, verificar y pausar los perfiles de una sola herramienta. El worker mantiene las copias en `~/.consta/imagenes` y recupera las imágenes activas. Con una copia ausente o inválida, intenta descargar la versión correspondiente. Las configuraciones anteriores conservan su ejecución hasta guardar la separación. Un cambio de configuración o de huella requiere renovar la autorización.

### Detección y validación previa al alta

Al seleccionar un repositorio de **Servidor propio**, Consta Origen lee el árbol y hasta 36 manifiestos o configuraciones de la rama predeterminada (128 KiB por archivo). Propone componentes, entorno, comando y rutas de salida cuando puede derivarlas. Los comandos npm usan los scripts reconocidos del `package.json` y sus workspaces; los componentes Java con POM o Gradle usan las herramientas offline de la imagen seleccionada. Para las salidas se consultan `angular.json`, configuraciones Vite y TypeScript, los datos del POM y nombres de producto de Gradle. Las convenciones como `dist` y `build/libs` requieren revisión. Los proyectos con configuraciones dinámicas, herramientas fuera del catálogo o manifiestos insuficientes pueden requerir datos manuales.

La sección **Validación previa** indica el acceso al repositorio, los manifiestos consultados, componentes, entornos, dependencias, comandos, rutas y autorización. Comprueba las rutas relativas y sus solapamientos, identifica lockfiles npm y manifiestos Java en el directorio de trabajo y señala las imágenes pendientes. Los comandos y salidas propuestos se pueden editar, recuperar uno por uno o volver a comprobar sin sustituir la configuración manual. El análisis es estático y se realiza sobre la rama predeterminada. La construcción aislada del commit concreto comprueba la ejecución, resolución de dependencias y salidas efectivamente generadas. Se requiere una autorización vigente para la firma interna.

La revisión conserva un único SBOM de manifiestos del repositorio, una entrega y una autorización que vincula los componentes y las huellas ordenadas. Para la combinación Spring Boot y Angular conserva el perfil específico que exige evidencias de ambos. Para otras combinaciones selecciona **Por componentes**.

### Autorizaciones de firma desde la interfaz

Al instalar el servidor Windows por primera vez, ejecuta `./scripts/proteger-autoridad.ps1 -CuentaGithub 123456` con el ID numérico real de la cuenta autorizadora. Hazlo como el usuario del backend. El script limita el acceso a las credenciales del piloto, a los antiguos archivos de configuración y al directorio de confianza `~/.consta/autoridad`. El archivo `operadores` identifica a los autorizadores permitidos, con un ID por línea. La asignación de este rol es una operación de administración del servidor. Es independiente de cada alta de proyecto.

1. Vincula tu cuenta GitHub. En **Mi perfil → Clave de autorización**, registra una clave personal o importa una clave EC P-256 en PKCS#8 cifrado. El registro exige el rol local de autorizador y una prueba de posesión de la clave privada. Descarga el PEM y conserva la frase por separado. Los respaldos anteriores `.clave` se pueden importar y convertir a PEM con la misma identidad.
2. Desde el perfil puedes cambiar la frase del respaldo local, renovar la clave (firmas de la clave anterior y de la nueva) o revocarla (firma de la clave activa). Si se perdió la clave o la frase, la revocación de emergencia requiere reconectar GitHub, confirmar la decisión y registrar el motivo. Después se puede inscribir una clave nueva. Renovar o revocar suspende las autorizaciones que utilizaban la clave retirada y conserva sus expedientes históricos. Las claves retiradas no pueden volver a inscribirse. El perfil también enlaza las autorizaciones de proyectos.
3. Selecciona el perfil, las ramas de origen exactas, la vigencia de 1 a 365 días y el motivo. Para un PR interno indica la rama de origen. Para la compilación manual añade la rama predeterminada. Un patrón como `prueba/*` permite todas las ramas de ese grupo. El worker comunica al backend los identificadores de las imágenes locales al iniciar y aproximadamente cada minuto mientras consulta la cola.
4. En **Autorización de firma**, revisa los datos y pulsa **Firmar y aprobar** en los cinco minutos siguientes. Consta Origen exige ser titular del proyecto, tener el rol local y administrar el repositorio en GitHub. El servidor utiliza la clave activa de tu perfil, registra cada versión y rechaza una revisión obsoleta. Puedes revisar el historial, descargar los documentos firmados, sustituir la autorización con otra versión o revocarla indicando el motivo y firmando.
5. La siguiente compilación consulta la política al reclamar el trabajo y antes de firmarlo. Si cambias las salidas, el comando o desactivas el proyecto, debes aprobar de nuevo. La sustitución de imagen o la expiración también impiden firmar. Sin aprobación vigente la verificación queda en el flujo preliminar. Los proyectos que utilizaban JSON o variables por repositorio requieren una primera aprobación explícita. El backend ya no lee esas reglas.

El navegador [firma con Web Crypto](https://developer.mozilla.org/en-US/docs/Web/API/SubtleCrypto/sign) mediante ECDSA P-256/SHA-256. El PEM `ENCRYPTED PRIVATE KEY` usa PKCS#8, PBES2, PBKDF2-HMAC-SHA256 (600 000 iteraciones al generar o actualizar la protección) y AES-256-CBC según [RFC 8018](https://www.rfc-editor.org/rfc/rfc8018.html). La importación admite esta combinación y un máximo de dos millones de iteraciones. La huella SHA-256 de la clave pública registrada identifica la clave; al firmar se comprueba la correspondencia criptográfica. Los respaldos `.clave` antiguos usan AES-GCM y se conservan únicamente para compatibilidad de importación. La clave privada y la frase permanecen en el navegador. Esta protección presupone un navegador y una aplicación de confianza. La clave institucional de Cosign es independiente.

PostgreSQL guarda documentos, firmas y claves públicas en historiales de solo inserción para las claves de cuenta y las autorizaciones del proyecto. El backend compara ambas cadenas con sus últimas huellas en el directorio de confianza, fuera de la base. Respalda ambos juntos. Las huellas antiguas de cuenta permiten validar las firmas anteriores a la migración. Si las anclas difieren tras una restauración o un corte, la firma se bloquea hasta que el operador reconcilie el historial con una copia verificada. No borres las anclas para forzar una nueva inscripción. Un administrador con control de todo el servidor permanece en el perímetro de confianza.

La procedencia incluye `authorizationSha256` e `image`. El expediente conserva `autorizacion.json` con el documento y la firma del autorizador. Se comprueban ambas firmas y su correspondencia con el trabajo. Una revocación posterior no reescribe expedientes históricos.

El perfil firma construcciones que coinciden con esa autorización. Cosign usa la clave cifrada local y genera una firma separada sin publicar en Rekor. El verificador comprueba la huella autorizada de la clave y verifica ECDSA-SHA256 sobre los bytes exactos de la procedencia. Con estructura admitida y firma válida, OPA compara el constructor, el tipo y los parámetros esperados, y publica `evaluacion-opa.json`. El expediente conserva la firma, la clave pública, el perfil y ambos SBOM. Este perfil depende de la custodia interna de la clave y requiere el SBOM npm como evidencia. El piloto de FORIS emplea una clave local de prueba. El perfil de GitHub Actions puede seguir usando autenticación keyless.

La imagen contiene Java 17, Gradle 8.3, Maven 3.9.11, Node 18.20.8 y npm 10.8.2. El constructor prepara las dependencias automáticamente y ejecuta el comando del proyecto sin red, con recursos limitados y sin credenciales. La caché administrada se guarda en `~/.consta/dependencias`. Puedes cambiar su ubicación con `--dependencias RUTA` y la cuota con `--cuota-mib 4096`. El argumento `--cache` admite una semilla pública opcional de solo lectura. Consulta los [orígenes permitidos, límites, inventario y análisis de Grype](docs/inventario-sca.md).

Para una entrega conjunta con la distribución del wrapper ya disponible puedes usar este comando. Configura las rutas según los nombres generados por el proyecto.

```bash
(cd backend && bash gradlew --offline bootWar)
(cd frontend && npm ci --offline && npm run build)
```

Introduce una ruta relativa por línea.

```text
backend/build/libs/verificador-artefactos.war
frontend/dist/verificador-frontend
```

El ZIP fuente incluye archivos del commit. Una compilación que depende de submódulos, Git LFS, archivos generados antes de compilar o credenciales privadas requiere una preparación específica del entorno. Usa `--trabajo RUTA` si el constructor necesita una unidad de disco distinta para sus compilaciones temporales.

### Cuentas

La plataforma admite inicio de sesión con correo y contraseña o con GitHub. Una cuenta creada con correo entra directamente a **Proyectos** y puede consultar los repositorios ya vinculados en sesiones posteriores. **Agregar proyecto** solicita autorización de GitHub para elegir un repositorio. El registro local guarda una derivación de la contraseña con PBKDF2, sal y 600 000 iteraciones.

La interfaz organiza sus expedientes por proyecto. El cliente de línea de comandos sigue usando la API de verificaciones para revisar una entrega individual con una sesión autorizada.

### Configuración para un servicio compartido

El operador registra una GitHub App para todo el servicio. En GitHub habilita instalación para otras cuentas cuando haya usuarios fuera de la cuenta propietaria. Configura el origen público del verificador en `GITHUB_UI_URL`, el callback en `/verificador-artefactos/api/github/callback` y el webhook HTTPS estable en `/verificador-artefactos/api/github/webhook`. El proxy debe publicar la interfaz y el callback, y encaminar el webhook al relay del puerto 8081. PostgreSQL, el puerto interno del backend y la API del constructor quedan en enlaces privados. Si el navegador entra por HTTPS, configura también la cookie de sesión segura.

Para ejecuciones propias concede **Contents: Read**, **Pull requests: Read and write** y **Checks: Read and write** y suscribe **Pull request**. El operador guarda la llave, los secretos y el ID de la app en el servidor. Prepara la imagen del constructor y sus dependencias según los proyectos admitidos.

Cada usuario inicia sesión en el verificador y, la primera vez, autoriza en GitHub solo los repositorios que quiere conectar. En **Proyectos** elige un repositorio y guarda su comando y rutas de salida. Los PR nuevos de una rama del mismo repositorio inician la verificación automáticamente. Para activar un PR que abrió antes de vincular el repositorio, envía un commit nuevo a su rama o ciérralo y vuelve a abrirlo.

### Proyecto piloto FORIS

FORIS usa npm workspaces para la API y la web. Para el piloto se usa la imagen `node:22.22.3-bookworm-slim` en el constructor. Desde la raíz del repositorio, el comando para la compilación offline con la caché preparada es:

```bash
npm ci --offline --no-audit --no-fund && npm run build
```

Configura las dos salidas en **Proyectos** en líneas separadas.

```text
apps/api/dist
apps/web/dist
```

### Proyecto Spring Boot y Angular de EEASA

Instala la GitHub App en el repositorio aprobado, vincúlalo como **Servidor propio** y registra el comando que ya compila ambos módulos y sus rutas de salida. Por ejemplo, si el repositorio usa Maven y npm con cachés preparadas, el comando puede ser `(cd backend && mvn -o package) && (cd frontend && npm ci --offline --no-audit --no-fund && npm run build)`. Para Gradle, usa la tarea que ya genera el entregable, como `bash gradlew --offline bootWar`.

En **Autorización de firma**, selecciona **Spring Boot y Angular**, revisa las referencias y firma la versión. Para el ejemplo del monorepositorio consulta [el piloto de Overleaf](docs/piloto-overleaf.md).

El worker elige `--imagen-java` y, si se define, `--cache-java` para trabajos Spring Boot y Angular autorizados. El SBOM de los manifiestos se genera antes de compilar con los lockfiles de npm y Gradle y los POM del commit. El verificador genera aparte el SBOM de las salidas y exige evidencia de Spring Boot en el JAR o WAR y de Angular en el lockfile. Si falta alguna, `LOCAL-02` queda indeterminado. La firma protege la huella de la entrega y la del SBOM de los manifiestos. OPA evalúa la procedencia autenticada y el check enlaza al expediente del perfil aplicado.

## API local

Desde **Resultado** en el expediente se puede abrir la ficha de cada control ejecutado por el perfil. Las evaluaciones nuevas conservan la versión del control, los estados de cada paso y los datos de ejecución. Las antiguas conservan sus resúmenes y evidencias publicadas. LOCAL-01 permite consultar el inventario por páginas. Abrir una ficha consulta la evaluación guardada.

| Método | Ruta bajo `/verificador-artefactos/api` |
|---|---|
| POST | `/verificaciones` multipart con `archivo` obligatorio y `procedencia` y `firma` opcionales |
| GET | `/verificaciones/{id}` estado, informe y huellas |
| GET | `/verificaciones/{id}/artefacto` descarga del archivo evaluado en una revisión completada |
| GET | `/verificaciones/{id}/evidencias/{nombre}` descarga de evidencias del informe |
| GET | `/verificaciones/{id}/controles/{control}` especificación y resultado histórico |
| GET | `/verificaciones/{id}/controles/LOCAL-01/inventario` inventario paginado con `pagina`, `tamano` de 1 a 100 y `buscar` |
| GET | `/verificaciones/catalogo` catálogo y referencias |

En **Resultado** y **Evidencias**, el botón **Descargar artefacto** entrega el WAR, JAR o ZIP conservado por el verificador. La API exige la sesión de la cuenta propietaria y comprueba el tamaño y el SHA-256 de la copia antes de servirla. El encabezado del proyecto enlaza al repositorio de GitHub.

```powershell
python scripts/revisar_entrega.py entrega.zip --informe informe.json --evidencias expediente
python scripts/revisar_entrega.py entrega.zip --procedencia procedencia.json --firma firma.sigstore.json --exigir-perfil
```

El modo estricto exige `SATISFACE_PERFIL`. Sin ese modo una revisión indeterminada puede finalizar con código cero para permitir un informe preliminar. El cliente valida las huellas al descargar el expediente. El servicio limita el tamaño de evidencia a 2 MiB por entrada, el ZIP expandido a 400 MiB y las herramientas a plazos y tamaños de salida definidos. WAR y JAR se inspeccionan como archivos. Un ZIP con varias salidas se abre en almacenamiento temporal con límites e inventario de rutas para que Syft examine su contenido.

## Arquitectura del backend

El contexto `ec.edu.uta.verificador.verificacion` organiza la entrega y su decisión con un diseño orientado al dominio.

| Paquete | Responsabilidad |
|---|---|
| `dominio` | Tipo de entrega, estados, controles, resultados y decisión del perfil |
| `aplicacion` | Caso de uso y puertos de persistencia, archivos y evaluación |
| `infraestructura` | PostgreSQL/Flyway, almacenamiento de expedientes, worker y adaptadores de herramientas |
| `interfaces` | Contrato HTTP y exposición del catálogo |

PostgreSQL conserva la cola y los informes. El worker toma un registro con una transición atómica, de modo que dos trabajadores no procesen el mismo trabajo. Las solicitudes pendientes sobreviven un reinicio. Las que quedan en ejecución sin finalizar pasan a fallida al superar la ventana de recuperación de 20 minutos. Los datos de la pantalla original de revisión manual permanecen en su almacenamiento previo.

## Herramientas y versiones

| Paquete | Versión |
|---|---|
| Spring Boot | 2.7.12 |
| Java | JDK 17 para compilar. El proyecto mantiene bytecode Java 8 para el WAR. El contenedor ejecuta Temurin 17.0.17+10 |
| Gradle | 8.3 |
| Maven en el constructor | 3.9.11 |
| PostgreSQL | 16.13 |
| PostgreSQL JDBC | 42.7.8 |
| Apache HttpClient para la integración con GitHub | 4.5.14 |
| Flyway | 9.22.3, inicializado de forma explícita con el DataSource de Spring para PostgreSQL 16 |
| Angular y Angular CLI | 16.2.12 y 16.2.16 |
| Angular Material y CDK | 16.2.14 |
| Node.js y npm | 18.20.8 y 10.8.2 |
| TypeScript y Tailwind CSS | 4.9.5 y 3.4.19 |
| Syft | 1.38.2, salida CycloneDX JSON |
| Grype | 0.124.0, análisis informativo de SBOM en el backend |
| Cosign | 2.6.1, firma interna de archivos y perfil keyless con bundle Sigstore |
| OPA | 1.11.0, Rego v1 |
| Nginx del frontend | 1.28.0 |
| Cloudflared disponible para la prueba local | 2025.8.1 |
| Docker y Compose probados localmente | 28.5.1 y 2.40.3 |

Flyway 9.22.3 avisa que PostgreSQL 16 es posterior a la versión que declara haber probado. En local se verificaron la migración V1 y la recuperación de expedientes después de recrear el backend.

Para desarrollar Angular fuera de Docker usa `npm ci` y `npm start` desde `frontend/`, dejando levantados `postgres` y `backend` mediante Compose. No levantes simultáneamente el contenedor del frontend y `ng serve` en el mismo puerto. El proxy de Angular envía las peticiones al backend local en 8080.

Desde `backend/`, `.\gradlew.bat bootWar` genera `build/libs/verificador-artefactos.war` con el contexto WebLogic definido por el proyecto. Un despliegue fuera de Compose necesita configurar PostgreSQL, el directorio de evidencias y los ejecutables de Syft, Grype, Cosign y OPA. La ruta `/componentes` muestra el [kit de interfaz](frontend/UI.md).

Referencias técnicas. [SLSA Build v1](https://slsa.dev/spec/v1.2/build-provenance), [Syft y sus formatos de SBOM](https://oss.anchore.com/docs/guides/sbom/formats/), [verificación Sigstore con Cosign](https://docs.sigstore.dev/cosign/verifying/verify/) y [CLI de OPA](https://www.openpolicyagent.org/docs/cli).
