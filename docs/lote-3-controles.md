# Tercer lote de Servidor propio

## Matriz previa y decisión de alcance

Se contrastaron los 135 ID de [OE1](../../estudio_slsa/catalogo_controles_oe1.csv) con el catálogo de producto, el enum, los perfiles y las fichas. Al comenzar quedaban 122 derivados pendientes. Las 367 entradas originales dan lugar a [333 candidaturas](../../estudio_slsa/trazabilidad_controles_333.csv), 64 unidades y 135 derivados. Los 13 ya ejecutables se complementan con dos locales. Este lote conserva los [vínculos](../../estudio_slsa/vinculos_controles_oe1.csv) de las unidades y añade cinco predicados de revisión mixta. Son disposiciones propias, sin filas de apoyo de otras unidades.

El criterio de orden es la dependencia entre capturas. Primero se identifica quién emitió qué bytes, luego se reconstruye el procedimiento y se compara lo preparado. El índice del canal resuelve los acompañantes y fija la versión cuya permanencia se observa. El perfil local exige los cinco predicados para ambas variantes con clave interna. La autorización del operador, el recibo privado y el registro de publicación están disponibles en esa modalidad. Actions y el flujo preliminar carecen de este conjunto de referencias.

| Control y unidad | Objeto y referencia independiente | Pasos previstos y condición favorable | Contradicción / insuficiencia / límite |
|---|---|---|---|
| CV-B03.1 · B03 | El servicio registra al serializar el Statement el instante, emisor automático, trabajo, producto y huellas, fuera del mensaje. La cola y el ZIP recibido fijan la ejecución. | Examinar trabajo autenticado, cotejar evento y procedimiento, probar huellas de producto y mensaje. | Otro trabajo o sustitución refutan. Falta de evento deja indeterminado. B21.1 correlaciona metadatos, B14.2 autentica y B09.1 recupera. |
| CV-B03.2 · B03 | El contrato local de contenedor y la aprobación histórica fijan comandos, imágenes y rutas. El worker observa los módulos ejecutados. | Examinar autorización y fuente, contrastar proceso descrito con el ejecutado y comprobar el plan autorizado por módulo. | Otra imagen, entrada o procedimiento refuta. Sin contrato o recibo queda indeterminado. B07 y B17 cubren sintaxis y parámetros, B03.1 cubre la emisión. |
| CV-B20.1 · B20 | Resoluciones de npm verificadas por integridad y recursos servidos por el intermediario de Maven Central a Maven o Gradle. El worker conserva origen, digest y reutilización por componente antes del comando offline. | Verificar fuente y captura, comparar sin depender del orden imágenes y recursos observados con resolvedDependencies y documentar caché. | Omitir o alterar un recurso observado refuta el compromiso local. Una traza parcial queda indeterminada. LOCAL-02 inventaría, B19.1 identifica la fuente, B20.2 requiere atestaciones recursivas. |
| CV-B10.2 · B10 | Índice privado de publicación de la revisión frente al producto, nombre, URL y digest del expediente. | Comprobar titular y modalidad, probar asociación individual y resolución única de la copia indexada. | Colisión, otro producto o revisión refutan. Sin mecanismo conocido queda indeterminado. JSON Lines queda fuera en modo individual. B09.1 trata acceso y B04 trata sujeto y ejecución. |
| CV-B11.1 · B11 | Registro PostgreSQL al habilitar la declaración en el canal del titular. La lectura posterior durante la evaluación observa el archivo publicado. | Verificar versión e instante inicial, cotejar copia con la huella anterior, delimitar transparencia. | Sobrescritura refuta. Sin constancia anterior queda indeterminado. B09.1 comprueba acceso y B14.2 firma. Cada nueva ejecución usa otro UUID. El intervalo termina en la lectura, sin extrapolación. |

