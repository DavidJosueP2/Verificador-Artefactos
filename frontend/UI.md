# Kit de interfaz

## Proyectos y verificaciones

Los títulos de página y de sección usan Fraunces. Los controles, estados y tablas usan Plus Jakarta Sans. Las superficies principales se distinguen por su fondo y su espacio interior, con tarjetas sin bordes y separadores discretos entre filas. El contexto técnico aparece junto a cada proyecto o expediente. Las rutas y los comandos usan la fuente monoespaciada cuando se muestran como datos.

Los componentes viven en `src/app/ui/`. Importa las piezas standalone que necesites o `UiModule` para acceder al conjunto y a las directivas de Angular CDK. El catálogo interactivo está en `/componentes` y se carga al abrir esa ruta.

Para campos de selección usa `ui-select`. La selección simple devuelve un valor y admite `[searchable]="true"`. La selección múltiple se activa con `[multiple]="true"`, incluye un filtro y devuelve un arreglo. Ambos modos admiten `ngModel`, formularios reactivos y opciones deshabilitadas.

### Continuidad visual del producto

- Usa las superficies y variables existentes, también en móvil y modo oscuro. Los formularios y las fichas organizan el contenido con espacios y separadores. Las listas de componentes usan la selección horizontal existente y las pantallas de revisión reutilizan `reporte-revision.component.*` y `detalle-control.component.*`.
- En Configuración de proyectos las propuestas de comando y salida se muestran junto a sus campos editables. La validación previa presenta los estados reales de detección, configuración e imágenes en una lista plana. Las comprobaciones que dependen de ejecutar la construcción se muestran como pendientes de verificar durante el trabajo.
- Mi perfil concentra la identidad de cuenta, la conexión de GitHub y el ciclo de vida de la clave personal. Las autorizaciones de alcance se revisan por proyecto y enlazan al perfil, que ofrece el registro, importación, respaldo PEM, renovación y revocación de la clave.
- Los filtros de proyectos, controles, inventario, SBOM y entornos utilizan `ui-select` con `variant="chip"` y `clearable`. La etiqueta presenta el nombre del filtro, dos puntos, hasta los dos primeros valores seleccionados, puntos suspensivos cuando quedan más valores y el contador total. Los valores completos se consultan al abrir el selector o al pasar el cursor sobre la etiqueta. Cada etiqueta mantiene su limpieza individual. Al final del grupo usa `ui-clear-filters`, con la X que restablece los filtros y la búsqueda de la vista. El selector de orden mantiene el valor del orden seleccionado. Cuando haya paginación, usa `ui-pagination`, muestra el total y vuelve a la primera página al cambiar o limpiar los filtros.
- El listado de Proyectos usa búsqueda por nombre o repositorio y etiquetas de estado, fuente, ecosistema y última revisión. Cada fila conserva el icono y el vínculo al proyecto, y muestra su configuración de compilación, los logotipos de entornos con nombres accesibles y el último trabajo registrado. En móvil esos datos se distribuyen debajo de la identidad del proyecto.
- El encabezado de una revisión da prioridad al título del PR, su número y autor, con proyecto, SHA y rama como contexto. La flecha de regreso se conserva accesible aunque sea solo un icono. El título del proyecto corresponde a la vista general. Los tiempos se muestran junto al resultado, a la derecha cuando el espacio lo permite.
- Cada ficha de control tiene Resultado, Ficha técnica, Evidencias y Trazabilidad. Reutiliza los estados y pasos reales del motor. Las evidencias muestran el proyecto, el commit abreviado, el nombre del archivo y su SHA-256. El nombre descargado añade una referencia abreviada de revisión. El identificador canónico continúa en la API y en las referencias firmadas.
- Para seguimiento de trabajos muestra las etapas y el progreso que informa el constructor o el evaluador. El progreso de controles se basa en los evaluados y el total del perfil. El catálogo y la configuración usan los SVG locales de npm, Maven y Gradle en `src/assets/ecosistemas` y las versiones del entorno disponibles.
- El espacio de scrollbar está reservado para evitar movimientos en las transiciones de carga. El footer es discreto y contiene identidad y descripción breve del producto. Mantén el kit y el diseño actual al añadir controles.

