# Prueba de Overleaf-Project

La prueba se ejecuta íntegramente en el fork privado `DavidJosueP2/Overleaf-Project`. No hace falta modificar el repositorio de origen.

## Vinculación

La cuenta administradora de `DavidJosueP2/Overleaf-Project` debe [instalar la App](https://github.com/apps/verificador-artefactos/installations/new) con acceso al repositorio. Desde su sesión de Consta Origen debe abrir [Agregar proyecto](http://localhost:4200/proyectos/nuevo), actualizar los repositorios y seleccionar estos valores.

| Campo | Valor |
| --- | --- |
| Repositorio | `DavidJosueP2/Overleaf-Project` |
| Nombre | `Overleaf-Project` |
| Icono | `frontend/public/favicon.svg` |
| Fuente | Servidor propio |

### Componentes

| Campo | Backend | Frontend |
|---|---|---|
| Directorio | `backend` | `frontend` |
| Entorno | Maven 3.9.11 con Java 21 | Node 22.22.3 |
| Comando | `mvn -B -o -DskipTests package` | `npm ci --offline --no-audit --no-fund && npm run build` |
| Salida | `target/Backend-0.0.1-SNAPSHOT.jar` | `dist/frontend/browser` |

El constructor agrega el directorio de cada componente a la ruta de su salida en el ZIP.

Se comprueban el JAR de Spring Boot y la aplicación Angular. El servicio de compilación LaTeX, la infraestructura de despliegue y las pruebas de carga quedan fuera de esta entrega. Maven omite las pruebas en este comando de empaquetado. El CI propio del repositorio conserva sus reglas.

## Autorización y PR en borrador

1. Guarda el proyecto. En **Mi perfil → Clave de autorización**, registra tu clave personal si aún no tienes una, o importa tu respaldo PEM o `.clave` anterior. Descarga el PEM cifrado. Luego entra en **Autorización de firma** del proyecto (también accesible desde el perfil).
2. Selecciona **Spring Boot y Angular**. Espera a que se preparen las dos imágenes en **Entornos**. La autorización registra las dos huellas. Si el constructor está desconectado, comprueba `./iniciar.ps1 -Estado`.
3. Para limitar la prueba a un PR, reemplaza `main` por `prueba/consta-origen` en **Ramas autorizadas**. Indica el motivo y la vigencia. Revisa el comando y las dos salidas, pulsa **Firmar y aprobar** y comprueba que aparezca **Vigente**.
4. Crea la rama `prueba/consta-origen` en el fork con un cambio de prueba. Abre un PR en borrador **dentro del fork**, con esa rama como origen y `DavidJosueP2/Overleaf-Project:main` como destino. Comprueba el repositorio base que propone GitHub antes de crear el PR. El constructor descarta PR cuyo origen pertenezca a otro repositorio.
5. Comprueba el progreso en **Pull requests**. La primera ejecución puede tardar en preparar dependencias. Revisa el perfil, los controles y la evidencia **Autorización de firma**. Para repetir con otra política, envía un nuevo commit tras aprobarla. La compilación manual utiliza la rama predeterminada, que requiere su propia inclusión en las ramas autorizadas.

## Criterios de aceptación del expediente

Actualiza el backend, frontend y worker desde el mismo árbol de código antes de crear el PR. Comprueba `./iniciar.ps1 -Estado` desde la raíz. La migración V16 se aplica al iniciar el backend. Si actualizas el código con un worker anterior en ejecución, detén ese proceso cuando la cola esté libre y vuelve a ejecutar `./iniciar.ps1`. El catálogo debe mostrar 25 controles derivados disponibles, más los dos controles locales en el informe.

- Verifica las dos rutas de salida completas del ZIP y sus SBOM disponibles. Comprueba el Statement, la firma y la autorización histórica.
- En Resultado comprueba `eeasa-build-v1/spring-angular-clave-interna/4` y veintisiete controles. Consulta las fichas CV-B18.1, CV-B18.2, CV-B12.2, CV-B13.3, CV-B21.2, CV-B13.2 y CV-B06.2.
- Descarga `contrato-construccion.json`, `construccion.json`, `procedencia.json` y `publicacion.json`. Comprueba el mapa de origen, la autoridad de emisión y la huella del SBOM generada antes del comando. Coteja UUID, huellas, campos por componente, gestores, recursos servidos y estado de cobertura. Si una captura está incompleta, la evaluación indica el motivo.
- Confirma que el check del PR enlaza a la misma revisión y expresa la decisión persistida. Conserva el UUID, el commit, los tiempos y las discrepancias desde la interfaz.
- Si aparece un error o una indeterminación, conserva el expediente para diagnosticar el paso. Una nueva ejecución genera otra revisión.

El piloto manual con el perfil /3 ya acreditó sus veinte controles en el PR 1. Si la autorización continúa vigente y el alcance es el mismo, envía un nuevo commit a la rama de origen autorizada para el perfil actual. La validación del expediente /4 y la evaluación institucional multisistema quedan pendientes de sus respectivas observaciones.
