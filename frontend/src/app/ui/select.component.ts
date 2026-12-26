import { CommonModule, DOCUMENT } from '@angular/common';
import { ConnectedPosition, Overlay, OverlayModule } from '@angular/cdk/overlay';
import { Component, ElementRef, EventEmitter, forwardRef, HostListener, Inject, Input, Output, ViewChild } from '@angular/core';
import { ControlValueAccessor, NG_VALUE_ACCESSOR } from '@angular/forms';
import { Check, ChevronDown, LucideAngularComponent, LucideAngularModule, Search, X } from 'lucide-angular';

type SelectKey = string | number;
type SelectValue<T extends SelectKey> = T | readonly T[] | null;

export interface UiOption<T extends SelectKey = string> {
  value: T;
  label: string;
  disabled?: boolean;
  icono?: string;
}

type SelectRow<T extends SelectKey> = UiOption<T> | { value: null; label: string; disabled?: false; icono?: undefined };

@Component({
  selector: 'ui-select',
  standalone: true,
  imports: [CommonModule, OverlayModule, LucideAngularModule],
  providers: [{ provide: NG_VALUE_ACCESSOR, multi: true, useExisting: forwardRef(() => UiSelect) }],
  templateUrl: './select.component.html',
  styleUrls: ['./select.component.scss'],
})
export class UiSelect<T extends SelectKey = string> implements ControlValueAccessor {
  private static sequence = 0;

  @Input({ required: true }) label!: string;
  @Input() placeholder = 'Selecciona una opción';
  @Input() searchPlaceholder = 'Filtrar opciones…';
  @Input() emptyText = 'No hay opciones disponibles.';
  @Input() multiple = false;
  @Input() searchable = false;
  @Input() required = false;
  @Input() clearable = false;
  @Input() hideLabel = false;
  @Input() variant: 'field' | 'chip' = 'field';
  @Input() chipIcon?: LucideAngularComponent['img'];
  @Input() set disabled(value: boolean) {
    this.inputDisabled = value;
    if (this.isDisabled) this.close(false);
  }

  @Input() set options(items: readonly UiOption<T>[]) {
    const previous = this.visibleOptions[this.activeIndex]?.value;
    this.items = items ?? [];
    this.filterOptions(previous);
  }

  @Output() readonly valueChange = new EventEmitter<SelectValue<T>>();

  @ViewChild('trigger', { static: true }) private trigger!: ElementRef<HTMLButtonElement>;

  protected readonly id = 'ui-select-' + ++UiSelect.sequence;
  protected readonly checkIcon = Check;
  protected readonly arrowIcon = ChevronDown;
  protected readonly searchIcon = Search;
  protected readonly clearIcon = X;
  protected readonly positions: ConnectedPosition[] = [
    { originX: 'start', originY: 'bottom', overlayX: 'start', overlayY: 'top', offsetY: 5 },
    { originX: 'start', originY: 'top', overlayX: 'start', overlayY: 'bottom', offsetY: -5 },
  ];
  protected readonly scrollStrategy = this.overlay.scrollStrategies.reposition({ scrollThrottle: 16 });
  protected visibleOptions: readonly SelectRow<T>[] = [];
  protected activeIndex = -1;
  protected keyboardNavigation = false;
  protected query = '';
  protected open = false;
  protected panelWidth = '';

  private items: readonly UiOption<T>[] = [];
  private selection = new Set<T>();
  private inputDisabled = false;
  private formDisabled = false;
  private typeahead = '';
  private lastKeyTime = 0;
  private onChange = (_value: SelectValue<T>) => {};
  private onTouched = () => {};

  constructor(private readonly overlay: Overlay, @Inject(DOCUMENT) private readonly document: Document) {}

  protected get isDisabled(): boolean { return this.inputDisabled || this.formDisabled; }
  protected get hasSearch(): boolean { return this.multiple || this.searchable; }

  protected get compactChip(): boolean { return this.variant === 'chip' && (this.clearable || this.multiple); }

  protected get chipAriaLabel(): string {
    const labels = this.selectedLabels;
    const texto = this.chipText(labels);
    return this.compactChip && labels.length
      ? `${texto}, ${labels.length} ${labels.length === 1 ? 'opción seleccionada' : 'opciones seleccionadas'}` : texto;
  }

