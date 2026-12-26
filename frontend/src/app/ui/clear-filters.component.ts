import { Component, EventEmitter, Input, Output } from '@angular/core';
import { LucideAngularModule, X } from 'lucide-angular';
import { UiButton } from './primitives';

@Component({
  selector: 'ui-clear-filters',
  standalone: true,
  imports: [UiButton, LucideAngularModule],
  host: { class: 'inline-flex shrink-0' },
  template: `
    <button uiButton size="sm" variant="ghost" type="button" class="!size-8 !px-0 text-muted-foreground"
      [disabled]="!active" aria-label="Limpiar todos los filtros" title="Limpiar todos los filtros" (click)="clear.emit()">
      <lucide-icon [img]="icono" [size]="16" aria-hidden="true"></lucide-icon>
    </button>
  `,
})
export class UiClearFilters {
  @Input() active = false;
  @Output() readonly clear = new EventEmitter<void>();
  protected readonly icono = X;
}
