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

1. Guarda el proyecto. En **Autorización de firma**, crea tu clave si es la primera vez que apruebas un proyecto y descarga la copia cifrada. Si ya la registraste en otra sesión, puedes importar esa copia.
2. Selecciona **Spring Boot y Angular**. Espera a que se preparen las dos imágenes en **Entornos**. La autorización registra las dos huellas. Si el constructor está desconectado, comprueba `./iniciar.ps1 -Estado`.
3. Para limitar la prueba a un PR, reemplaza `main` por `prueba/consta-origen` en **Ramas autorizadas**. Indica el motivo y la vigencia. Revisa el comando y las dos salidas, pulsa **Firmar y aprobar** y comprueba que aparezca **Vigente**.
4. Crea la rama `prueba/consta-origen` en el fork con un cambio de prueba. Abre un PR en borrador **dentro del fork**, con esa rama como origen y `DavidJosueP2/Overleaf-Project:main` como destino. Comprueba el repositorio base que propone GitHub antes de crear el PR. El constructor descarta PR cuyo origen pertenezca a otro repositorio.
5. Comprueba el progreso en **Pull requests**. La primera ejecución puede tardar en preparar dependencias. Revisa el perfil, los controles y la evidencia **Autorización de firma**. Para repetir con otra política, envía un nuevo commit tras aprobarla. La compilación manual utiliza la rama predeterminada, que requiere su propia inclusión en las ramas autorizadas.
