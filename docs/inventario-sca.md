# Dependencias, inventario y análisis de composición

## Uso

El constructor prepara las dependencias al recibir la primera construcción de un proyecto y comprueba los cambios en cada revisión. No hay que registrar el proyecto por segunda vez. Los proyectos que usan GitHub Actions mantienen su propio proceso de compilación. El backend incorpora los SBOM que recibe y los que produce al verificar la entrega.

En **Inventario**, selecciona el ámbito, busca por nombre o PURL y combina los filtros. La API devuelve 25 versiones por página. Abre una versión para consultar sus apariciones, su familia y las revisiones que la utilizan. En **Revisión → SBOM**, selecciona el origen, revisa el resumen y abre el componente desde la tabla o el grafo. Los avisos pertenecen al análisis seleccionado. El historial permite descargar cada informe y solicitar una reevaluación del SBOM desde la vista más reciente.

Los avisos son informativos. No cambian el veredicto, los 15 controles, el check de GitHub, el perfil ni los manifiestos. Tampoco demuestran alcanzabilidad. Una versión corregida procede del aviso del proveedor.

## Operación

- Compose instala Grype 0.124.0 con la imagen fijada por versión y digest. El volumen de datos del backend conserva `/app/data/grype` y las evidencias. PostgreSQL conserva el inventario, las ejecuciones y los informes JSON originales. Incluye ambas ubicaciones en el respaldo.
- En Windows amd64, desde la raíz, ejecuta `./scripts/instalar-grype.ps1` antes de arrancar el backend. El script comprueba el SHA-256 del ZIP oficial. También se admite `VERIFICADOR_HERRAMIENTAS_GRYPE` con una ruta absoluta al ejecutable. La versión debe coincidir. El directorio predeterminado en desarrollo es `backend/data/grype` si se inicia desde backend.
- `VERIFICADOR_SCA_DIRECTORIO` fija dónde se conserva la base. `VERIFICADOR_SCA_INTERVALO_HORAS` vale 24 por defecto. Reserva espacio para la base de varios GB y su actualización temporal. La primera actualización necesita salida hacia el proveedor de Grype. La tarea comprueba el estado local cada hora y reintenta fallos en 15 minutos. Usa un solo backend propietario de la base de Grype de esta instalación.
- El worker admite `--dependencias RUTA` y `--cuota-mib 4096`. La ubicación predeterminada es `~/.consta/dependencias`, fuera de los volúmenes efímeros de Docker. Configura una ruta local del operador, independiente de los repositorios y de las salidas. La cuota se aplica al podar el almacén entre preparaciones. El espacio transitorio de un trabajo requiere capacidad adicional.
- Un volumen de trabajo eliminado no afecta a la caché del host. Si desaparece la caché, el siguiente trabajo vuelve a solicitar los objetos necesarios. Si desaparece la base de Grype, se necesita una actualización correcta para volver a analizar. Si se pierde un SBOM del disco, restaura el archivo de su respaldo. Solo se indexan bytes cuyo SHA-256 coincide con el registrado. Se reintentan las evidencias ausentes en una hora o por solicitud manual.

## Preparación aislada

El worker identifica manifiestos y módulos antes de ejecutar el comando. La huella SHA-256 incluye rutas y contenidos, configuración del proyecto, comando, proyecto, versión del procedimiento, sistema, arquitectura y el ID de la imagen local. Las capas de la imagen fijan Node, npm y las herramientas Java. El worker no cambia versiones ni sustituye `npm ci` por `npm install`.

### npm

Se admiten lockfiles v2 y v3, incluido `npm-shrinkwrap.json`, workspaces y enlaces relativos internos. Se recorren las entradas resueltas, incluidas las transitivas, de desarrollo, peer y opcionales. El contador representa contenidos distintos del lockfile, que pueden incluir plataformas distintas de la de ejecución.

