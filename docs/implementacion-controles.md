# Guía para continuar la implementación de controles

## 1. Estado y alcance del incremento

Consta Origen evalúa una entrega vinculada a una revisión, un perfil y un conjunto conocido de evidencias. La [continuidad de la tesis](continuidad-tesis.md) contiene los veintisiete controles existentes, el alcance de investigación, la arquitectura, los flujos de usuario y los pilotos. Las [matrices de selección](lote-2-controles.md) y [validación más reciente](lote-4-controles.md) constituyen precedentes de análisis y documentación.

Seleccionar los controles pendientes desde el catálogo OE1 y justificar cada incorporación. Elegir un grupo pequeño y coherente según las referencias disponibles, las dependencias entre controles y el cierre de sus predicados. El tamaño del incremento se puede ajustar entre uno y nueve controles cuando permita verificar íntegramente sus condiciones. Los candidatos cuyo diseño requiera evidencia institucional o otra plataforma permanecen pendientes hasta contar con ella.

## 2. Fuentes de verdad y selección

| Fuente | Uso en una ficha o incremento |
|---|---|
| [Objetivos de la tesis](../../propuesta_entrega_final/secciones/04_objetivos_especificos.tex) y [desarrollo](../../propuesta_entrega_final/secciones/metodologia/desarrollo_proyecto.tex) | Delimitar la contribución de investigación, el marco y las métricas |
| [SLSA v1.2](https://slsa.dev/spec/v1.2/) y [fuente fijada del inventario](https://github.com/slsa-framework/slsa/tree/ae7fc76215004e8fae250c877eff8919bf048e3b/spec) | Interpretar cada obligación, recomendación, permiso o guía en su actor, modalidad, track y contexto originales |
| [Inventario SLSA](../../estudio_slsa/inventario_slsa_v1_2.csv), [selección Build](../../estudio_slsa/seleccion_build_k1_k5.csv), [selección Source](../../estudio_slsa/seleccion_source_k1_k5.csv) | Recuperar ID de disposición, texto/localizador y decisiones de selección |
| [Protocolo K1–K5](../../estudio_slsa/protocolo_seleccion_oe1.tex) y [derivación OE1](../../estudio_slsa/controles_verificacion_oe1.tex) | Reproducir la justificación académica y sus criterios |
| [Catálogo OE1](../../estudio_slsa/catalogo_controles_oe1.csv), [vínculos](../../estudio_slsa/vinculos_controles_oe1.csv), [trazabilidad](../../estudio_slsa/trazabilidad_controles_333.csv) | Fuente de ID, unidad, alcance y disposiciones propias o de apoyo de los 135 controles derivados |
| [Adaptación RMF](../../estudio_slsa/adaptacion_rmf_eeasa.tex) y [Ficha F1](../../estudio_slsa/ficha_f1.tex) | Marco metodológico, roles y estructura de especificación |
| [NIST SP 800-37 Rev. 2](https://csrc.nist.gov/pubs/sp/800/37/r2/final), [800-53 Rev. 5](https://csrc.nist.gov/pubs/sp/800/53/r5/upd1/final), [800-53B](https://csrc.nist.gov/pubs/sp/800/53/b/upd1/final), [800-53A Rev. 5](https://doi.org/10.6028/NIST.SP.800-53Ar5) | Estructura de controles, adaptación al contexto y objetivos, objetos, métodos y determinaciones de evaluación |
| [OWASP SPVS](https://owasp.org/projects/secure-pipeline-verification-standard-spvs), [CycloneDX](https://cyclonedx.org/specification/overview/), [OSCAL](https://pages.nist.gov/OSCAL/) | Marco complementario de pipeline, modelo de inventario y separación conceptual de catálogo, resultados y evidencias |

La derivación de 333 candidaturas, 64 unidades y 135 controles se conserva como referencia. K1 identifica contenido evaluable, K2 su relación directa con el objetivo, K3 sus dependencias, K4 la activación por escenario y K5 la garantía preservada. La disponibilidad de evidencia y la obligación de un perfil se analizan después. Conservar los valores K4 sin resolver para EEASA hasta contar con la referencia del responsable correspondiente.

Antes de programar, obtener del catálogo académico y del [catálogo de producto](../backend/src/main/resources/slsa/catalogo.json) los controles disponibles y pendientes. Compararlos con `Resultado.Control`, los conjuntos de `Informe.obligatorios` y las fichas. Para cada candidato registrar:

- ID, unidad, disposiciones propias y de apoyo, modalidad, actor, localizador de revisión fijada y relación con K1–K5.
- Condición concreta que puede cambiar una decisión previa a liberar, objeto y escenario donde aplica y diferencia respecto de controles existentes.
- Datos observados, referencia de comparación independiente, su autoridad, momento de captura y mecanismo que garantiza que corresponde a la revisión.
- Precondiciones, dependencias, pasos, condiciones de acreditación, contradicción, insuficiencia de evidencia, no aplicación y error. Justificar qué se puede evaluar en Servidor propio, GitHub Actions o ambos.
- Candidatas alternativas y razón del orden. `CV-B20.2` requiere evidencia de procedencia de dependencias y las condiciones de verificación o Source dependen de otras referencias. Reexaminar esas decisiones con las capacidades actuales y la matriz vigente.

Registrar la matriz en `docs/lote-<n>-controles.md` antes de ampliar el perfil. Si falta evidencia, definir cómo capturarla en el flujo normal o describir el dato que se necesita. Consultar las fuentes específicas de cada disposición antes de incluir controles; evitar extender su significado por similitud de nombres. SLSA Build y Source tienen sus requisitos de nivel propios. La decisión de Consta Origen se expresa siempre respecto del perfil evaluado.

## 3. Ficha técnica versionada y contrato del control

Crear `backend/src/main/resources/controles/<id>-<versión>.json` siguiendo la estructura de [CV-B19.1-1.0.0.json](../backend/src/main/resources/controles/CV-B19.1-1.0.0.json) y la Ficha F1 académica. La especificación debe contener, con el mismo esquema:

| Grupo | Campos principales |
|---|---|
| Identificación | `id`, `version`, `nombre`, `unidad`, `dimension`, `descripcion`, `objetivo` |
| Justificación y alcance | `justificacion`, `riesgo`, `obligatoriedad`, `responsabilidades`, `objeto`, `aplicabilidad`, `precondiciones`, `momento`, `dependencias`, `limitaciones` |
| Procedimiento | `metodo`, `herramientas`, `entradas` (ID, nombre, formato, fuente y requisito), `parametros`, `salidas`, `reevaluacion` |
| Trazabilidad | `relacionados`, `referencias` (URL exacta de la fuente y uso), `evidencias` (nombres canónicos) |
| Decisión | `criterios` de cada estado y `verificaciones` numeradas (`id`, `nombre`, `metodo`, `esperado`, `remediacion`, `disposiciones`) |

Los pasos siguen el esquema `<id>.01`, `<id>.02` y sucesivos, consistente con `RegistroEvaluaciones`. Cada condición esperada debe poder contrastarse y cada resultado explicar el valor observado y su evidencia. `EvaluacionControl` conserva ID, versión, estado, detalle, fecha, duración, tipo y SHA-256 del artefacto, y lista de `VerificacionControl`. Cada paso guarda ID, estado, observado, código diagnóstico y evidencia. Alinear ficha, ejecución y resultado, incluida la cantidad y orden de pasos.

`EspecificacionesControles` registra los archivos y resuelve la ficha exacta por versión persistida. Conservar las versiones previas y el respaldo para expedientes sin versión. Incorporar el ID al catálogo de producto y marcar la capacidad cuando exista una implementación evaluable. No sustituir las fichas antiguas para cambiar la interpretación de una revisión existente.

### Estados y perfil

| Estado de control | Interpretación |
|---|---|
| `ACREDITADO` | Las condiciones exigidas están comprobadas con evidencia adecuada |
| `REFUTADO` | Existe una contradicción demostrada respecto de la referencia |
| `INDETERMINADO` | Falta evidencia necesaria o su autoridad, o la condición no puede establecerse |
| `NO_APLICA` | El escenario de aplicación se ha comprobado y la condición queda fuera de alcance |
| `ERROR` | Se produjo un fallo técnico que impide completar la comprobación |

Los estados por paso (`ACREDITADA`, `REFUTADA`, `INDETERMINADA`, `NO_APLICA`, `ERROR`, `NO_EJECUTADA`) preservan la causa y el efecto de una precondición. Un paso obligatorio no ejecutado impide acreditar el control. Los pasos condicionales requieren una regla expresa y una justificación en la ficha. `Informe.obligatorios` contiene los conjuntos por versión:

- `eeasa-build-v1/1`, `eeasa-build-v1/constructor-clave-interna/1`, `eeasa-build-v1/spring-angular-clave-interna/1` exigen los diez iniciales.
- `eeasa-build-v1/constructor-clave-interna/2` y `eeasa-build-v1/spring-angular-clave-interna/2` exigen los quince históricos.
- `eeasa-build-v1/constructor-clave-interna/3` y `eeasa-build-v1/spring-angular-clave-interna/3` exigen veinte.
- `eeasa-build-v1/constructor-clave-interna/4` y `eeasa-build-v1/spring-angular-clave-interna/4` exigen veintisiete.

Para incorporar un nuevo conjunto obligatorio, definir una nueva versión, su selección desde `PerfilVerificacion` y el conjunto exacto en `Informe.obligatorios`. Mantener los conjuntos anteriores. Una refutación produce `NO_SATISFACE_PERFIL`; la acreditación de todos los miembros exactamente una vez produce `SATISFACE_PERFIL`; los restantes casos producen `NO_DETERMINADA`. La decisión persistida alimenta los checks y comentarios. Si una comprobación se incorpora como observación, delimitar su contrato y su relación con el veredicto. El análisis SCA actual es informativo, con resultados e historial propios.

## 4. Implementación de extremo a extremo

**Regla de arquitectura y nomenclatura.** Los incrementos sirven para organizar el trabajo de investigación y desarrollo. Los identificadores y condiciones del código expresan funciones del dominio, como emisión, resolución de dependencias o publicación, y las pruebas describen las capacidades que ejercitan. El perfil se fija para una revisión y sus controles obligatorios determinan la evaluación, incluida la gestión de evidencias ausentes. Las versiones conservan los contratos históricos. En la implementación definitiva se puede consolidar la configuración vigente conforme a los expedientes que deban conservarse.


| Responsabilidad | Puntos de entrada existentes |
|---|---|
| Dominio y decisión | `verificacion/dominio/Resultado`, `Informe`, `EvaluacionControl`, `VerificacionControl` |
| Evaluación | `verificacion/infraestructura/EvaluadorSlsa`, `EvaluarConstruccion`, `EvaluarProcedencia`, `EvaluarContratoConstruccion`, `EvaluarContenedor`, `RegistroEvaluaciones`, `PerfilVerificacion` |
| Evidencias y persistencia | `verificacion/aplicacion/ArchivosRevision`, `RevisarEntrega`, `verificacion/infraestructura/DiscoEvidencias`, `PostgresRevisiones`, migraciones Flyway |
| Autoridad y trabajo | `github/aplicacion/ConstruirEnServidor`, `FirmaDeConstruccion`, `autorizaciones/PoliticasFirma`, `entornos/CatalogoEntornos`, `scripts/constructor.py`, `scripts/dependencias.py` |
| Política y firma | `backend/src/main/resources/slsa/verificacion.rego`, Cosign, OPA |
| API y fichas | `verificacion/interfaces/VerificacionesController`, `EspecificacionesControles`, `frontend/src/app/verificaciones/reporte-revision.component.*`, `detalle-control.component.*` |
| GitHub | `github/aplicacion/ProcesarCompilacionGithub`, `PublicarComentarioPr`, `github/interfaces/WebhookGithubController` |

Reutilizar el pipeline normal. Las reglas declarativas se expresan en OPA cuando corresponda y los cotejos de bytes, registros y persistencia se implementan en los adaptadores apropiados. Cosign autentica los bytes originales contra la identidad autorizada; las expectativas del operador y el registro independiente determinan el contenido que se verifica. Conservar los datos históricos que sustentan el control. Un cambio de esquema requiere una migración compatible, y la captura se prueba con datos anteriores, trabajos pendientes y reintentos. Las políticas de firma se gestionan por el flujo firmado de la interfaz y los entornos por el catálogo existente. Los repositorios se compilan en el entorno aislado de cada componente y con preparación automática de dependencias.

### Evidencias y descargas

- Un expediente retiene bytes originales y SHA-256 en el informe. La identidad de cada evidencia dentro de la ficha, el registro en disco y las rutas de API conserva su nombre canónico (`procedencia.json`, `firma.constructor.sig`, `sbom.cdx.json`, etc.). El sujeto firmado del producto conserva el nombre que recibió el evaluador. Un nuevo control incorpora su evidencia mediante los contratos existentes y la autorización de descarga por cuenta y revisión.
- En las descargas se usa `NombreDescarga`, con `Content-Disposition` en el servidor. El formato es `<proyecto>-<commit de 8 caracteres>-<revisión de 8 caracteres>-<nombre canónico>`, por ejemplo `FORIS-Forum-Chat-495cc26b-27a880f1-procedencia.json`. En la interfaz se muestra `FORIS-Forum-Chat-495cc26b-procedencia.json`. Esta convención se usa para artefacto, SBOM, firmas, clave pública, inventario, política, registro y bitácora. El commit y la revisión completos permanecen registrados; el nombre utiliza sus prefijos para una lectura compacta y para diferenciar las repeticiones de un mismo commit.
- El informe de vulnerabilidades incluye además el origen del SBOM y los ocho primeros caracteres del UUID del análisis. Una autorización de proyecto independiente de una revisión se identifica por proyecto y versión. Una entrega sin contexto GitHub se identifica por el prefijo del UUID del expediente y el archivo. Si el proyecto está asociado pero no hay un SHA registrado, el nombre indica `sin-commit`.
- Los nombres se normalizan a caracteres compatibles con los sistemas de archivos y se limitan en longitud, conservando las extensiones. La API de expediente y detalle devuelve `nombresVisibles` para la interfaz y `nombresDescarga` para el nombre del archivo externo. La asociación de evidencia en el informe conserva su identidad y huella canónicas. Esta convención se aplica también a revisiones anteriores cuyos datos se conserven.

### Diseño de la interfaz

Aplicar [UI.md](../frontend/UI.md). Una ficha nueva aparece como una fila del resultado y utiliza la vista existente de Resultados, Ficha técnica, Evidencias y Trazabilidad. Mostrar los resultados y duraciones que produjo la evaluación, permitir abrir la evidencia autorizada o explicar el dato faltante y proporcionar el localizador de cada disposición. Usar los mismos filtros por estado/unidad, etiquetas de selección múltiple, paginación y jerarquía de PR. Conservar el tema claro y oscuro, el diseño responsive, la estabilidad de scrollbar y los componentes existentes. No crear un sistema visual propio para cada control.

## 5. Validación y cierre de lote

Desde la raíz, `./iniciar.ps1 -Estado` diagnostica los servicios locales y `./iniciar.ps1` levanta o reutiliza los necesarios. Los pilotos [FORIS](../README.md#proyecto-piloto-foris) y [Overleaf](piloto-overleaf.md) permiten reproducir el flujo en repositorios de prueba. Una revisión real requiere la instalación GitHub y autorización vigentes.

Ejecutar las pruebas de backend con `./gradlew.bat test` desde `backend/` y las de frontend con `npm test -- --watch=false --browsers=ChromeHeadless` y `npm run build` desde `frontend/`. `CanalConstructorTest` realiza la integración con PostgreSQL desechable cuando `CONSTA_PRUEBA_JDBC` apunta al entorno de prueba; consultar [reproducción](lote-4-controles.md#reproducción). Las pruebas de trabajo del constructor pueden requerir Docker, Syft, Cosign, OPA y el worker.

Para cada control nuevo, comprobar el caso favorable, la contradicción, la evidencia ausente, la precondición incumplida, el estado no aplicable cuando corresponda y el fallo técnico. Verificar la cantidad de pasos, sus códigos y tiempos, y su correspondencia con la ficha. Probar perfiles históricos, nuevos y preliminares: controles faltantes, duplicados, errores y lectura de versión. Probar la API autorizada y el acceso ajeno, las huellas y nombres de las descargas y la vista en escritorio y móvil. En una ejecución representativa, recorrer la cola, construcción, registro, evaluación, expediente, check y comentario.

La entrega del lote debe incluir la matriz de selección, implementación, fichas, casos de prueba y una traza `disposición → paso → observado → veredicto → evidencia` por control. Documentar versión del perfil, versiones de fichas, procedencia de las referencias, reproducción y qué pruebas pasaron, fallaron o quedaron pendientes. Conservar métricas de concordancia con referencia independiente y tiempos de construcción, revisión y control cuando estén disponibles. Distinguir resultados sintéticos, pilotos técnicos e institucionales. Actualizar el README y [continuidad-tesis.md](continuidad-tesis.md) con el incremento implementado y lo que queda pendiente.

## 6. Instrucción breve para retomar en un chat nuevo

> Continúa Consta Origen conforme a `AGENTS.md`, `docs/continuidad-tesis.md` y `docs/implementacion-controles.md`. Parte del perfil vigente comprobado en el repositorio. Selecciona y justifica los siguientes controles pendientes a partir de las matrices OE1 y las evidencias independientes del flujo real. Conserva estándares, IDs, versiones, arquitectura, fichas, interfaz y expedientes históricos. Implementa el incremento solicitado por el pipeline existente, valida los escenarios y actualiza la documentación de continuidad con resultados y pendientes.
