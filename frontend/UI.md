# Kit de interfaz

Los componentes viven en `src/app/ui/`. Importa las piezas standalone que necesites o `UiModule` para acceder al conjunto y a las directivas de Angular CDK. El catálogo interactivo está en `/componentes` y se carga al abrir esa ruta.

## Estilos y tipografía

Tailwind CSS 3 resuelve las clases semánticas a partir de `src/styles/_theme.scss`. Usa `bg-background`, `text-foreground`, `bg-card`, `text-muted-foreground`, `border-border` y `rounded-surface` en vez de fijar colores por pantalla. El tema oscuro usa la clase `.dark` en el documento e inicializa la preferencia guardada o la del sistema.

Plus Jakarta Sans y Fraunces se sirven localmente con sus licencias OFL. Usa `font-sans` en el cuerpo, `font-serif` para encabezados editoriales y `font-heading` en títulos de interfaz. La pila de títulos contempla Axiforma si está instalada y vuelve a Plus Jakarta Sans en los demás casos. `font-ui` usa la fuente del sistema en Apple y Plus Jakarta Sans como alternativa. El repositorio distribuye solo las dos familias OFL.

## Componentes y patrones

| Familia | Componentes y clases |
| --- | --- |
| Primitivas | `uiButton`, `uiBadge`, `uiAvatar`, `.ui-alert`, `.ui-card`, `.ui-aspect-ratio`, `.ui-button-group`, `.ui-breadcrumb`, `.ui-empty`, `.ui-item`, `.ui-kbd`, `.ui-marker`, `.ui-separator`, `.ui-skeleton`, `.ui-spinner`, `uiDirection` y utilidades tipográficas. |
| Formularios | `uiInput`, `uiTextarea`, `uiNativeSelect`, `uiSwitch`, `.ui-checkbox`, `.ui-radio-group`, `.ui-slider`, `.ui-field`, `.ui-input-group`, `uiInputOtp`, `ui-select`, `ui-combobox`, `ui-date-picker`, `ui-calendar`, `uiToggle` y `ui-questionnaire` con pasos proyectados. Los controles de entrada personalizados admiten Angular Forms. |
| Navegación | `ui-tabs` con plantillas `uiTab`, `uiAccordion`, `.ui-collapsible`, `ui-sidebar`, `ui-pagination`, menús y submenús con `cdkMenu`, `cdkMenuTriggerFor`, `cdkContextMenuTriggerFor`, `cdkMenuBar` y grupos con `cdkListbox`. |
| Superficies | `uiDialogTrigger` y `ui-dialog-panel` para diálogo, confirmación, panel lateral y drawer. `uiPopover` permite activar por clic o por puntero. `matTooltip` da ayuda breve. Combina diálogo y combobox para un buscador de acciones. `UiToastService` publica notificaciones en `ui-toaster`. |
| Datos y medios | `.ui-table`, `ui-data-table`, `ui-progress`, `ui-chart`, `ui-carousel`, `ui-resizable`, `ui-code-block`, `.ui-scroll-area`, `.ui-attachment`, `.ui-bubble`, `.ui-message`, `ui-message-scroller`, `.ui-trace` y `ui-social-feedback`. |

Mantén el HTML propio de cada control. Por ejemplo, usa un `button` para una acción, un `a` para navegar y un `label` asociado para cada campo. Las clases visuales de tablas, tarjetas y mensajes preservan esa semántica. Los componentes iterables exponen entradas y eventos de Angular para que cada pantalla gestione sus datos.

Ejemplo de una confirmación con salida explícita

```html
<button uiButton type="button" [uiDialogTrigger]="confirmacion"
  dialogKind="alert-dialog" dialogLabel="Descartar borrador">Descartar</button>

<ng-template #confirmacion let-dialogRef="dialogRef">
  <ui-dialog-panel [closeButton]="false">
    <h2 class="ui-dialog-heading">¿Descartar el borrador?</h2>
    <div class="ui-dialog-footer">
      <button uiButton type="button" variant="outline" (click)="dialogRef.close()">Cancelar</button>
      <button uiButton type="button" variant="destructive" (click)="dialogRef.close(true)">Descartar</button>
    </div>
  </ui-dialog-panel>
</ng-template>
```

Este kit adapta los patrones de FORIS y shadcn a las APIs de Angular 16. Los componentes se componen con directivas y plantillas de Angular. Algunos patrones tienen una API más acotada, como la tabla con ordenación y paginación local, el bloque de código con copia de texto y el selector de una fecha.
