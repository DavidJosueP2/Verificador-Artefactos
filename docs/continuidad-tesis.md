# Consta Origen · Continuidad de la tesis y del software

## Alcance y decisiones de investigación

El marco verifica **composición, integridad y procedencia de una entrega antes de liberarla**. El software automatiza verificaciones, publica sus resultados y conserva un expediente. La tesis abarca también la selección de controles, la definición del perfil, el manejo de la evidencia y el protocolo de evaluación. Los tres objetivos específicos vigentes cubren definición, diseño e implementación. La versión de trabajo está en [objetivo general](../../propuesta_entrega_final/secciones/03_objetivo_general.tex), [objetivos específicos](../../propuesta_entrega_final/secciones/04_objetivos_especificos.tex) y [desarrollo del proyecto](../../propuesta_entrega_final/secciones/metodologia/desarrollo_proyecto.tex).

- La unidad de trabajo es una **entrega de versión**. Puede consistir en un WAR, JAR o ZIP, o en varias salidas de una compilación completa. Un frontend Angular aporta un directorio de distribución y un backend Spring Boot puede aportar uno o más archivos. El alcance del veredicto llega hasta las salidas y el perfil contrastados. La cobertura de una versión completa requiere una referencia autorizada de lo que debía entregarse.
- La muestra prevista abarca **varios sistemas**. Los documentos generales pueden referirse a ellos por modalidad o características. FORIS es el piloto técnico usado para comprobar el flujo de GitHub, SBOM y expediente. Su ejecución local aporta evidencia del piloto. La adopción de SBOM, los perfiles SLSA y el acceso para los sistemas de EEASA se confirman con la organización.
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

## Arquitectura y flujo normal

El proyecto Codex **Tesis Desarrollo** abre `D:/Nine Semester/Tesis`. El repositorio está en `verificador-artefactos/`, en la rama `develop` al preparar este relevo. Los materiales LaTeX y matrices están en dos carpetas hermanas. Revisar `git status` al retomar. Los cambios recientes del panorama SBOM pueden estar en el árbol de trabajo.

| Capa | Responsabilidad y puntos de entrada |
|---|---|
| Angular | Acceso normal con correo o GitHub, proyectos, historial, PR y expediente. `frontend/src/app/github/proyectos.routes.ts`, `verificaciones/reporte-revision.component.*`, `verificaciones/detalle-control.component.*` |
| Spring Boot | Contextos `verificacion`, `github` y `cuentas` con dominio, aplicación, infraestructura e interfaces. PostgreSQL y Flyway guardan cuentas, proyectos, cola, revisiones, resúmenes y evaluaciones |
| Worker | `scripts/constructor.py` reclama trabajos, obtiene fuentes por SHA, ejecuta el comando autorizado y devuelve las salidas configuradas, la bitácora y el SBOM de origen cuando puede producirlo |
| Evidencias | `EvaluadorSlsa`, `EvaluarContenedor`, `PerfilVerificacion`, `DiscoEvidencias`, `VerificacionesController` y `EspecificacionesControles`. Los archivos se guardan aparte de PostgreSQL y el informe registra sus SHA-256 |
| GitHub | `ConstruirEnServidor`, `FirmaDeConstruccion`, `WebhookGithubController`, `PublicarComentarioPr` y adaptadores de GitHub. Los checks y el comentario apuntan al expediente de la ejecución |

