import { CommonModule } from '@angular/common';
import { Component, ContentChildren, Directive, ElementRef, EventEmitter, Input, Output, QueryList, TemplateRef, ViewChild } from '@angular/core';
import { UiProgress } from './media';

@Component({
  selector: 'ui-resizable',
  standalone: true,
  template: `
    <div class="grid min-h-0 min-w-0 overflow-hidden rounded-surface border border-border"
      [style.grid-template-columns]="orientation === 'horizontal' ? track : null"
      [style.grid-template-rows]="orientation === 'vertical' ? track : null"
      [class.min-h-56]="orientation === 'vertical'">
      <div class="min-h-0 min-w-0 overflow-auto"><ng-content select="[uiPanelStart]"></ng-content></div>
      <div role="separator" tabindex="0" class="ui-resize-handle touch-none bg-border focus-visible:z-10"
        [class.cursor-col-resize]="orientation === 'horizontal'" [class.cursor-row-resize]="orientation === 'vertical'"
        [attr.aria-label]="label" [attr.aria-orientation]="orientation === 'horizontal' ? 'vertical' : 'horizontal'"
        [attr.aria-valuenow]="size" [attr.aria-valuemin]="lowerLimit" [attr.aria-valuemax]="upperLimit"
        (pointerdown)="begin($event)" (pointermove)="move($event)" (lostpointercapture)="end()"
        (keydown)="keyResize($event)"></div>
      <div class="min-h-0 min-w-0 overflow-auto"><ng-content select="[uiPanelEnd]"></ng-content></div>
    </div>
  `,
})
export class UiResizable {
  @Input() label = 'Redimensionar paneles';
  @Input() orientation: 'horizontal' | 'vertical' = 'horizontal';
  @Input() min = 15;
  @Input() max = 85;
  @Input() value = 50;
  @Output() readonly valueChange = new EventEmitter<number>();
  private pointer?: { id: number; start: number; size: number; dimension: number; direction: number };

  protected get lowerLimit(): number { return Math.max(0, Math.min(100, this.min)); }
  protected get upperLimit(): number { return Math.min(100, Math.max(this.lowerLimit, this.max)); }
  protected get size(): number { return this.clamp(this.value); }
  protected get track(): string { return `minmax(0, ${this.size}fr) 0.375rem minmax(0, ${100 - this.size}fr)`; }

  constructor(private readonly host: ElementRef<HTMLElement>) {}

  protected begin(event: PointerEvent): void {
    if (event.button !== 0 || this.pointer) return;
    const handle = event.currentTarget as HTMLElement;
    const area = handle.parentElement?.getBoundingClientRect();
    if (!area) return;
    const horizontal = this.orientation === 'horizontal';
    const dimension = horizontal ? area.width : area.height;
    if (!dimension) return;
    this.pointer = { id: event.pointerId, start: horizontal ? event.clientX : event.clientY,
      size: this.size, dimension, direction: horizontal ? this.direction() : 1 };
    handle.focus();
    handle.setPointerCapture(event.pointerId);
  }

  protected move(event: PointerEvent): void {
    const pointer = this.pointer;
    if (!pointer || pointer.id !== event.pointerId) return;
    const coordinate = this.orientation === 'horizontal' ? event.clientX : event.clientY;
    this.adjust(pointer.size + ((coordinate - pointer.start) * pointer.direction * 100) / pointer.dimension);
  }

  protected end(): void { this.pointer = undefined; }

  protected keyResize(event: KeyboardEvent): void {
    const horizontal = this.orientation === 'horizontal';
    const step = event.shiftKey ? 10 : 2;
    let value: number;
    switch (event.key) {
      case 'Home': value = this.lowerLimit; break;
      case 'End': value = this.upperLimit; break;
      case 'ArrowLeft': if (!horizontal) return; value = this.size - this.direction() * step; break;
      case 'ArrowRight': if (!horizontal) return; value = this.size + this.direction() * step; break;
      case 'ArrowUp': if (horizontal) return; value = this.size - step; break;
      case 'ArrowDown': if (horizontal) return; value = this.size + step; break;
      default: return;
    }
    event.preventDefault();
    this.adjust(value);
  }