## Cambiar los colores

Edita los valores de [`src/styles/_theme.scss`](src/styles/_theme.scss). Los bloques `:root` y `.dark` tienen las mismas variables de color. La paleta de partida es neutra. Las clases `bg-primary`, `text-primary-foreground`, `border-border` y `bg-primary/50` leen estas variables. Los estados de interacción, los overlays y los gráficos también las usan. [Convención de temas de shadcn/ui](https://ui.shadcn.com/docs/theming)

Para cambiar el color principal, reemplaza estas dos variables en cada bloque del archivo.

```css
:root {
  --primary: #1d4ed8;
  --primary-foreground: #fff;
}

.dark {
  --primary: #93c5fd;
  --primary-foreground: #172554;
}
```

Cambia `--background` con `--foreground` para el fondo general, `--card` con `--card-foreground` para las tarjetas, `--ring` para el foco y `--chart-1` a `--chart-5` para los gráficos. El selector de tema guarda la preferencia en el navegador. Plus Jakarta Sans y Fraunces se sirven localmente con sus licencias OFL. Las formas, los radios y la tipografía son independientes de la paleta.

## Cobertura del catálogo oficial

Esta tabla coteja las 66 entradas de [All Components](https://ui.shadcn.com/docs/components#all-components) y añade [Sonner](https://ui.shadcn.com/docs/components/radix/sonner), que tiene una ficha propia en Radix. Cada entrada corresponde a una implementación o composición en Angular 16. La tabla describe el contrato disponible en este proyecto, con APIs de Angular, CDK, Material o HTML nativo. Los ejemplos adicionales de cada ficha, la colección AI Elements y los bloques del registro tienen un alcance diferente.

| Componente | Implementación en Angular | Ejemplo en el catálogo |
| --- | --- | --- |
| Accordion | `uiAccordion` con elementos `details` | Interacciones |
| Alert | `.ui-alert` con `role` según la prioridad | Básicos |
| Alert Dialog | `uiDialogTrigger` con `dialogKind="alert-dialog"` | Básicos |
| Aspect Ratio | `.ui-aspect-ratio` y `--aspect-ratio` | Datos y medios |
| Attachment | `.ui-attachment` con contenido y acciones | Básicos |
| Avatar | `ui-avatar` con imagen y respaldo de iniciales | Básicos |
| Badge | `uiBadge` con variantes semánticas | Básicos |
| Breadcrumb | `.ui-breadcrumb` con `aria-current` | Cabecera del catálogo |
| Bubble | `.ui-bubble` con `data-side="end"` opcional | Básicos |
| Button | `uiButton` en botones o enlaces | Básicos |
| Button Group | `.ui-button-group` para controles conectados | Básicos |
| Calendar | `ui-calendar` con selección individual o intervalo | Formularios |
| Card | `.ui-card` y sus secciones | Básicos |
| Carousel | `ui-carousel` con diapositivas `.ui-carousel-slide` | Datos y medios |
| Chart | `ui-chart` con Chart.js, variables del tema y descripción accesible | Datos y medios |
| Checkbox | `input[type="checkbox"].ui-checkbox` | Formularios |
| Code Block | `ui-code-block` con copia y resaltado para JSON, YAML, Bash y SQL | Datos y medios |
| Collapsible | `details.ui-collapsible` con `summary` | Interacciones |
| Combobox | `ui-combobox` con búsqueda, teclado y Angular Forms | Formularios |
| Command | `ui-command` con secciones, búsqueda, selección por teclado y texto de atajos | Interacciones |
| Context Menu | `cdkContextMenuTriggerFor` y `.ui-menu` | Interacciones |
| Data Table | `ui-data-table` con filtro, ordenación, paginación y selección opcional | Datos y medios |
| Date Picker | `ui-date-picker` y `ui-date-range-picker` | Formularios |
| Dialog | `uiDialogTrigger` y `ui-dialog-panel` | Interacciones |
| Direction | `uiDirection` para `ltr`, `rtl` o `auto` | Datos y medios |
| Drawer | `uiDialogTrigger` con `dialogKind="drawer"` | Interacciones |
| Dropdown Menu | `cdkMenuTriggerFor`, `cdkMenuItem` y `.ui-menu` | Interacciones |
| Empty | `.ui-empty` | Básicos |
| Field | `.ui-field`, `.ui-field-description` y `.ui-field-error` con etiquetas asociadas | Formularios |
| Hover Card | `uiHoverCard` con activación por puntero o foco y retardo configurable | Interacciones |
| Input | `uiInput` sobre `input` nativo | Formularios |
| Input Group | `.ui-input-group` con adornos y acciones | Formularios |
| Input OTP | `uiInputOtp` con pegado de dígitos y Angular Forms | Formularios |
| Item | `.ui-item` y `.ui-item-body` | Básicos |
| Kbd | `kbd.ui-kbd` | Básicos |
| Label | `label.ui-label` u otra etiqueta asociada dentro de `.ui-field` | Formularios |
| Marker | `.ui-marker` | Básicos |
| Menubar | `cdkMenuBar` con `.ui-menubar` | Interacciones |
| Message | `.ui-message` y `.ui-bubble` | Básicos |
| Message Scroller | `ui-message-scroller` con desplazamiento al final | Básicos |
| Native Select | `select[uiNativeSelect]` | Disponible en el kit |
| Navigation Menu | `ui-navigation-menu` con enlaces del router y grupos desplegables | Interacciones |
| Pagination | `ui-pagination` con números, elipsis y anterior/siguiente | Datos y medios |
| Popover | `uiPopover` con overlay, Escape y restitución del foco | Interacciones |
| Progress | `ui-progress` determinado o indeterminado | Datos y medios |
| Questionnaire | `ui-questionnaire` con plantillas `uiQuestion` | Formularios |
| Radio Group | `fieldset.ui-radio-group` e inputs `.ui-radio` del mismo nombre | Formularios |
| Resizable | `ui-resizable` con arrastre y teclado | Interacciones |
| Scroll Area | `.ui-scroll-area` con desplazamiento nativo | Básicos, mensajes |
| Select | `ui-select` integrado con Angular Forms | Formularios |
| Separator | `.ui-separator` con orientación horizontal o vertical | Básicos |
| Sheet | `uiDialogTrigger` con `dialogKind="sheet"` | Interacciones |
| Sidebar | `ui-sidebar` con estado `open` | Interacciones |
| Skeleton | `.ui-skeleton` con respeto a movimiento reducido | Básicos |
| Slider | `ui-slider` de valor único o intervalo con dos controles | Formularios |
| Spinner | `.ui-spinner` con etiqueta accesible cuando anuncia un estado | Básicos |
| Switch | `input[type="checkbox"][uiSwitch]` | Formularios |
| Table | `.ui-table` y `.ui-table-wrapper` sobre HTML semántico | Datos y medios |
| Tabs | `ui-tabs` con plantillas `uiTab` | Todas las secciones |
| Textarea | `textarea[uiTextarea]` | Formularios |
| Toast | `UiToastService.show()` con acción y cierre | Básicos |
| Toggle | `uiToggle` y `[(pressed)]` | Básicos |
| Toggle Group | `ui-toggle-group` de selección simple o múltiple, con teclado | Interacciones |
| Tooltip | `matTooltip` con colores del tema | Básicos |
| Trace | `.ui-trace` con `.ui-trace-line` | Básicos |
| Typography | `.ui-typography` y utilidades de familia tipográfica | Datos y medios |
| Sonner | `ui-sonner` y `UiToastService.promise()` con carga, éxito y error | Interacciones |

Mantén el HTML propio de cada control. Usa botones para las acciones, enlaces para navegar y etiquetas asociadas para los campos. Los componentes exponen entradas y eventos de Angular para que cada pantalla gestione sus datos.