  protected chipText(labels: readonly string[]): string {
    if (!labels.length) return this.label;
    const visibles = this.compactChip ? labels.slice(0, 2) : labels;
    return this.label + ': ' + visibles.join(', ') + (this.compactChip && labels.length > 2 ? '…' : '');
  }

  protected get selectedLabels(): string[] {
    return this.items.filter(option => this.isSelected(option)).map(option => option.label);
  }

  protected get selectedIcon(): string | undefined {
    return this.variant === 'field' && !this.multiple
      ? this.items.find(option => this.isSelected(option))?.icono : undefined;
  }

  protected isSelected(option: SelectRow<T>): boolean {
    return option.value === null ? !this.selection.size : this.selection.has(option.value);
  }

  writeValue(value: SelectValue<T>): void {
    this.selection = new Set(value == null ? [] : typeof value === 'string' || typeof value === 'number' ? [value] : value);
    if (!this.open) this.activeIndex = this.initialIndex();
  }

  registerOnChange(change: (value: SelectValue<T>) => void): void { this.onChange = change; }
  registerOnTouched(touched: () => void): void { this.onTouched = touched; }

  setDisabledState(disabled: boolean): void {
    this.formDisabled = disabled;
    if (this.isDisabled) this.close(false);
  }

  @HostListener('window:resize')
  protected measureTrigger(): void {
    if (!this.open) return;
    const width = Math.max(Math.ceil(this.trigger.nativeElement.getBoundingClientRect().width), this.variant === 'chip' ? 224 : 0);
    this.panelWidth = 'min(' + width + 'px, calc(100vw - 16px))';
  }

  @HostListener('window:scroll')
  protected closeWhenAnchorLeavesViewport(): void {
    if (!this.open) return;
    const bounds = this.trigger.nativeElement.getBoundingClientRect();
    if (bounds.bottom <= 0 || bounds.top >= this.document.documentElement.clientHeight) this.close(false);
  }

  protected toggle(event: MouseEvent): void {
    if (this.open) this.close(true);
    else this.show(false, event.detail === 0);
  }

  protected openFromKeyboard(event: KeyboardEvent): void {
    if (event.key !== 'ArrowDown' && event.key !== 'ArrowUp') return;
    event.preventDefault();
    this.show(event.key === 'ArrowUp', true);
  }

  protected focusPopup(): void {
    this.document.defaultView?.requestAnimationFrame(() => {
      if (!this.open) return;
      this.document.getElementById(this.id + (this.hasSearch ? '-query' : '-list'))?.focus({ preventScroll: true });
      this.revealActive();
    });
  }

  protected filter(event: Event): void {
    this.query = (event.target as HTMLInputElement).value;
    this.filterOptions();
    const list = this.document.getElementById(this.id + '-list');
    if (list) list.scrollTop = 0;
  }

  protected choose(option: SelectRow<T> | undefined): void {
    if (this.isDisabled || !option || option.disabled) return;
    if (option.value === null) {
      this.clearSelection();
      return;
    }
    if (!this.multiple) {
      this.selection = new Set([option.value]);
      this.emit(option.value);
      this.close(true);
    } else {
      if (this.isSelected(option)) this.selection.delete(option.value);
      else this.selection.add(option.value);
      this.emit([...this.selection]);
    }
  }

  protected clearSelection(): void {
    if (this.isDisabled) return;
    this.selection.clear();
    this.emit(null);
    this.close(false);
    this.trigger.nativeElement.focus({ preventScroll: true });
  }

  protected close(restoreFocus: boolean): void {
    if (!this.open) return;
    this.open = false;
    this.onTouched();
    if (restoreFocus && !this.isDisabled) this.trigger.nativeElement.focus({ preventScroll: true });
  }

  protected outside(event: MouseEvent): void {
    if (!event.composedPath().includes(this.trigger.nativeElement)) this.close(false);
  }

  protected blurTrigger(): void {
    if (!this.open) this.onTouched();
  }

  protected leavePopup(event: FocusEvent): void {
    const next = event.relatedTarget as Node | null;
    const panel = event.currentTarget as HTMLElement;
    if (next && !panel.contains(next) && next !== this.trigger.nativeElement) this.close(false);
  }

