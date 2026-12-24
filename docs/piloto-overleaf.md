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

### Comando de compilación

```bash
(cd backend && mvn -B -o -DskipTests package) && (cd frontend && npm ci --offline --no-audit --no-fund && npm run build)
```

### Archivos o carpetas de salida

```text
backend/target/Backend-0.0.1-SNAPSHOT.jar
frontend/dist/frontend/browser
```

Se comprueban el JAR de Spring Boot y la aplicación Angular. El servicio de compilación LaTeX, la infraestructura de despliegue y las pruebas de carga quedan fuera de esta entrega. Maven omite las pruebas en este comando de empaquetado. El CI propio del repositorio conserva sus reglas.

## Autorización y PR en borrador

1. Guarda el proyecto. En **Autorización de firma**, crea tu clave si es la primera vez que apruebas un proyecto y descarga la copia cifrada. Si ya la registraste en otra sesión, puedes importar esa copia.
2. Selecciona **Spring Boot y Angular**. El worker local informa la huella de `eeasa-constructor:java21-node22` y la interfaz la muestra. Si falta, revisa el servicio con `./iniciar.ps1 -Estado`. La instalación de las herramientas del constructor es común a los proyectos del perfil.
3. Para limitar la prueba a un PR, reemplaza `main` por `prueba/consta-origen` en **Ramas autorizadas**. Indica el motivo y la vigencia. Revisa el comando y las dos salidas, pulsa **Firmar y aprobar** y comprueba que aparezca **Vigente**.
4. Crea la rama `prueba/consta-origen` en el fork con un cambio de prueba. Abre un PR en borrador **dentro del fork**, con esa rama como origen y `DavidJosueP2/Overleaf-Project:main` como destino. Comprueba el repositorio base que propone GitHub antes de crear el PR. El constructor descarta PR cuyo origen pertenezca a otro repositorio.
5. Comprueba el progreso en **Pull requests**. La primera ejecución puede tardar en preparar dependencias. Revisa el perfil, los controles y la evidencia **Autorización de firma**. Para repetir con otra política, envía un nuevo commit tras aprobarla. La compilación manual utiliza la rama predeterminada, que requiere su propia inclusión en las ramas autorizadas.
