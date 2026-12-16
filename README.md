# Verificador de artefactos

Base de la aplicación de tesis para la verificación previa a la liberación de artefactos de software en EEASA.

- `backend/` usa Spring Boot 2.7.12 y Gradle 8.3. Se compila con el JDK 17 para Java 8.
- `frontend/` usa Angular 16.2.12, Angular CLI 16.2.16, Node.js 18.20.8 y npm 10.8.2.

## Desarrollo local

En una terminal de PowerShell, abre `backend/` y selecciona el JDK 17 instalado en el equipo.

```powershell
$env:JAVA_HOME = 'C:\Program Files\Amazon Corretto\jdk17.0.20_8'
.\gradlew.bat bootRun
```

En otra terminal, abre `frontend/` para instalar las dependencias y arrancar Angular.

```powershell
node --version
npm ci
npm start
```

Angular sirve la interfaz en `http://localhost:4200`. Su proxy local envía las llamadas a `/verificador-artefactos/api` al backend en el puerto 8080. La comprobación de conexión está en `/diagnostico`.

La ruta `/componentes` muestra ejemplos del [kit de interfaz](frontend/UI.md).

## Revisión manual

La pantalla inicial carga un WAR mediante `POST /api/revisiones` y consulta el estado mediante `GET /api/revisiones/{id}`. Usa un WAR de prueba para recorrer la carga. La preparación abre el contenedor para validar su estructura y calcula SHA-256. El estado **WAR preparado** indica que el archivo está listo para los controles de verificación.

El tamaño máximo inicial es de 150 MiB. Spring Boot lo configura con `spring.servlet.multipart.max-file-size` y `spring.servlet.multipart.max-request-size`. Los WAR y sus estados se guardan en el directorio configurado por `verificador.revisiones.directorio`, que por defecto es `./data/revisiones` relativo al proceso del backend.

## Compilación

Ejecuta `.\gradlew.bat bootWar` desde `backend/` para generar `backend/build/libs/verificador-artefactos.war`. El descriptor del WAR configura `/verificador-artefactos` como el contexto de WebLogic.

Ejecuta `npm run build` desde `frontend/` para generar los archivos estáticos en `frontend/dist/verificador-frontend/`. Al servir el frontend y el backend bajo el mismo origen, ese servidor debe enrutar `/verificador-artefactos/api` al WAR.
