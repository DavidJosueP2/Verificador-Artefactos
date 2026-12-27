# Consta Origen · Continuidad de la tesis y del software

**Punto de partida para nuevos chats.** El producto dispone de 27 controles evaluables en el perfil interno `/4` (25 derivados del OE1 y 2 locales). Hay 18 unidades representadas, seis completas en el alcance de los controles académicos y doce parcialmente implementadas. Para ampliar el perfil, utilizar la [guía de implementación de nuevos controles](implementacion-controles.md), la [matriz de selección y validación más reciente](lote-4-controles.md) y [UI.md](../frontend/UI.md) para el diseño.

## Alcance y decisiones de investigación

El marco verifica **composición, integridad y procedencia de una entrega antes de liberarla**. El software automatiza verificaciones, publica sus resultados y conserva un expediente. La tesis abarca también la selección de controles, la definición del perfil, el manejo de la evidencia y el protocolo de evaluación. Los tres objetivos específicos vigentes cubren definición, diseño e implementación. La versión de trabajo está en [objetivo general](../../propuesta_entrega_final/secciones/03_objetivo_general.tex), [objetivos específicos](../../propuesta_entrega_final/secciones/04_objetivos_especificos.tex) y [desarrollo del proyecto](../../propuesta_entrega_final/secciones/metodologia/desarrollo_proyecto.tex).