Se aceptan tarballs HTTPS de registry.npmjs.org con SRI SHA-256, SHA-384 o SHA-512. La descarga rechaza redirecciones y se verifica antes de publicar el objeto de forma atómica. Se permite una semilla pública anterior mediante `--cache`, también sujeta a verificación de integridad. La copia efímera utiliza la estructura de contenidos de la caché nativa de npm. Si cambió la huella, npm valida la resolución mediante `npm ci --offline --dry-run --ignore-scripts --no-audit` sobre una copia de los manifiestos. La instalación completa se hace una vez en el comando configurado, por ejemplo `npm ci --offline --no-audit --no-fund && npm run build`.

No se admiten credenciales del proyecto, registros privados, Git, tarballs externos, enlaces fuera del proyecto ni opciones arbitrarias de .npmrc. Los ajustes permitidos están enumerados en [dependencias.py](../scripts/dependencias.py). Los scripts de instalación se ejecutan exclusivamente en la compilación aislada. Una descarga que falte en esa fase falla sin habilitar Internet.

### Maven y Gradle

El catálogo de entornos ofrece Maven y Gradle con Java 17 o 21, separados de los entornos npm/Node. Las configuraciones históricas pueden conservar una imagen combinada. En los componentes Java se usan dos contenedores separados sin red. El de preparación usa un espejo HTTP de loopback y envía por la entrada y salida estándar únicamente peticiones de rutas. El proceso del host valida las rutas y descarga objetos de Maven Central por HTTPS. Conserva su SHA-256 local para detectar corrupción. El contenido producido por plugins, extensiones o lógica Gradle se conserva únicamente en la copia temporal de ese trabajo.

Para resolver plugins del ciclo de Maven se ejecuta `mvn -B -ntp -DskipTests package` en la copia aislada. Esto puede repetir parte de la compilación. Gradle resuelve las configuraciones disponibles de todos los subproyectos mediante un init script temporal. La construcción final debe usar las herramientas de la imagen y opciones offline, por ejemplo `mvn -o package` o `gradle --offline build`. El servicio de loopback ya no está presente en esa construcción.

El soporte inicial cubre versiones fijas en Maven Central y módulos bajo un proyecto raíz. Los wrappers requieren una distribución local de confianza en `gradle/wrapper/dists` o `.m2/wrapper/dists` dentro de la semilla de `--cache-java`. No se descargan distribuciones, toolchains, versiones dinámicas, snapshots ni artefactos de portales privados. Perfiles no activos en la preparación, plugins exclusivos de otros portales y tareas personalizadas pueden exigir recursos adicionales y fallar offline. La resolución Java se repite por trabajo para no compartir una caché modificada por código del proyecto.

### Concurrencia y mantenimiento

Un bloqueo de archivo del sistema operativo protege las escrituras y la poda. El worker recupera descargas parciales tras reiniciar, valida los objetos al usarlos y los publica con reemplazo atómico. Cuando se supera la cuota, retira primero los de uso menos reciente. La compilación utiliza copias privadas, de modo que la poda no invalida un trabajo activo. El borrado de caché es independiente de la evidencia y del inventario. Una versión que ha desaparecido del registro y de las copias conservadas no se puede reconstruir automáticamente.

## Inventario y trazabilidad

Flyway V11 agrega tablas y vistas independientes. El backend sondea entregas completadas por lotes, coteja las huellas de `sbom.workspace.cdx.json` y `sbom.cdx.json`, conserva metadatos y grafo e indexa cada aparición de CycloneDX. La restricción única por entrega y archivo evita duplicados al repetir el proceso. El recorrido de componentes anidados sigue el orden del lector Angular. Los identificadores bom-ref son locales. La clasificación de relaciones sigue la raíz declarada o, cuando falta, los posibles orígenes del grafo y distingue rutas directas, transitivas, ambas y no determinadas.

Una familia corresponde al ecosistema y nombre con namespace de la PURL normalizada. La versión considera versión declarada, PURL, calificadores, hashes y referencias de distribución. La normalización es conservadora. Sin PURL se mantiene una identidad local al documento y posición. Dos contenidos diferentes no se unen solo porque coinciden el nombre y la versión.

