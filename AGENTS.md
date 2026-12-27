# Consta Origen

El repositorio pertenece al marco de verificación previa a la liberación de software de la tesis de EEASA. Antes de implementar o seleccionar controles, leer:

1. [Continuidad de la tesis](docs/continuidad-tesis.md).
2. [Guía de implementación de controles](docs/implementacion-controles.md).
3. [Selección y validación vigente](docs/lote-4-controles.md) y [precedente histórico](docs/lote-3-controles.md), como referencias de selección, ficha, evidencia y validación.
4. [README](README.md) para arquitectura, operación y versiones, y [guía de interfaz](frontend/UI.md) para cambios de frontend.

Consultar los controles obligatorios del perfil vigente en `Informe.obligatorios` y el estado en la documentación de continuidad. Mantener los IDs de la derivación OE1, las versiones persistidas, la autorización por revisión y el significado real de los resultados. El catálogo académico de 135 controles derivados es la base para los siguientes incrementos. Los resultados SCA son informativos en los perfiles actuales. Conservar la cobertura histórica y documentar cada lote en `docs/`, actualizando el estado en `docs/continuidad-tesis.md`.

Consultar `git status` antes de editar. Respetar el trabajo existente y utilizar pruebas aisladas. Los documentos académicos residen en `../estudio_slsa/` y `../propuesta_entrega_final/`. Los datos, credenciales, firmas privadas y configuración local de la instalación quedan fuera del repositorio.

**Regla importante de arquitectura y nomenclatura.** Las fases de desarrollo pertenecen a los documentos de planificación y seguimiento de la tesis. En el código, las variables, clases, métodos, pruebas y condiciones deben expresar responsabilidades, capacidades y contratos del dominio. La evaluación se determina por el perfil persistido y los controles que exige. Evitar nombres y ramas de ejecución basados en el orden de los incrementos. Las versiones identifican contratos de evaluación históricos y se mantienen mientras haya expedientes que los utilicen.