- La unidad de trabajo es una **entrega de versión**. Puede consistir en un WAR, JAR o ZIP, o en varias salidas de una compilación completa. Un frontend Angular aporta un directorio de distribución y un backend Spring Boot puede aportar uno o más archivos. El alcance del veredicto llega hasta las salidas y el perfil contrastados. La cobertura de una versión completa requiere una referencia autorizada de lo que debía entregarse.
- La muestra prevista abarca **varios sistemas**. Los documentos generales pueden referirse a ellos por modalidad o características. FORIS es el piloto técnico usado para comprobar el flujo de GitHub, SBOM y expediente. Su ejecución local aporta evidencia del piloto. La adopción de SBOM, los perfiles SLSA y el acceso para los sistemas de EEASA se confirman con la organización.
- Para las siguientes pruebas técnicas de incorporación y revisión de entregas se utilizará el fork `DavidJosueP2/Overleaf-Project`, con frontend Angular/npm y backend Spring Boot/Maven. El operador realizará el registro y la autorización de firma desde la interfaz, con orientación paso a paso. FORIS conserva su función de piloto histórico.
- Las métricas iniciales son **concordancia con una referencia y tiempo de ejecución**. Preparar resultados esperados de forma independiente, identificar la primera ejecución de cada caso, conservar las repeticiones aparte e informar errores. Una nueva versión del perfil abre una serie distinta. La concordancia incluye clasificar correctamente los casos indeterminados. Se mantienen diferenciadas la duración de construcción, la duración de revisión y la duración de cada control cuando existan tres medidas.
- **SLSA v1.2** fundamenta el análisis de Build y Source. **OWASP SPVS** orienta la seguridad del proceso de entrega y **CycloneDX** expresa el inventario. Las fichas locales y la decisión del perfil tienen un alcance definido para el verificador. Los niveles Build y Source requieren su propia evaluación y evidencias. [Índice de SLSA v1.2](https://slsa.dev/spec/v1.2/) · [OWASP Secure Pipeline Verification Standard](https://owasp.org/projects/secure-pipeline-verification-standard-spvs) · [Ficha F1](../../estudio_slsa/ficha_f1.tex)
- **NIST RMF** se usa mediante una adaptación justificada para el desarrollo del marco, con tareas rastreables y responsabilidades diferenciadas. Las tareas de autorización, evaluación institucional y seguimiento operativo que dependan de EEASA se documentan según su alcance y responsable. SP 800-53 da estructura a la especificación, 800-53B orienta la adaptación al contexto y 800-53A aporta objetivos, objetos, métodos y determinaciones de evaluación. OSCAL aporta un modelo conceptual para separar catálogo, resultados y evidencias. [Adaptación RMF](../../estudio_slsa/adaptacion_rmf_eeasa.tex) · [RMF Rev. 2](https://csrc.nist.gov/pubs/sp/800/37/r2/final) · [800-53 Rev. 5](https://csrc.nist.gov/pubs/sp/800/53/r5/upd1/final) · [800-53B](https://csrc.nist.gov/pubs/sp/800/53/b/upd1/final) · [800-53A Rev. 5](https://csrc.nist.gov/pubs/sp/800/53/a/r5/final)

## Trazabilidad de los controles

La derivación académica parte del inventario de requisitos Build y Source y conserva **333 candidaturas → 64 unidades → 135 controles derivados**. Las cantidades describen niveles distintos de análisis. K1 identifica contenido evaluable, K2 mide relación directa con el objetivo, K3 documenta dependencias entre condiciones, K4 establece activación por escenario y K5 fundamenta la garantía preservada. La disponibilidad actual de evidencia se estudia después de la pertinencia. K4 `?` queda abierto para el escenario de EEASA. Las modalidades del texto de SLSA distinguen obligaciones, recomendaciones, permisos y guías. [Protocolo K1–K5](../../estudio_slsa/protocolo_seleccion_oe1.tex) · [Derivación de controles](../../estudio_slsa/controles_verificacion_oe1.tex)

| Fuente | Para qué retomarla |
|---|---|
| [Inventario original](../../estudio_slsa/inventario_slsa_v1_2.csv) | Ubicar el requisito y su versión fija |
| [Selección Build](../../estudio_slsa/seleccion_build_k1_k5.csv) y [selección Source](../../estudio_slsa/seleccion_source_k1_k5.csv) | Consultar el fundamento de cada inclusión, exclusión o reserva |
| [Unidades](../../estudio_slsa/unidades_oe1.csv) y [trazabilidad de 333 candidaturas](../../estudio_slsa/trazabilidad_333.csv) | Rastrear la consolidación |
| [Catálogo OE1](../../estudio_slsa/catalogo_controles_oe1.csv), [vínculos por disposición](../../estudio_slsa/vinculos_controles_oe1.csv) y [traza final](../../estudio_slsa/trazabilidad_controles_333.csv) | Justificar cada control y distinguir disposiciones propias y de apoyo |
| [Catálogo del producto](../backend/src/main/resources/slsa/catalogo.json) | Consultar los identificadores y referencias expuestos por el verificador |

### Primer lote implementado

| Control | Qué determina en el perfil actual |
|---|---|
| LOCAL-01 | Legibilidad y límites del contenedor. Inventario de rutas y huellas SHA-256 observadas |
| LOCAL-02 | Generación y comprobaciones del SBOM disponible para el perfil. El alcance varía según la entrega y el workspace |
| CV-B08.1 | Tipo exacto del predicado Build v1 |
| CV-B07.1 | Estructura del Statement y objetos principales del predicado |
| CV-B07.2 | Presencia explícita de una URI que identifica al constructor |
| CV-B04.1 | Correspondencia del sujeto por nombre único y SHA-256 con el archivo recibido |
| CV-B14.2 | Verificación de la firma de los bytes originales mediante Cosign y el perfil de confianza |
| CV-B15.3 | Autorización de la pareja formada por el firmante autenticado y el constructor |
| CV-B17.1 | Correspondencia exacta del tipo de construcción y los parámetros previstos, evaluada con OPA |
| CV-B17.2 | Tratamiento de parámetros externos no previstos por la política |

Las dos comprobaciones `LOCAL` pertenecen al perfil propio. Las ocho `CV` tienen trazabilidad al OE1. Acreditar el inventario indica que se observaron archivos y huellas. Autenticar el Statement responde por los bytes firmados y exige, por separado, confiar en el firmante y contrastar lo declarado con referencias independientes.

### Segundo lote implementado

| Control | Qué determina en los perfiles internos /2 |
|---|---|
| CV-T01.2 | Asociación autorizada entre producto, repositorio canónico y constructor |
| CV-B19.1 | Correspondencia de la fuente principal solicitada y efectivamente recibida por SHA, URI y huellas del traslado |
| CV-B21.1 | Correlación de la invocación con la cola y los tiempos declarados que tengan una referencia |
| CV-B04.2 | Asociación del producto a la ejecución, recibo de empaquetado, raíces autorizadas y huellas |
| CV-B09.1 | Recuperación de procedencia y asociación con el producto en el canal del expediente autorizado |

La [matriz y validación del lote 2](lote-2-controles.md) conserva la selección, la fuente normativa fijada, las precondiciones, el contrato y la reproducción. El [prompt del lote 2](prompt-lote-2-controles.md) se conserva como referencia de planificación histórica. El [prompt del lote 3](prompt-lote-3-controles.md) se conserva como planificación histórica.

### Tercer lote implementado

| Control | Qué determina en Servidor propio |
|---|---|
| CV-B03.1 | Emisión de los bytes de procedencia para el trabajo y producto exactos |
| CV-B03.2 | Proceso de producción y entradas principales según el plan autorizado |
| CV-B20.1 | Correspondencia de imágenes y recursos de preparación observados por componente |
| CV-B10.2 | Resolución inequívoca del acompañante individual en el canal privado |
| CV-B11.1 | Conservación de los bytes desde la publicación hasta la lectura de la evaluación |

La [matriz de selección y validación](lote-3-controles.md) documenta fuentes, límites, casos sintéticos y tiempos. Los nuevos resultados requieren las referencias independientes y las precondiciones de sus fichas. Las claves y la autorización continúan siendo gestionadas por el operador. El identificador del perfil se registra con la revisión y el motor consulta sus controles obligatorios. Las fases de investigación se documentan según la regla de arquitectura de [AGENTS.md](../AGENTS.md) y la [guía](implementacion-controles.md).

### Contrato, autoría y cobertura de la procedencia

| Control | Condición de evaluación |
|---|---|
| CV-B18.1 | Definición versionada, esquemas, ejemplo e inicio autorizado |
| CV-B18.2 | Clasificación interna, externa e implícita y correspondencia con la ejecución |
| CV-B12.2 | Autoridad de emisión y recepción autenticada de la plataforma |
| CV-B13.3 | Origen documentado y captura contemporánea de los campos |
| CV-B21.2 | Utilidad y trazabilidad de los productos secundarios |
| CV-B13.2 | Atribución y contraste de los grupos de campos emitidos |
| CV-B06.2 | Cobertura de las categorías y hechos observables previstos |

La [matriz de selección y validación](lote-4-controles.md) recoge las disposiciones, dependencias y casos del contrato. El servicio publica el documento versionado de la URN del tipo de construcción y conserva la copia fijada por huella junto con el mapa de orígenes. Los contrastes se reutilizan según los controles exigidos por el perfil persistido. La cobertura de las garantías de plataforma y las referencias institucionales conserva sus reservas.

Se comprobó el PR real 1 del fork Overleaf en PostgreSQL para el commit `62341808c154ce67080a34fb9e2d333dcd2b3aee` y la revisión `18fad2d1-5bc9-496d-baa8-6c7cd9a8ebff`. Su perfil Spring Boot y Angular /3 acreditó veinte controles. El operador confirmó el éxito. El registro anterior contiene 1530 observaciones Maven, 955 npm y dos imágenes. Su Statement tiene 2488 descriptores de recursos incluyendo la fuente Git.

## Arquitectura y flujo normal

El proyecto Codex **Tesis Desarrollo** abre `D:/Nine Semester/Tesis`. El repositorio está en `verificador-artefactos/`. Los materiales LaTeX y matrices están en dos carpetas hermanas. Revisar la rama y `git status` al retomar. Preservar el trabajo local existente.

| Capa | Responsabilidad y puntos de entrada |
|---|---|
| Angular | Acceso normal con correo o GitHub, proyectos, historial, PR y expediente. `frontend/src/app/github/proyectos.routes.ts`, `verificaciones/reporte-revision.component.*`, `verificaciones/detalle-control.component.*` |
| Spring Boot | Contextos `verificacion`, `github` y `cuentas` con dominio, aplicación, infraestructura e interfaces. PostgreSQL y Flyway guardan cuentas, proyectos, cola, revisiones, resúmenes y evaluaciones |
| Worker | `scripts/constructor.py` reclama trabajos, obtiene fuentes por SHA, ejecuta el comando autorizado y devuelve las salidas configuradas, la bitácora y el SBOM de origen cuando puede producirlo |
| Evidencias | `EvaluadorSlsa`, `EvaluarContenedor`, `PerfilVerificacion`, `DiscoEvidencias`, `VerificacionesController` y `EspecificacionesControles`. Los archivos se guardan aparte de PostgreSQL y el informe registra sus SHA-256 |
| GitHub | `ConstruirEnServidor`, `FirmaDeConstruccion`, `WebhookGithubController`, `PublicarComentarioPr` y adaptadores de GitHub. Los checks y el comentario apuntan al expediente de la ejecución |

1. El usuario inicia sesión y vincula un repositorio visible para la instalación de la GitHub App. En Servidor propio configura uno o varios componentes, cada uno con nombre, directorio de trabajo, entorno de compilación, comando y salidas relativas. El worker obtiene una copia y prepara las dependencias por componente. Las salidas se reúnen en una entrega con sus rutas. Para workspaces con lockfile compartido se utiliza la raíz del repositorio y el comando específico del componente. La detección de manifiestos recomienda un entorno y el operador puede elegirlo.
2. Un PR admitido o una compilación manual genera un trabajo para un commit concreto. El modo servidor propio obtiene el ZIP de fuentes mediante la instalación y coteja el ID del repositorio. El modo GitHub Actions consume resultados de un workflow configurado.
3. En servidor propio el backend produce un Statement Build v1. El código incluye sujeto `entrega.zip`, `builder.id`, `buildType`, parámetros externos, repositorio y `gitCommit` en `resolvedDependencies` e `invocationId` con formato `urn:uuid:<id de construcción>`. El SBOM de origen puede quedar vinculado como subproducto por su SHA-256. El registro de construcción conserva las referencias de fuente, trabajo, recibo, producto, evento de emisión y recursos de preparación. El índice de publicación inicial se fija en PostgreSQL y se coteja mediante la lectura del canal privado. Los tiempos se correlacionan con los eventos registrados, conforme al contrato de CV-B21.1.
4. La ruta preferida para ese constructor usa **Cosign con clave interna** y pin preconfigurado de la huella SHA-256 de la clave pública. La clave privada y su contraseña quedan en el servidor autorizado, fuera del trabajo de compilación. El modo alternativo keyless pertenece a otro perfil. El evaluador verifica con Cosign y OPA contrasta identidad e invocación según las expectativas del servicio. [Procedencia Build v1](https://slsa.dev/spec/v1.2/build-provenance) · [Verificación de artefactos SLSA](https://slsa.dev/spec/v1.2/verifying-artifacts)
5. El expediente guarda la copia evaluada, las evidencias y la decisión. Los clientes con autorización pueden descargar el artefacto y las evidencias del propietario. La descarga del artefacto coteja tamaño y huella. El nombre muestra proyecto, commit abreviado y nombre original. La descarga añade el prefijo de la revisión, según [la convención de evidencias](implementacion-controles.md#evidencias-y-descargas). Los enlaces de GitHub llevan a la revisión concreta. El usuario puede navegar entre Resultado, SBOM, Evidencias y Bitácora y abrir cada ficha desde Resultado.

### Entornos, autorización y preparación automática

- El catálogo de **Entornos** ofrece las imágenes separadas de npm/Node, Maven/Java y Gradle/Java. El worker guarda copias verificadas en `~/.consta/imagenes` y recupera las imágenes activas al descubrir que faltan. Si tampoco existe una copia válida, prepara la imagen desde su origen fijado. Las huellas distintas requieren autorización nueva. El catálogo y el selector de Configuración usan los mismos nombres y logotipos SVG. Los filtros de ecosistema, estado y Java son etiquetas combinables.
- La autorización de firma desde la interfaz es un documento firmado por la clave de la cuenta autorizadora, con validación de titularidad, rol local y administración GitHub. La aprobación vincula identidad del repositorio, ramas, vigencia, perfil, comandos, salidas, componentes y huellas de imágenes. La clave personal se gestiona desde Mi perfil y se respalda como PKCS#8 PEM cifrado (PBES2/PBKDF2-SHA256/AES-256-CBC); los respaldos anteriores se pueden convertir. El registro y la renovación requieren prueba de posesión; la revocación por pérdida exige reconectar GitHub. La cadena de claves está anclada fuera de PostgreSQL y la evaluación histórica utiliza la clave vigente en la fecha de aprobación. Las claves retiradas suspenden futuras firmas hasta una nueva autorización. La clave Cosign del constructor pertenece al servicio. Consultar [README](../README.md#autorizaciones-de-firma-desde-la-interfaz) antes de modificar este flujo.
- La preparación automática de dependencias del worker usa `scripts/dependencias.py`, el almacén del host `~/.consta/dependencias`, huellas de manifiestos y copias privadas en cada trabajo. Una caché vacía se prepara en la siguiente ejecución; los cambios de manifiestos disparan su comprobación. El comando de compilación corre sin red. El inventario y el análisis Grype conservan sus propios datos y resultados. [Operación y límites de dependencias y SCA](inventario-sca.md).
- La configuración de nuevos proyectos incluye detección de componentes, comandos y salidas, y validación previa de los requisitos consultados. `entornos/Requisitos.java` extrae metadatos seguros del árbol y los manifiestos de GitHub. `frontend/src/app/github/deteccion-compilacion.ts` propone configuraciones de npm/workspaces, Angular, Vite, TypeScript, Maven y Gradle. El operador conserva la edición manual. La validación previa informa de condiciones de configuración, disponibilidad y compatibilidad; el worker verifica dependencias, ejecución y salidas del commit real. El veredicto de los controles sigue procediendo del expediente de la revisión.

### Modelo de evaluación y compatibilidad

- La **especificación** está versionada en `backend/src/main/resources/controles/<id>-<versión>.json`. El resultado persistido es `EvaluacionControl` y cada paso es `VerificacionControl`. La ficha reutiliza estos contratos para mostrar resultado, especificación, evidencias y trazabilidad. La API resuelve la versión registrada y presenta expedientes antiguos según los datos disponibles. Las rutas que abren una ficha o descargan un archivo deben conservar autorización por cuenta, proyecto y revisión.
- `ACREDITADO` expresa una condición respaldada. `REFUTADO` expresa una contradicción demostrada. `INDETERMINADO` indica evidencia insuficiente o sin autoridad. `NO_APLICA` exige una condición de aplicación comprobada. `ERROR` identifica un fallo técnico del procedimiento. El historial distingue el estado del trabajo del veredicto del perfil.
- Los perfiles históricos `eeasa-build-v1/1`, `eeasa-build-v1/constructor-clave-interna/1` y `eeasa-build-v1/spring-angular-clave-interna/1` exigen diez controles. Los perfiles internos `eeasa-build-v1/constructor-clave-interna/2` y `eeasa-build-v1/spring-angular-clave-interna/2` exigen quince. Los perfiles internos `eeasa-build-v1/constructor-clave-interna/3` y `eeasa-build-v1/spring-angular-clave-interna/3` exigen veinte. Los perfiles `eeasa-build-v1/constructor-clave-interna/4` y `eeasa-build-v1/spring-angular-clave-interna/4` exigen veintisiete. `Informe.obligatorios` delimita por versión los miembros del perfil. `Informe.decidir` devuelve `NO_SATISFACE_PERFIL` ante una refutación y `SATISFACE_PERFIL` cuando cada miembro obligatorio está acreditado exactamente una vez. Los casos restantes quedan `NO_DETERMINADA`. Un nuevo conjunto obligatorio requiere su propia versión; los expedientes existentes se leen con el informe y la ficha persistidos.
- Los checks y comentarios deben usar el resultado persistido y el expediente correcto. Para actualizar el comentario de un PR, la instalación necesita permiso de escritura en Pull requests. El worker de comentarios mantiene su propio seguimiento. La comprobación de éxito de la integración distingue el estado del check, el comentario y la apertura del expediente.

## SBOM y decisiones de interfaz

- **Consta Origen** usa Consta en negrita sans serif y Origen en Fraunces cursiva. El kit Angular reutiliza componentes propios, iconos Lucide, variables CSS para el tema, Plus Jakarta Sans para los controles y superficies neutras con tarjetas sin bordes. El menú de cuenta agrupa perfil, cierre de sesión y los temas Claro, Oscuro y Sistema. La navegación principal parte de Proyectos. El acceso y el registro tienen su propia pantalla. [Guía de interfaz](../frontend/UI.md)
- Proyectos permite buscar por nombre o repositorio y combinar etiquetas de estado, fuente, ecosistema y última revisión. El listado incorpora los componentes y las herramientas configuradas, y la actividad más reciente de cada proyecto. Para configuraciones anteriores al catálogo, los logotipos se derivan del comando registrado y del entorno predeterminado del constructor. `GithubPostgres.proyectos` obtiene la actividad en la misma consulta, con los registros locales de ambas modalidades de construcción.
- Se conservan dos evidencias. `sbom.workspace.cdx.json` describe componentes detectados en manifiestos y archivos de bloqueo del commit. `sbom.cdx.json` describe componentes detectados al analizar los archivos de salida. Un inventario con cero componentes expresa la observación del analizador para esa fuente. La ficha y la descarga muestran la fuente y su huella.
- El parser CycloneDX conserva `bom-ref`, relaciones registradas, purl y licencias. Clasifica Directa, Transitiva, Directa y transitiva, Origen del grafo o No determinada según los caminos disponibles. Cuando el documento carece de raíz conectada, identifica los orígenes observables y declara ese alcance. Desde una dependencia se puede abrir la ficha de quien la requiere y seguir la cadena.
- La tabla y el grafo comparten búsqueda y filtros de relación, ecosistema y licencia. Cada etiqueta acepta varias opciones. Dentro de una etiqueta se admite cualquiera de las seleccionadas y entre etiquetas se exige que coincidan todas las activas. El estándar de etiquetas muestra el nombre seguido de dos puntos, un máximo de dos valores, puntos suspensivos si hay más y el contador total. Cada etiqueta tiene su propia limpieza y la X al final del grupo restablece todos los filtros y la búsqueda. Cambiar la fuente del SBOM reinicia los filtros porque cambia el inventario.
- Inventario y análisis SCA consultan los SBOM realmente registrados, sus apariciones por revisión y los resultados de Grype con historial. Los avisos son informativos en los perfiles actuales. Su incorporación a un nuevo control o a un bloqueo de liberación exige una selección, alcance, política y ficha propios. [Inventario y SCA](inventario-sca.md).
- El grafo abre la vista general con los nodos y conexiones del SBOM. Al enfocar un componente se exploran los caminos de sus dependencias y de los componentes que lo requieren. El alcance es configurable hasta **Sin límite**, con visita única por referencia para manejar ciclos. Las coincidencias se resaltan y el resto queda atenuado. El grafo compacto muestra puntos y líneas. Al acercarse aparecen nombres y flechas. Se puede arrastrar, usar los controles de zoom, ajustar la vista y abrir una ficha desde un nodo. Código en `sbom-cyclonedx.ts`, `sbom-revision.component.*`, `sbom-grafo.ts` y `sbom-grafo.component.*`.
- Como punto de reproducción local, el expediente de FORIS `2af3a922-9332-488e-9749-1a08f02c5069` conserva un SBOM de workspace con **655 componentes y 1.401 conexiones registradas** y un SBOM de entrega con **0 componentes**. El grafo, filtros, navegación, ficha y descargas se verificaron con una copia del expediente en escritorio y móvil. La última comprobación de este flujo pasó 13 pruebas del SBOM y la compilación de Angular. Esta cifra pertenece a ese expediente, no al perfil en general.

## Desarrollo local y límites operativos

- Versiones de referencia fijadas en el repositorio: Spring Boot **2.7.12**, JDK **17** (bytecode Java 8 para el WAR), Gradle **8.3**, Angular **16.2.12**, Angular CLI **16.2.16**, Node **18.20.8**, npm **10.8.2**, PostgreSQL **16.13**, Flyway **9.22.3**, Tailwind **3.4.19**, Syft **1.38.2**, Cosign **2.6.1** y OPA **1.11.0**. Consultar la [tabla de herramientas](../README.md#herramientas-y-versiones) antes de modificar compatibilidad.
- En Windows, desde la raíz del repositorio, `./iniciar.ps1` inicia o reutiliza los servicios locales y muestra su estado. `./iniciar.ps1 -Estado` diagnostica y `./iniciar.ps1 -SinTunel` omite el túnel. El frontend abre en `http://localhost:4200/proyectos`. El README documenta dependencias, requisitos de la instalación y arranque individual. Conservar la base PostgreSQL, el directorio de evidencias y las claves autorizadas al mover una instalación.
- El túnel temporal de Cloudflare apunta al relay de webhooks en `127.0.0.1:8081` iniciado mediante `python scripts/webhook_local.py`. La URL temporal se actualiza en GitHub cuando cambie. El callback local de login conserva el origen de Angular. `GITHUB_UI_URL` debe apuntar al frontend que abrirá el usuario del PR. [Configuración GitHub](../README.md#github-app-en-local)
- El frontend y el backend se pueden ejecutar localmente fuera de Docker. El **worker actual de servidor propio sí ejecuta la compilación en Docker** en la máquina de construcción. La instalación empresarial sin Docker todavía requiere definir y validar otro ejecutor aislado o un servicio de construcción autorizado. La vía existente de GitHub Actions es distinta del objetivo de un constructor interno. Mantener los secretos y el token del worker en el entorno autorizado, fuera del repositorio y de la evidencia compartida.

## Qué retomar

1. Ejecutar las pruebas de referencia y comprobar las versiones de fichas y perfiles en el estado real del árbol de trabajo.
2. Repetir con el operador el [piloto técnico de Overleaf](piloto-overleaf.md) para obtener una revisión con el contrato vigente. La revisión previa de veinte controles ya se observó satisfactoria. Para los siguientes controles, aplicar la [guía de implementación](implementacion-controles.md) desde la matriz académica, el código real y las evidencias disponibles.
3. Mantener como pendientes el piloto institucional multisistema, los criterios independientes de concordancia, el ejecutor de producción y la delimitación de las evidencias que aprobará EEASA. Actualizar esta continuidad y enlazar la matriz y los resultados de cada lote al cerrarlo.

### Validación del relevo

El 26 de diciembre de 2026 se ejecutó el lanzador integrado `backend/src/test/python/lote_dos.py` con 62 pruebas de backend superadas, incluidas la base PostgreSQL desechable, el worker privado, los perfiles históricos y las descargas contextualizadas. Se superaron las 30 pruebas del frontend y la compilación Angular terminó correctamente con los avisos existentes de presupuesto de tamaño y dependencia CommonJS de semver. La navegación y las descargas de artefacto y evidencia se probaron en Chromium con datos sintéticos, en escritorio claro y móvil oscuro. Los documentos de selección y los resultados históricos de los lotes conservan sus propios registros y fechas de validación.

El 27 de diciembre de 2026 se completó la suite de 72 pruebas de backend con PostgreSQL desechable, el constructor y las nuevas evidencias, y 37 pruebas de Angular. Se comprobó la compilación y las cinco fichas en navegador, en escritorio claro y móvil oscuro. Los lanzadores vigentes son `backend/src/test/python/integracion_constructor.py` e `integracion_resolucion.py`. Los resultados sintéticos, sus referencias, tiempos y procedimientos se encuentran en [la matriz y validación](lote-3-controles.md). En esa fecha quedó pendiente la ejecución real de Overleaf, confirmada posteriormente en el expediente indicado arriba.

La instalación local registró V15 y V16 como aplicadas. El catálogo activo devolvió 18 controles OE1 disponibles. Con la cola vacía se actualizó el proceso del constructor y el diagnóstico local mostró 9/9 servicios disponibles. El PR real fue evaluado con el perfil /3. La nueva revisión con el perfil /4 requiere un nuevo commit autorizable del titular.

El 27 de diciembre de 2026 la suite del contrato y procedencia registró 83 pruebas integradas de backend superadas, 37 de Angular y dos tamaños de pantalla en navegador. Se observaron 27 controles acreditados en el caso sintético `a8e40dd9-ebcd-4f0d-9cc4-6819e0a59bb3`. El backend activo expone el contrato público y 25 controles OE1 disponibles y el constructor se actualizó con la cola vacía. Los 9/9 servicios están disponibles para una nueva ejecución autorizada. [Matriz y resultados](lote-4-controles.md).