| Ámbito | Regla |
| --- | --- |
| Actual | Última construcción de servidor completada sin PR por proyecto activo. El botón manual usa la rama predeterminada y el conjunto configurado de salidas es una entrega. En Actions se selecciona la última ejecución terminada con éxito sin PR por proyecto y nombre de artefacto. |
| Pull requests | Evidencias de las revisiones con número de PR. No sustituyen la referencia del proyecto. |
| Histórico | Todas las apariciones conservadas y visibles para la cuenta, incluidas referencias sustituidas. |

La selección de referencia precede a la unión con los documentos. Una dependencia eliminada no se arrastra desde una revisión antigua. Sin construcción de referencia, el proyecto puede aparecer únicamente en PR o histórico. No se ofrece una comparación automática contra la base de un PR porque el modelo actual no garantiza conservar su SHA exacto. Las consultas, filtros, métricas, reevaluaciones y descargas comprueban la sesión y el titular de la entrega o el proyecto en el backend.

## Grype y evidencias

La indexación y el análisis se ejecutan en dos tareas independientes del verificador. Una tarea serializa actualización y escaneo en la instancia. Solo la actualización obtiene la base externa. El análisis utiliza `grype sbom:sbom.json -o json` en un directorio temporal ajeno al proyecto, sin credenciales del backend, actualización automática ni enriquecimiento externo. Se limita a 300 segundos y 32 MiB de salida. Se comprueban versión, identidad de base, fecha, validez y antigüedad máxima de 120 horas. Si la actualización falla, se utiliza la base anterior solo mientras siga vigente. Se registra la última actualización correcta y el error.

Cada ejecución registra fechas, duración, motor, configuración, base, estado y asociación al documento. Se reutilizan resultados por SHA-256 del SBOM, versión del motor, identidad de la base y configuración. Las referencias actuales desactualizadas se reevaluan automáticamente y cualquier evidencia puede reevaluarse manualmente sin reconstruir el proyecto. Cada informe original se conserva como bytes en PostgreSQL con su SHA-256 y se verifica al descargar `vulnerabilities.json`. El informe de verificación y el SBOM originales permanecen intactos.

Las coincidencias se asocian por PURL y versión. Si hay contenidos incompatibles se exige una referencia inequívoca. Los casos no atribuibles se indican por separado y permanecen en el JSON. Solo los alias relacionados expresamente por el proveedor se agrupan. Los avisos distintos se cuentan por identificador consolidado, los hallazgos por aparición y aviso, las versiones afectadas por identidad de versión y los proyectos por identificador de proyecto. Los componentes no evaluables y los análisis fallidos, vencidos o pendientes tienen estados propios.

La configuración sigue la [guía de análisis de SBOM](https://oss.anchore.com/docs/guides/vulnerability/scan-targets/), la [gestión de la base](https://oss.anchore.com/docs/guides/vulnerability/database/) y las [opciones de Grype](https://oss.anchore.com/docs/reference/grype/configuration/). El binario se obtiene de la [versión 0.124.0](https://github.com/anchore/grype/releases/tag/v0.124.0).

## Validación reproducible

Desde la raíz ejecuta `python backend/src/test/python/test_dependencias.py`. Desde backend ejecuta `python src/test/python/integracion_constructor.py` con los requisitos indicados en [lote 2](lote-2-controles.md). Desde frontend ejecuta `npm test -- --watch=false --browsers=ChromeHeadless --progress=false` y `npm run build`.

Las pruebas utilizan registros y avisos sintéticos para validar recuperación, corrupción, concurrencia, aislamiento, dos proyectos, sustitución de referencias, PR, deduplicación, permisos y cambios de conocimiento. Se simulan la ausencia de base, su vencimiento y una actualización fallida. El ensayo de canal conserva el recorrido por Docker, Syft, Cosign, OPA y PostgreSQL.