  private direction(): number { return getComputedStyle(this.host.nativeElement).direction === 'rtl' ? -1 : 1; }
  private clamp(value: number): number { return Math.max(this.lowerLimit, Math.min(Math.round(value), this.upperLimit)); }
  private adjust(value: number): void {
    const next = this.clamp(value);
    if (next === this.size) return;
    this.value = next;
    this.valueChange.emit(next);
  }
}

let nextSidebarId = 0;

@Component({
  selector: 'ui-sidebar',
  standalone: true,
  template: `
    <button type="button" class="ui-button mb-2" data-variant="outline" data-size="sm"
      [attr.aria-expanded]="open" [attr.aria-controls]="id" (click)="toggle()">{{ open ? closeLabel : openLabel }}</button>
    <aside class="ui-sidebar" [hidden]="!open" [id]="id" [attr.aria-label]="label">
      <div class="ui-sidebar-content"><ng-content></ng-content></div>
    </aside>
  `,
})
export class UiSidebar {
  @Input() label = 'Navegación lateral';
  @Input() openLabel = 'Abrir menú';
  @Input() closeLabel = 'Cerrar menú';
  @Input() open = true;
  @Output() readonly openChange = new EventEmitter<boolean>();
  protected readonly id = `ui-sidebar-${++nextSidebarId}`;

  protected toggle(): void {
    this.open = !this.open;
    this.openChange.emit(this.open);
  }
}

@Directive({ selector: 'ng-template[uiQuestion]', standalone: true })
export class UiQuestion {
  @Input({ required: true }) uiQuestion!: string;
  @Input() validate?: () => string | null;
  @Input() optional = false;

  constructor(readonly template: TemplateRef<unknown>) {}
}

@Component({
  selector: 'ui-questionnaire',
  standalone: true,
  imports: [CommonModule, UiProgress],
  template: `
    <section *ngIf="current as question" class="ui-questionnaire" [attr.aria-label]="label">
      <ui-progress [label]="label" [value]="percent"></ui-progress>
      <h3 #heading tabindex="-1" class="text-base font-semibold">{{ question.uiQuestion }}</h3>
      <ng-container [ngTemplateOutlet]="question.template"></ng-container>
      <p *ngIf="error" role="alert" class="ui-field-error">{{ error }}</p>
      <div class="flex flex-wrap gap-2">
        <button type="button" class="ui-button" data-size="sm" data-variant="outline" [disabled]="index === 0" (click)="previous()">Anterior</button>
        <button *ngIf="question.optional" type="button" class="ui-button" data-size="sm" data-variant="ghost" (click)="advance(true)">Omitir</button>
        <button type="button" class="ui-button" data-size="sm" (click)="advance()">{{ last ? 'Finalizar' : 'Siguiente' }}</button>
      </div>
    </section>
  `,
})
export class UiQuestionnaire {
  @Input() label = 'Progreso del cuestionario';
  @Output() readonly completed = new EventEmitter<void>();
  @Output() readonly stepChange = new EventEmitter<number>();
  @ContentChildren(UiQuestion) private questions!: QueryList<UiQuestion>;
  @ViewChild('heading') private heading?: ElementRef<HTMLElement>;
  protected index = 0;
  protected error = '';

  protected get current(): UiQuestion | undefined { return this.questions?.get(this.index); }
  protected get last(): boolean { return this.index === this.questions.length - 1; }
  protected get percent(): number { return this.questions.length ? (this.index + 1) * 100 / this.questions.length : 0; }

  protected previous(): void { if (this.index > 0) this.go(this.index - 1); }

  protected advance(skip = false): void {
    const question = this.current;
    if (!question) return;
    this.error = skip ? '' : question.validate?.() ?? '';
    if (this.error) return;
    if (this.last) this.completed.emit();
    else this.go(this.index + 1);
  }

  private go(index: number): void {
    this.index = index;
    this.error = '';
    this.stepChange.emit(index);
    this.heading?.nativeElement.focus();
  }
}