  protected onPopupKey(event: KeyboardEvent): void {
    if (event.isComposing) return;
    this.keyboardNavigation = true;
    switch (event.key) {
      case 'Escape':
        event.preventDefault();
        event.stopPropagation();
        this.close(true);
        return;
      case 'Tab':
        // El panel vive en un portal. Tab debe continuar desde el botón en el formulario.
        this.close(true);
        return;
      case 'ArrowDown':
      case 'ArrowUp':
        event.preventDefault();
        this.move(event.key === 'ArrowDown' ? 1 : -1);
        return;
      case 'Home':
      case 'End':
        if (!this.hasSearch) {
          event.preventDefault();
          this.toEdge(event.key === 'End');
        }
        return;
      case 'Enter':
      case ' ':
        if (event.key === ' ' && this.hasSearch) return;
        event.preventDefault();
        this.choose(this.visibleOptions[this.activeIndex]);
        return;
      default:
        if (!this.hasSearch && event.key.length === 1 && !event.ctrlKey && !event.metaKey && !event.altKey) {
          this.findByPrefix(event.key);
        }
    }
  }

  private show(last = false, keyboard = false): void {
    if (this.open || this.isDisabled) return;
    this.keyboardNavigation = keyboard;
    this.query = '';
    this.typeahead = '';
    this.lastKeyTime = 0;
    this.filterOptions();
    this.activeIndex = last ? this.enabledIndices().pop() ?? -1 : this.initialIndex();
    this.open = true;
    this.measureTrigger();
  }

  private filterOptions(preferred?: T | null): void {
    const query = this.normalize(this.query.trim());
    this.visibleOptions = query ? this.items.filter(item => this.normalize(item.label).includes(query)) : this.items;
    if (this.clearable && !this.multiple && !query && (this.visibleOptions.length || this.selection.size)) {
      this.visibleOptions = [{ value: null, label: this.placeholder }, ...this.visibleOptions];
    }
    this.activeIndex = preferred === undefined ? -1 : this.visibleOptions.findIndex(item => item.value === preferred && !item.disabled);
    if (this.activeIndex < 0) this.activeIndex = this.visibleOptions.findIndex(item => !item.disabled);
  }

  private initialIndex(): number {
    const index = this.visibleOptions.findIndex(item => !item.disabled && this.isSelected(item));
    return index < 0 ? this.visibleOptions.findIndex(item => !item.disabled) : index;
  }

  private enabledIndices(): number[] {
    return this.visibleOptions.flatMap((item, index) => item.disabled ? [] : [index]);
  }

  private move(step: number): void {
    const enabled = this.enabledIndices();
    if (!enabled.length) return;
    const current = enabled.indexOf(this.activeIndex);
    const index = current < 0 ? (step > 0 ? 0 : enabled.length - 1) : (current + step + enabled.length) % enabled.length;
    this.activate(enabled[index]);
  }

  private toEdge(last: boolean): void {
    const enabled = this.enabledIndices();
    this.activate((last ? enabled.pop() : enabled[0]) ?? -1);
  }

  private findByPrefix(key: string): void {
    const now = Date.now();
    const letter = this.normalize(key);
    const previous = this.typeahead;
    this.typeahead = now - this.lastKeyTime < 500 && previous !== letter ? previous + letter : letter;
    this.lastKeyTime = now;
    const enabled = this.enabledIndices();
    const current = enabled.indexOf(this.activeIndex);
    const search = this.typeahead.length === 1 ? enabled.slice(current + 1).concat(enabled.slice(0, current + 1)) : enabled;
    const index = search.find(i => this.normalize(this.visibleOptions[i].label).startsWith(this.typeahead));
    if (index !== undefined) this.activate(index);
  }

  private activate(index: number): void {
    this.activeIndex = index;
    this.revealActive();
  }

  private revealActive(): void {
    const list = this.document.getElementById(this.id + '-list');
    const active = this.document.getElementById(this.id + '-option-' + this.activeIndex);
    if (!list || !active) return;
    const viewport = list.getBoundingClientRect();
    const item = active.getBoundingClientRect();
    if (item.top < viewport.top) list.scrollTop += item.top - viewport.top;
    else if (item.bottom > viewport.bottom) list.scrollTop += item.bottom - viewport.bottom;
  }

  private normalize(value: string): string {
    return value.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLocaleLowerCase();
  }

  private emit(value: SelectValue<T>): void {
    this.onChange(value);
    this.valueChange.emit(value);
  }
}
