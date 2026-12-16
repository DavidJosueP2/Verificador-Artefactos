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

Angular sirve la interfaz en `http://localhost:4200`. Su proxy local envía las llamadas a `/verificador-artefactos/api` al backend en el puerto 8080. La vista inicial consulta `GET /verificador-artefactos/api/salud` para comprobar la conexión.

La ruta `/componentes` muestra ejemplos del [kit de interfaz](frontend/UI.md).

## Compilación

Ejecuta `.\gradlew.bat bootWar` desde `backend/` para generar `backend/build/libs/verificador-artefactos.war`. El descriptor del WAR configura `/verificador-artefactos` como el contexto de WebLogic.

Ejecuta `npm run build` desde `frontend/` para generar los archivos estáticos en `frontend/dist/verificador-frontend/`. Al servir el frontend y el backend bajo el mismo origen, ese servidor debe enrutar `/verificador-artefactos/api` al WAR.