1. El usuario inicia sesión y vincula un repositorio visible para la instalación de la GitHub App. Configura el comando y las rutas de salida del monorepo. Se puede cambiar la configuración desde el verificador para reutilizar el flujo de build existente del proyecto vinculado.
2. Un PR admitido o una compilación manual genera un trabajo para un commit concreto. El modo servidor propio obtiene el ZIP de fuentes mediante la instalación y coteja el ID del repositorio. El modo GitHub Actions consume resultados de un workflow configurado.
3. En servidor propio el backend produce un Statement Build v1. El código actual incluye sujeto `entrega.zip`, `builder.id`, `buildType`, parámetros externos, repositorio y `gitCommit` en `resolvedDependencies` e `invocationId` con formato `urn:uuid:<id de construcción>`. El SBOM de origen puede quedar vinculado como subproducto por su SHA-256. El Statement local inspeccionado incluye `invocationId`; sus marcas `startedOn` y `finishedOn` requieren captura explícita si se van a evaluar.
4. La ruta preferida para ese constructor usa **Cosign con clave interna** y pin preconfigurado de la huella SHA-256 de la clave pública. La clave privada y su contraseña quedan en el servidor autorizado, fuera del trabajo de compilación. El modo alternativo keyless pertenece a otro perfil. El evaluador verifica con Cosign y OPA contrasta identidad e invocación según las expectativas del servicio. [Procedencia Build v1](https://slsa.dev/spec/v1.2/build-provenance) · [Verificación de artefactos SLSA](https://slsa.dev/spec/v1.2/verifying-artifacts)
5. El expediente guarda la copia evaluada, las evidencias y la decisión. Los clientes con autorización pueden descargar el artefacto y las evidencias del propietario. La descarga del artefacto coteja tamaño y huella. Los enlaces de GitHub llevan a la revisión concreta de la aplicación. El usuario puede navegar entre Resultado, SBOM, Evidencias y Bitácora y abrir cada ficha desde Resultado.

### Modelo de evaluación y compatibilidad

- La **especificación** está versionada en `backend/src/main/resources/controles/<id>-<versión>.json`. El resultado persistido es `EvaluacionControl` y cada paso es `VerificacionControl`. La ficha reutiliza estos contratos para mostrar resultado, especificación, evidencias y trazabilidad. La API resuelve la versión registrada y presenta expedientes antiguos según los datos disponibles. Las rutas que abren una ficha o descargan un archivo deben conservar autorización por cuenta, proyecto y revisión.
- `ACREDITADO` expresa una condición respaldada. `REFUTADO` expresa una contradicción demostrada. `INDETERMINADO` indica evidencia insuficiente o sin autoridad. `NO_APLICA` exige una condición de aplicación comprobada. `ERROR` identifica un fallo técnico del procedimiento. El historial distingue el estado del trabajo del veredicto del perfil.
- Los perfiles actuales son `eeasa-build-v1/1`, `eeasa-build-v1/constructor-clave-interna/1` y `eeasa-build-v1/spring-angular-clave-interna/1`. La decisión del perfil se obtiene de `Informe.decidir`. Hoy cualquier refutación del conjunto examinado devuelve `NO_SATISFACE_PERFIL` y `SATISFACE_PERFIL` exige el conjunto completo de `Resultado.Control` acreditado, una sola vez cada ID. El próximo lote requiere explicitar los miembros obligatorios por versión antes de ampliar el enum. Una evaluación preliminar, `NO_APLICA` o una falla técnica se interpretan según el perfil en que se ejecutaron.
- Los checks y comentarios deben usar el resultado persistido y el expediente correcto. Para actualizar el comentario de un PR, la instalación necesita permiso de escritura en Pull requests. El worker de comentarios mantiene su propio seguimiento. La comprobación de éxito de la integración distingue el estado del check, el comentario y la apertura del expediente.

## SBOM y decisiones de interfaz

- **Consta Origen** usa Consta en negrita sans serif y Origen en Fraunces cursiva. El kit Angular reutiliza componentes propios, iconos Lucide, variables CSS para el tema, Plus Jakarta Sans para los controles y superficies neutras con tarjetas sin bordes. El menú de cuenta agrupa perfil, cierre de sesión y los temas Claro, Oscuro y Sistema. La navegación principal parte de Proyectos. El acceso y el registro tienen su propia pantalla. [Guía de interfaz](../frontend/UI.md)
- Se conservan dos evidencias. `sbom.workspace.cdx.json` describe componentes detectados en manifiestos y archivos de bloqueo del commit. `sbom.cdx.json` describe componentes detectados al analizar los archivos de salida. Un inventario con cero componentes expresa la observación del analizador para esa fuente. La ficha y la descarga muestran la fuente y su huella.
- El parser CycloneDX conserva `bom-ref`, relaciones registradas, purl y licencias. Clasifica Directa, Transitiva, Directa y transitiva, Origen del grafo o No determinada según los caminos disponibles. Cuando el documento carece de raíz conectada, identifica los orígenes observables y declara ese alcance. Desde una dependencia se puede abrir la ficha de quien la requiere y seguir la cadena.
- La tabla y el grafo comparten búsqueda y filtros de relación, ecosistema y licencia. Cada etiqueta acepta varias opciones. Dentro de una etiqueta se admite cualquiera de las seleccionadas y entre etiquetas se exige que coincidan todas las activas. La X limpia una etiqueta. Cambiar la fuente del SBOM reinicia los filtros porque cambia el inventario.
- El grafo abre la vista general con los nodos y conexiones del SBOM. Al enfocar un componente se exploran los caminos de sus dependencias y de los componentes que lo requieren. El alcance es configurable hasta **Sin límite**, con visita única por referencia para manejar ciclos. Las coincidencias se resaltan y el resto queda atenuado. El grafo compacto muestra puntos y líneas. Al acercarse aparecen nombres y flechas. Se puede arrastrar, usar los controles de zoom, ajustar la vista y abrir una ficha desde un nodo. Código en `sbom-cyclonedx.ts`, `sbom-revision.component.*`, `sbom-grafo.ts` y `sbom-grafo.component.*`.
- Como punto de reproducción local, el expediente de FORIS `2af3a922-9332-488e-9749-1a08f02c5069` conserva un SBOM de workspace con **655 componentes y 1.401 conexiones registradas** y un SBOM de entrega con **0 componentes**. El grafo, filtros, navegación, ficha y descargas se verificaron con una copia del expediente en escritorio y móvil. La última comprobación de este flujo pasó 13 pruebas del SBOM y la compilación de Angular. Esta cifra pertenece a ese expediente, no al perfil en general.

## Desarrollo local y límites operativos

- Versiones de referencia fijadas en el repositorio: Spring Boot **2.7.12**, JDK **17** (bytecode Java 8 para el WAR), Gradle **8.3**, Angular **16.2.12**, Angular CLI **16.2.16**, Node **18.20.8**, npm **10.8.2**, PostgreSQL **16.13**, Flyway **9.22.3**, Tailwind **3.4.19**, Syft **1.38.2**, Cosign **2.6.1** y OPA **1.11.0**. Consultar la [tabla de herramientas](../README.md#herramientas-y-versiones) antes de modificar compatibilidad.
- La interfaz local se abre en `http://localhost:4200/proyectos`. Desde `frontend/`, `npm ci` instala las dependencias y `npm start` levanta el proxy hacia `127.0.0.1:8080`. Desde `backend/`, `.\gradlew.bat bootRun` usa el `.env` local y `.\gradlew.bat bootWar` genera el WAR. PostgreSQL necesita estar activo antes del backend. Los binarios y las variables esperadas están en el README y `.env.example`. Conservar la base y el directorio de evidencias al mover una instalación.
- El túnel temporal de Cloudflare apunta al relay de webhooks en `127.0.0.1:8081` iniciado mediante `python scripts/webhook_local.py`. La URL temporal se actualiza en GitHub cuando cambie. El callback local de login conserva el origen de Angular. `GITHUB_UI_URL` debe apuntar al frontend que abrirá el usuario del PR. [Configuración GitHub](../README.md#github-app-en-local)
- El frontend y el backend se pueden ejecutar localmente fuera de Docker. El **worker actual de servidor propio sí ejecuta la compilación en Docker** en la máquina de construcción. La instalación empresarial sin Docker todavía requiere definir y validar otro ejecutor aislado o un servicio de construcción autorizado. La vía existente de GitHub Actions es distinta del objetivo de un constructor interno. Mantener los secretos y el token del worker en el entorno autorizado, fuera del repositorio y de la evidencia compartida.

## Qué retomar

1. Ejecutar las pruebas de referencia y comprobar las versiones de fichas y perfiles en el estado real del árbol de trabajo.
2. Revisar la [propuesta para los siguientes cinco controles](prompt-lote-2-controles.md). Es una secuencia de implementación justificada por las fuentes que se pueden contrastar en el constructor actual. La pertinencia académica, el orden de implementación y la obligatoriedad del perfil se establecen con criterios distintos.
3. Mantener como pendientes el piloto institucional multisistema, los criterios independientes de concordancia, el ejecutor de producción y la delimitación de las evidencias que aprobará EEASA. Este relevo documenta el trabajo previo y deja preparado el siguiente lote.