En cada fila la acreditación exige todos los pasos obligatorios. La falta de autenticación o referencia necesaria impide concluir. Un fallo de consulta o lectura produce ERROR. NO_APLICA requiere una variante expresamente excluida. Se combinan Examen y Prueba de SP 800-53A según la [adaptación RMF](../../estudio_slsa/adaptacion_rmf_eeasa.tex) y [F1](../../estudio_slsa/ficha_f1.tex). La entrevista con responsables de EEASA queda pendiente para determinar canal, autoridades, sistemas, política de transparencia y validez de las evidencias. K4 institucional conserva su reserva.

### Fuentes fijadas y selección K1–K5

[Protocolo](../../estudio_slsa/protocolo_seleccion_oe1.tex) y [matriz Build](../../estudio_slsa/seleccion_build_k1_k5.csv). Cada enlace fija la revisión ae7fc76215004e8fae250c877eff8919bf048e3b. Las columnas expresan evaluabilidad, pertinencia directa, dependencia, activación EEASA y garantía preservada.

| Disposición | Control | Actor y modalidad | K1 | K2 | K3 | K4 | K5 |
|---|---|---|---|---|---|---|---|
| [BC1.01](https://github.com/slsa-framework/slsa/blob/ae7fc76215004e8fae250c877eff8919bf048e3b/spec/build-requirements.md?plain=1#L159-L164) | CV-B03.1 | Plataforma · Obligación | Sí | Sí | No | ? | Sí |
| [BC1.03](https://github.com/slsa-framework/slsa/blob/ae7fc76215004e8fae250c877eff8919bf048e3b/spec/build-requirements.md?plain=1#L161-L164) | CV-B03.2 | Plataforma · Obligación | Sí | Sí | No | ? | Sí |
| [BB1.01](https://github.com/slsa-framework/slsa/blob/ae7fc76215004e8fae250c877eff8919bf048e3b/spec/build-track-basics.md?plain=1#L60-L71) | CV-B03.1, CV-B03.2 | Síntesis oficial · Definición o alcance | Sí | Sí | Sí | ? | Sí |
| [DP.06](https://github.com/slsa-framework/slsa/blob/ae7fc76215004e8fae250c877eff8919bf048e3b/spec/distributing-provenance.md?plain=1#L79-L83) | CV-B10.2 | Productor y ecosistema · Recomendación | Sí | No | Sí | ? | Sí |
| [DL.04](https://github.com/slsa-framework/slsa/blob/ae7fc76215004e8fae250c877eff8919bf048e3b/spec/distributing-provenance.md?plain=1#L99-L106) | CV-B10.2 | Productor y registro · Definición o alcance | Sí | No | Sí | ? | Sí |
| [DL.05](https://github.com/slsa-framework/slsa/blob/ae7fc76215004e8fae250c877eff8919bf048e3b/spec/distributing-provenance.md?plain=1#L107-L116) | CV-B11.1 | Productor y registro · Recomendación | Sí | Sí | Sí | ? | Sí |
| [DF.01](https://github.com/slsa-framework/slsa/blob/ae7fc76215004e8fae250c877eff8919bf048e3b/spec/distributing-provenance.md?plain=1#L139-L144) | CV-B11.1 | Productor, intermediario y consumidor · Recomendación | Sí | Sí | Sí | ? | Sí |
| [DF.02](https://github.com/slsa-framework/slsa/blob/ae7fc76215004e8fae250c877eff8919bf048e3b/spec/distributing-provenance.md?plain=1#L141-L145) | CV-B11.1 | Productor, intermediario y consumidor · Recomendación | Sí | No | Sí | ? | Sí |
| [AS.02](https://github.com/slsa-framework/slsa/blob/ae7fc76215004e8fae250c877eff8919bf048e3b/spec/attestation-model.md?plain=1#L132-L145) | CV-B10.2 | Implementadores · Recomendación | Sí | No | Sí | ? | Sí |
| [FP.04](https://github.com/slsa-framework/slsa/blob/ae7fc76215004e8fae250c877eff8919bf048e3b/spec/build-provenance.md?plain=1#L89-L96) | CV-B20.1 | Emisor y consumidor · Recomendación | Sí | Sí | Sí | ? | Sí |
| [FE.09](https://github.com/slsa-framework/slsa/blob/ae7fc76215004e8fae250c877eff8919bf048e3b/spec/build-provenance.md?plain=1#L219-L229) | CV-B20.1 | Plataforma y consumidor · Recomendación | Sí | Sí | Sí | ? | Sí |
| [FI.05](https://github.com/slsa-framework/slsa/blob/ae7fc76215004e8fae250c877eff8919bf048e3b/spec/build-provenance.md?plain=1#L371-L386) | CV-B20.1 | Plataforma y consumidor · Permiso u opción | Sí | No | Sí | ? | Sí |

### Alternativas

CV-B19.2 requiere evidencia de la evaluación del cliente o del canal directo protegido. La detección previa sólo propone valores. CV-B06.2 exige referencias de completitud por categoría. CV-B24.2 necesita pares comparables con caché controlada y un experimento separado. CV-B20.2 requiere procedencia de los insumos y una frontera de confianza. Los controles V requieren resúmenes verificables y los de Source, políticas y actuaciones del SCS. Las garantías de plataforma y administración requieren además evaluación de sus responsables. Estas reservas mantienen la clasificación del catálogo. La política SCA continúa siendo informativa.

## Contrato implementado

Los perfiles `eeasa-build-v1/constructor-clave-interna/3` y `eeasa-build-v1/spring-angular-clave-interna/3` exigen veinte controles (dieciocho OE1 y dos locales). Las cinco fichas nuevas usan 1.0.0. CV-B19.1 utiliza 1.1.0 para resolver una única fuente Git entre los recursos de la declaración ampliada. Su ficha 1.0.0 y la decisión de las revisiones previas se conservan. El identificador del perfil se fija al preparar el contexto de confianza y cada evaluación consulta los controles que el contrato exige.

### Captura y autoridad

1. `ConstruirEnServidor` genera los bytes exactos del Statement automáticamente cuando recibe el producto. El evento de emisión en `construccion.json` conserva el UUID, el identificador del emisor, el mecanismo, el instante posterior a la recepción y las huellas de producto y mensaje. Se verifica contra la identidad autorizada, los bytes autenticados y el producto de la revisión.
2. `constructor.py` registra por componente el directorio, la huella de imagen inmutable, las huellas de comando y salidas y la red del ejecutor. El servicio representa el procedimiento en `internalParameters` junto al tipo de construcción, los parámetros externos y la fuente. El comprobador coteja los campos del recibo con el documento firmado por el operador y con la descripción autenticada. El plan de preparación se identifica mediante la huella de la configuración y manifiestos; el worker conserva la ejecución de referencia. Los comandos autorizados siguen presentes en los parámetros externos.
3. `dependencias.py` registra los objetos npm verificados mediante la integridad del lockfile al incorporarlos a la copia de trabajo. Conserva la URI y algoritmo SHA-256, SHA-384 o SHA-512 de la integridad. `dependencias_java.py` registra los recursos servidos por el intermediario de Maven Central después de comprobar la huella de la caché o descargar el recurso. Se agrupan solicitudes repetidas del mismo objeto por componente. La procedencia declara las imágenes y los recursos observados bajo `resolvedDependencies`. La comparación es por identidad y huellas, sin exigir orden.
4. El recibo se obtiene por el canal del worker y queda asociado al trabajo antes de firmar. Se aplican límites de captura, origen y formato. Una captura de recursos truncada se registra como parcial. El cotejo parcial permite refutar una diferencia de un recurso conocido y deja abierta la cobertura restante. Las distribuciones de wrappers aportadas por semillas quedan como cobertura parcial cuando intervienen sin registro de sus recursos. El alcance se limita a la preparación realizada: el uso efectivo de cada paquete dentro del comando, la transitividad, posibles influencias de la caché sobre el resultado y las dependencias internas opcionales del orquestador requieren evidencias adicionales. La copia de trabajo permanece aislada. El inventario y SCA siguen sus propios contratos.
5. La migración V16 crea un índice inicial por revisión en PostgreSQL. El INSERT registra UUID, nombre y SHA-256 del producto, fecha, modalidad individual, ruta relativa a la API y SHA-256 de la declaración. El trigger rechaza modificaciones de la constancia. La ruta de procedencia queda disponible para el titular tras el registro, con comprobación de la huella de publicación. La evaluación posterior utiliza la lectura acotada del canal y conserva el índice como `publicacion.json`. La misma consulta del expediente permite descargar la evidencia con la huella fijada en el informe.
6. Cada evaluación guarda los pasos, estado, razón, versión, referencias y duración. CV-B10.2 delimita la convención individual y registra NO_APLICA para la agrupación JSON Lines recomendada. CV-B11.1 coteja la lectura y la referencia previa. La recomendación DL.05 del servicio independiente de transparencia queda documentada como variante fuera del perfil interno actual. La fecha de publicación y la lectura sólo sustentan el intervalo observado. Nuevas ejecuciones tienen UUID propios. El servicio y sus registros pertenecen al perímetro de confianza local.

Los cinco predicados utilizan `EvaluarProcedencia`, con las referencias autenticadas y cotejadas de `EvaluarConstruccion`. El evaluador conserva el mismo contexto de confianza y reutiliza la lectura de procedencia y el inventario. Los pasos obligatorios requieren referencias positivas. Las discrepancias demostradas, la evidencia ausente, las variantes condicionales excluidas y los fallos técnicos se conservan como estados diferenciados. Las fichas registran los localizadores SLSA fijados y los métodos según SP 800-53A.

## Reproducción

Desde `backend/`:

- `./gradlew.bat test` ejecuta la suite ordinaria. `EvaluarProcedenciaTest` emplea referencias sintéticas y comprueba la trayectoria favorable, mutaciones de los eventos, archivos, entradas y registros, omisiones, errores y precondiciones. `EvaluarConstruccionTest` y `EvaluadorSlsaDetalleTest` comprueban compatibilidad de controles previos y perfiles. 
- `python -B -m unittest discover -s src/test/python -v` prueba cachés y entornos sin modificar los proyectos existentes.
- `python -B src/test/python/integracion_constructor.py` crea PostgreSQL, una clave de constructor y una caché temporales. Requiere las imágenes locales PostgreSQL 16.13 y Node 18.20.8, Docker y los ejecutables Syft, Cosign y OPA en `data/herramientas-piloto/`. El worker usa un paquete sintético de contenido e integridad conocidos para dos componentes. El conector GitHub es un doble y las suites comprueban check y comentario. El expediente se conserva en `build/integracion-constructor/<UUID>/caso-sintetico.json`. La prueba migra desde V8 a V16, verifica los dos conjuntos históricos y la clave personal, las descargas del titular, el acceso ajeno y la integridad de las constancias.
- `python -B src/test/python/integracion_resolucion.py -v` ejecuta tres casos por ecosistema con Docker, npm y Maven Central públicos, las imágenes Node 18.20.8 y Maven 3.9.11 con Java 21, y una caché temporal por prueba. Comprueba paquete inicial, reutilización y cambio de manifiesto, con huellas esperadas y plan de preparación. Los casos se ejecutan sin acceso de red en el contenedor del comando final.

Desde `frontend/`, ejecutar `npm test -- --watch=false --browsers=ChromeHeadless --progress=false` y `npm run build`. En Windows se puede establecer `CHROME_BIN` con la ruta de Edge. Desde la raíz, `node frontend/test/expediente.cjs backend/build/integracion-constructor/<UUID>` abre la compilación Angular en Chromium con el expediente sintético persistido. Comprueba el listado de veinte controles, segunda página, las cinco fichas y las descargas por SHA-256 en escritorio claro y móvil oscuro. El servidor HTTP de esta prueba sólo sirve archivos y respuestas de prueba en loopback.

Para la validación manual, seguir [Piloto Overleaf](piloto-overleaf.md). La autorización personal, el proyecto y el PR se realizan desde la cuenta del titular.

## Resultados técnicos

Las pruebas se ejecutaron el 27 de diciembre de 2026. El caso de referencia anterior de quince controles `0183b0b5-409d-47eb-852f-1427aadf5247` acreditó todos sus miembros, con 5,052 s de construcción y 4,792 s de revisión. El primer caso sintético ampliado `47ab41e2-c4c8-4867-9c2a-2a6f127245a5` acreditó veinte, con dos imágenes y ningún paquete observado. Registró 4,438 s de construcción y 4,642 s de revisión. Esos casos se conservan en `backend/build/lote2/` como evidencia histórica.

### Resolución de recursos con Docker y caché temporal

| Ecosistema | Caso | Resultado esperado y observado | Tiempo (s) |
|---|---|---|---:|
| npm | Preparación inicial | Paquete is-number 7.0.0 verificado y servido | 3,068 |
| npm | Manifiesto igual | Paquete reutilizado, misma huella del plan | 1,675 |
| npm | Manifiesto cambiado | Nueva huella del plan, recurso reutilizado | 2,716 |
| Maven | Preparación inicial | POM padre org.apache:apache:31 servido y registrado | 173,255 |
| Maven | Manifiesto igual | Objeto reutilizado, misma huella del plan | 55,837 |
| Maven | Manifiesto cambiado | Nueva huella del plan, objeto reutilizado | 52,975 |

La referencia esperada de npm fue la integridad SHA-512 del lockfile y Maven se contrastó con los bytes del objeto en la caché temporal. Una repetición de npm registró 6,982 s, 1,928 s y 3,177 s, respectivamente. El tiempo incluye preparación y comando final, con las condiciones de red y caché de cada corrida. Estos casos no constituyen una prueba de invariancia del resultado frente a caché.

### Expediente sintético de extremo a extremo

En la ejecución `80ab97c7-a9ea-481b-875b-9f99e8a916ba`, [caso-sintetico.json](../backend/build/integracion-constructor/80ab97c7-a9ea-481b-875b-9f99e8a916ba/caso-sintetico.json), la condición de referencia fue SATISFACE_PERFIL. El resultado persistido fue SATISFACE_PERFIL, con veinte controles acreditados. La construcción tardó 10,090 s y la revisión 4,139 s. El paquete sintético se instaló en dos componentes, con preparación inicial y posterior reutilización.

| Disposición → paso | Referencia y observado | Veredicto | Evidencias |
|---|---|---|---|
| BC1.01 → CV-B03.1.03 | Evento del trabajo y SHA-256 exacto del Statement `36fccdb5c5b9455e6616c1a716ce6e029ab937e4e9f4ed8ed1bbe31550979b3c`, observado igual en el expediente | ACREDITADO | construccion.json, procedencia.json |
| BC1.03 → CV-B03.2.02–03 | Aprobación `0ffea02f7c0f4180aa73d40b4beff59387840ba2811a42aa9dc2a672b5c943bc`, dos módulos ejecutados y dos descritos mediante docker/offline-v1 | ACREDITADO | autorizacion.json, construccion.json, procedencia.json |
| FE.09, FP.04 → CV-B20.1.02–03 | Dos imágenes, dos objetos del paquete sintético y uno reutilizado. Cuatro descriptores observados fuera de Git y cuatro declarados. SHA-512 previsto y observado `514056e65d3e9d2c5658713f2eff5399110f7033efc1922bb3d92c5e1735a4e3d23bb1a20c61647c646c857d53d57e97e6469ab00f3fa0b72ab440f0dd3e3a3f` | ACREDITADO | construccion.json, procedencia.json |
| DL.04, DP.06 → CV-B10.2.02–03 | Una entrada individual bajo UUID de la revisión y ruta `/verificaciones/80ab97c7-a9ea-481b-875b-9f99e8a916ba/evidencias/procedencia.json`. La huella coincide con la copia recuperada | ACREDITADO | publicacion.json, procedencia.json |
| DF.01, DF.02 → CV-B11.1.02–03 | Publicación 18:45:53.209460Z, lectura 18:45:57.309478600Z, misma revisión y SHA-256 del Statement | ACREDITADO | publicacion.json, construccion.json, procedencia.json |

Duraciones persistidas de CV-B03.1, CV-B03.2, CV-B20.1, CV-B10.2 y CV-B11.1, respectivamente, 0, 0, 0, 3 y 0 ms. Los valores cero representan intervalos inferiores a un milisegundo por truncamiento. La resolución observada y la autorización tienen casos independientes adicionales. La diferencia de construcción frente al caso histórico incluye el trabajo de instalación del paquete. No es una estimación causal del costo de los controles.

Queda pendiente la validación técnica del fork **Overleaf-Project** con sus dos tecnologías y el check real. EEASA debe aportar sus escenarios, los responsables, las expectativas independientes por versión, la política del canal y las referencias de confianza que resuelvan K4. Las mediciones sintéticas permanecen diferenciadas de los resultados del piloto técnico y de la evaluación institucional.

### Comprobaciones y repeticiones

- Backend, 72 pruebas superadas en la suite integrada, cero fallos y cero omisiones. La suite ordinaria anterior a la ejecución integrada pasó con los dos casos dependientes de PostgreSQL omitidos por configuración. Incluye mutaciones y referencias faltantes de cada control, precondiciones de autenticación y errores de lectura. El caso integrado comprobó los perfiles históricos, la protección de V16, el cambio de clave y la descarga autorizada.
- Python, nueve pruebas ordinarias superadas y una prueba opcional de recuperación de imagen omitida por configuración. Además, dos pruebas de integración con Docker completaron las tres secuencias por gestor de dependencias.
- Angular, 37 pruebas superadas. La compilación terminó con los avisos de presupuesto de tamaño y CommonJS de semver existentes. La línea base simultánea con una compilación tuvo un fallo de prueba de Angular y la repetición aislada pasó las 37 antes de los cambios. La validación final pasó en ejecución separada.
- Navegador Edge Chromium, vista de 1280 × 900 en tema claro y 390 × 844 en oscuro. Se comprobaron la segunda página de veinte controles, los pasos persistidos en las cinco fichas, la ausencia de desbordamiento horizontal y las huellas SHA-256 de descargas de sus evidencias.
- La repetición integrada `2c3ef5dd-2972-46d6-b613-6a508ebfc89c` registró SATISFACE_PERFIL, 20 controles, construcción de 8,393 s y revisión de 4,337 s. Las nuevas mediciones por control fueron 0, 0, 0, 2 y 0 ms en el mismo orden de la tabla.

Se repitieron las dos integraciones de resolución sobre la captura definitiva de recursos. Los tres casos Maven pasaron en 169,780 s, 55,525 s y 50,004 s. Los tres npm pasaron en 3,451 s, 2,172 s y 3,755 s. El resultado esperado de huella, reutilización y cambio de plan coincidió en los seis casos.

La ejecución final de la suite integrada, posterior a la protección de descargas y el cotejo de cada control exigido, superó las 72 pruebas. El expediente `9e1733c7-c5eb-42ff-9770-5f86bda78e06` ([resultado persistido](../backend/build/integracion-constructor/9e1733c7-c5eb-42ff-9770-5f86bda78e06/caso-sintetico.json)) acreditó los veinte controles. Sus tiempos fueron 8,003 s de construcción y 3,881 s de revisión. Los cinco controles nuevos tardaron 0, 0, 0, 2 y 0 ms.
