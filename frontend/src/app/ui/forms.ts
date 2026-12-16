import { CommonModule } from '@angular/common';
import { Component, DestroyRef, Directive, ElementRef, EventEmitter, forwardRef, Input, Output } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ControlValueAccessor, FormControl, FormGroup, NG_VALUE_ACCESSOR, ReactiveFormsModule } from '@angular/forms';
import { DateAdapter, MAT_DATE_LOCALE, MatNativeDateModule } from '@angular/material/core';
import { DateRange, MatDatepickerIntl, MatDatepickerModule } from '@angular/material/datepicker';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSliderModule } from '@angular/material/slider';
import { UiDatepickerIntl } from './datepicker-intl';

const dateProviders = [
  { provide: MAT_DATE_LOCALE, useValue: 'es-EC' },
  { provide: MatDatepickerIntl, useClass: UiDatepickerIntl },
];

export interface UiOption {
  value: string;
  label: string;
  disabled?: boolean;
}

let nextFieldId = 0;

@Component({
  selector: 'ui-combobox',
  standalone: true,
  imports: [CommonModule],
  providers: [{ provide: NG_VALUE_ACCESSOR, multi: true, useExisting: forwardRef(() => UiCombobox) }],
  template: `
    <div class="relative">
      <label class="ui-label mb-1.5 block" [for]="id">{{ label }}</label>
      <div class="ui-input-group">
        <input class="ui-input" autocomplete="off" role="combobox" aria-autocomplete="list"
          [id]="id" [value]="query" [placeholder]="placeholder" [disabled]="disabled"
          [attr.aria-controls]="id + '-options'" [attr.aria-expanded]="open"
          [attr.aria-activedescendant]="open && active >= 0 ? id + '-option-' + active : null"
          (input)="filter($event)" (keydown)="onKey($event)" (blur)="onBlur($event)">
        <button class="ui-button shrink-0" type="button" data-variant="ghost" data-size="sm"
          tabindex="-1" [disabled]="disabled" aria-label="Mostrar u ocultar opciones"
          (mousedown)="$event.preventDefault()" (click)="toggle()">
          <svg aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round"><path d="m7 10 5 5 5-5"/></svg>
        </button>
      </div>
      <div class="ui-overlay-surface absolute inset-x-0 top-full z-20 mt-1.5" [hidden]="!open">
        <ul role="listbox" [id]="id + '-options'" [attr.aria-label]="label">
          <li *ngFor="let option of results; index as i" role="option"
            [id]="id + '-option-' + i" [attr.aria-selected]="option.value === value"
            [attr.aria-disabled]="option.disabled ? true : null" [class.bg-accent]="i === active"
            class="ui-menu-item cursor-default aria-disabled:opacity-50"
            (mousedown)="$event.preventDefault()" (click)="select(option)">
              {{ option.label }}
          </li>
        </ul>
        <p *ngIf="!results.length" class="px-2 py-1.5 text-sm text-muted-foreground" role="status">{{ emptyText }}</p>
      </div>
    </div>
  `,
})
export class UiCombobox implements ControlValueAccessor {
  @Input({ required: true }) label!: string;
  @Input() placeholder = 'Buscar…';
  @Input() emptyText = 'Sin coincidencias.';
  @Input() set options(options: readonly UiOption[]) {
    this.items = options;
    this.syncLabel();
  }
  @Output() readonly valueChange = new EventEmitter<string>();
  protected readonly id = `combobox-${++nextFieldId}`;
  protected value = '';
  protected query = '';
  protected disabled = false;
  protected open = false;
  protected active = -1;
  private items: readonly UiOption[] = [];
  private searching = false;
  private onChange = (_value: string) => {};
  private onTouched = () => {};

  constructor(private readonly host: ElementRef<HTMLElement>) {}

  protected get results(): readonly UiOption[] {
    if (!this.searching) return this.items;
    const query = this.query.trim().toLocaleLowerCase();
    return this.items.filter((option) => option.label.toLocaleLowerCase().includes(query));
  }

  writeValue(value: string | null): void {
    this.value = value ?? '';
    this.syncLabel();
  }

  registerOnChange(change: (value: string) => void): void { this.onChange = change; }
  registerOnTouched(touched: () => void): void { this.onTouched = touched; }
  setDisabledState(disabled: boolean): void {
    this.disabled = disabled;
    if (disabled) this.close();
  }

  protected filter(event: Event): void {
    this.query = (event.target as HTMLInputElement).value;
    this.searching = true;
    this.open = true;
    this.active = this.results.findIndex((item) => !item.disabled);
  }

  protected select(option: UiOption | undefined): void {
    if (!option || option.disabled || this.disabled) return;
    this.value = option.value;
    this.onChange(option.value);
    this.valueChange.emit(option.value);
    this.close();
  }

  protected toggle(): void {
    this.host.nativeElement.querySelector('input')?.focus();
    if (this.open) this.close();
    else this.show();
  }

  protected onBlur(event: FocusEvent): void {
    if (!this.host.nativeElement.contains(event.relatedTarget as Node | null)) {
      this.close();
      this.onTouched();
    }
  }

  protected onKey(event: KeyboardEvent): void {
    if (event.key === 'Escape' && this.open) {
      event.preventDefault();
      event.stopPropagation();
      this.close();
    } else if (event.key === 'Enter' && this.open) {
      event.preventDefault();
      this.select(this.results[this.active]);
    } else if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
      event.preventDefault();
      if (!this.open) this.show();
      else this.move(event.key === 'ArrowDown' ? 1 : -1);
    }
  }

  private move(step: number): void {
    const enabled = this.results.map((option, index) => option.disabled ? -1 : index).filter((index) => index >= 0);
    if (!enabled.length) return;
    const current = enabled.indexOf(this.active);
    this.active = enabled[(current + step + enabled.length) % enabled.length];
    const id = this.id + '-option-' + this.active;
    this.host.nativeElement.ownerDocument.getElementById(id)?.scrollIntoView({ block: 'nearest' });
  }

  private show(): void {
    this.open = true;
    this.searching = false;
    this.active = this.results.findIndex((item) => item.value === this.value && !item.disabled);
    if (this.active < 0) this.active = this.results.findIndex((item) => !item.disabled);
  }

  private close(): void {
    this.open = false;
    this.searching = false;
    this.active = -1;
    this.syncLabel();
  }

  private syncLabel(): void {
    if (!this.searching) this.query = this.items.find((item) => item.value === this.value)?.label ?? '';
  }
}

@Directive({
  selector: 'button[uiToggle]',
  standalone: true,
  host: {
    class: 'ui-button', '[attr.aria-pressed]': 'pressed',
    '[attr.data-variant]': 'pressed ? "secondary" : "ghost"',
    '(click)': 'toggle()',
  },
})
export class UiToggle {
  @Input() pressed = false;
  @Output() readonly pressedChange = new EventEmitter<boolean>();

  toggle(): void {
    this.pressed = !this.pressed;
    this.pressedChange.emit(this.pressed);
  }
}

@Directive({
  selector: 'input[uiInputOtp]',
  standalone: true,
  providers: [{ provide: NG_VALUE_ACCESSOR, multi: true, useExisting: forwardRef(() => UiInputOtp) }],
  host: {
    class: 'ui-input ui-input-otp',
    inputmode: 'numeric',
    autocomplete: 'one-time-code',
    '[attr.maxlength]': 'size',
    '[style.max-width.ch]': 'size * 2.5 + 3',
    '(input)': 'sanitize()',
    '(paste)': 'paste($event)',
    '(blur)': 'onTouched()',
  },
})
export class UiInputOtp implements ControlValueAccessor {
  @Input() length = 6;
  protected onTouched = () => {};
  private onChange = (_value: string) => {};

  constructor(private readonly host: ElementRef<HTMLInputElement>) {}

  protected get size(): number { return Math.max(1, Math.min(Math.trunc(this.length) || 6, 12)); }

  writeValue(value: string | null): void { this.host.nativeElement.value = this.digits(value ?? ''); }
  registerOnChange(change: (value: string) => void): void { this.onChange = change; }
  registerOnTouched(touched: () => void): void { this.onTouched = touched; }
  setDisabledState(disabled: boolean): void { this.host.nativeElement.disabled = disabled; }

  protected sanitize(): void {
    const input = this.host.nativeElement;
    const clean = this.digits(input.value);
    if (input.value !== clean) {
      const caret = this.digits(input.value.slice(0, input.selectionStart ?? input.value.length)).length;
      input.value = clean;
      input.setSelectionRange(caret, caret);
    }
    this.onChange(clean);
  }

  protected paste(event: ClipboardEvent): void {
    if (!event.clipboardData) return;
    event.preventDefault();
    const input = this.host.nativeElement;
    const start = input.selectionStart ?? input.value.length;
    const end = input.selectionEnd ?? start;
    const pasted = this.digits(event.clipboardData.getData('text'));
    input.value = this.digits(input.value.slice(0, start) + pasted + input.value.slice(end));
    const caret = Math.min(start + pasted.length, input.value.length);
    input.setSelectionRange(caret, caret);
    this.onChange(input.value);
  }

  private digits(value: string): string { return value.normalize('NFKC').replace(/[^0-9]/g, '').slice(0, this.size); }
}

@Component({
  selector: 'ui-calendar',
  standalone: true,
  imports: [MatDatepickerModule, MatNativeDateModule],
  providers: dateProviders,
  host: { class: 'ui-calendar block w-full max-w-xs rounded-surface border border-border bg-popover p-2' },
  template: `<mat-calendar [selected]="range ? selection : value" [minDate]="min" [maxDate]="max" (selectedChange)="select($event)"></mat-calendar>`,
})
export class UiCalendar {
  @Input() value: Date | null = null;
  @Input() range = false;
  @Input() selection: DateRange<Date> | null = null;
  @Input() min: Date | null = null;
  @Input() max: Date | null = null;
  @Output() readonly valueChange = new EventEmitter<Date | null>();
  @Output() readonly selectionChange = new EventEmitter<DateRange<Date>>();

  constructor(private readonly dates: DateAdapter<Date>) {}

  protected select(day: Date | null): void {
    if (!this.range) {
      this.valueChange.emit(day);
      return;
    }
    if (!day) return;
    const start = this.selection?.start;
    this.selection = !start || this.selection?.end ? new DateRange(day, null)
      : this.dates.compareDate(day, start) < 0 ? new DateRange(day, start) : new DateRange(start, day);
    this.selectionChange.emit(this.selection);
  }
}

@Component({
  selector: 'ui-date-picker',
  standalone: true,
  imports: [MatDatepickerModule, MatNativeDateModule, MatFormFieldModule, MatInputModule],
  providers: [...dateProviders, { provide: NG_VALUE_ACCESSOR, multi: true, useExisting: forwardRef(() => UiDatePicker) }],
  template: `
    <mat-form-field appearance="outline" class="ui-material-field">
      <mat-label>{{ label }}</mat-label>
      <input matInput readonly [matDatepicker]="picker" [value]="value" [min]="min" [max]="max" [disabled]="disabled"
        (dateChange)="onDateChange($event.value)" (blur)="onTouched()">
      <mat-datepicker-toggle matIconSuffix [for]="picker"></mat-datepicker-toggle>
      <mat-datepicker #picker panelClass="ui-calendar-panel"></mat-datepicker>
    </mat-form-field>
  `,
})
export class UiDatePicker implements ControlValueAccessor {
  @Input() label = 'Fecha';
  @Input() min: Date | null = null;
  @Input() max: Date | null = null;
  protected value: Date | null = null;
  protected disabled = false;
  protected onTouched = () => {};
  private onChange = (_date: Date | null) => {};

  writeValue(date: Date | null): void { this.value = date; }
  registerOnChange(change: (date: Date | null) => void): void { this.onChange = change; }
  registerOnTouched(touched: () => void): void { this.onTouched = touched; }
  setDisabledState(disabled: boolean): void { this.disabled = disabled; }

  protected onDateChange(date: Date | null): void {
    this.value = date;
    this.onChange(date);
    this.onTouched();
  }
}

export interface UiDateInterval { start: Date | null; end: Date | null; }

@Component({
  selector: 'ui-date-range-picker',
  standalone: true,
  imports: [MatDatepickerModule, MatNativeDateModule, MatFormFieldModule, ReactiveFormsModule],
  providers: [...dateProviders, { provide: NG_VALUE_ACCESSOR, multi: true, useExisting: forwardRef(() => UiDateRangePicker) }],
  template: `
    <mat-form-field appearance="outline" class="ui-material-field">
      <mat-label>{{ label }}</mat-label>
      <mat-date-range-input [formGroup]="dates" [rangePicker]="picker" [min]="min" [max]="max">
        <input matStartDate formControlName="start" readonly aria-label="Fecha inicial" (blur)="onTouched()">
        <input matEndDate formControlName="end" readonly aria-label="Fecha final" (blur)="onTouched()">
      </mat-date-range-input>
      <mat-datepicker-toggle matIconSuffix [for]="picker"></mat-datepicker-toggle>
      <mat-date-range-picker #picker panelClass="ui-calendar-panel" (closed)="onTouched()"></mat-date-range-picker>
    </mat-form-field>
  `,
})
export class UiDateRangePicker implements ControlValueAccessor {
  @Input() label = 'Rango de fechas';
  @Input() min: Date | null = null;
  @Input() max: Date | null = null;
  @Output() readonly valueChange = new EventEmitter<UiDateInterval>();
  protected readonly dates = new FormGroup({
    start: new FormControl<Date | null>(null),
    end: new FormControl<Date | null>(null),
  });
  protected onTouched = () => {};
  private onChange = (_interval: UiDateInterval) => {};

  constructor(destroy: DestroyRef) {
    this.dates.valueChanges.pipe(takeUntilDestroyed(destroy)).subscribe(() => {
      const interval = this.dates.getRawValue();
      this.onChange(interval);
      this.valueChange.emit(interval);
    });
  }

  writeValue(interval: UiDateInterval | null): void {
    this.dates.setValue(interval ?? { start: null, end: null }, { emitEvent: false });
  }
  registerOnChange(change: (interval: UiDateInterval) => void): void { this.onChange = change; }
  registerOnTouched(touched: () => void): void { this.onTouched = touched; }
  setDisabledState(disabled: boolean): void {
    if (disabled) this.dates.disable({ emitEvent: false });
    else this.dates.enable({ emitEvent: false });
  }
}

export type UiSliderValue = number | readonly [number, number];

@Component({
  selector: 'ui-slider',
  standalone: true,
  imports: [CommonModule, MatSliderModule],
  providers: [{ provide: NG_VALUE_ACCESSOR, multi: true, useExisting: forwardRef(() => UiSlider) }],
  template: `
    <label class="ui-label block">{{ label }}</label>
    <mat-slider *ngIf="range; else single" class="ui-range-slider" [min]="min" [max]="max" [step]="step"
      [discrete]="discrete" [showTickMarks]="ticks" [disabled]="disabled">
      <input matSliderStartThumb [attr.aria-label]="label + ', mínimo'" [value]="start"
        (valueChange)="update([$event, end])" (blur)="onTouched()">
      <input matSliderEndThumb [attr.aria-label]="label + ', máximo'" [value]="end"
        (valueChange)="update([start, $event])" (blur)="onTouched()">
    </mat-slider>
    <ng-template #single>
      <mat-slider class="ui-range-slider" [min]="min" [max]="max" [step]="step"
        [discrete]="discrete" [showTickMarks]="ticks" [disabled]="disabled">
        <input matSliderThumb [attr.aria-label]="label" [value]="start" (valueChange)="update($event)" (blur)="onTouched()">
      </mat-slider>
    </ng-template>
  `,
})
export class UiSlider implements ControlValueAccessor {
  @Input({ required: true }) label!: string;
  @Input() min = 0;
  @Input() max = 100;
  @Input() step = 1;
  @Input() discrete = false;
  @Input() ticks = false;
  @Input() range = false;
  @Input() disabled = false;
  @Input() value: UiSliderValue | null = null;
  @Output() readonly valueChange = new EventEmitter<UiSliderValue>();
  protected onTouched = () => {};
  private onChange = (_value: UiSliderValue) => {};

  protected get start(): number { return this.clamp(typeof this.value === 'number' ? this.value : this.value?.[0] ?? this.min); }
  protected get end(): number {
    return Math.max(this.start, this.clamp(typeof this.value === 'number' ? this.max : this.value?.[1] ?? this.max));
  }
  writeValue(value: UiSliderValue | null): void { this.value = value; }
  registerOnChange(change: (value: UiSliderValue) => void): void { this.onChange = change; }
  registerOnTouched(touched: () => void): void { this.onTouched = touched; }
  setDisabledState(disabled: boolean): void { this.disabled = disabled; }

  protected update(value: UiSliderValue): void {
    this.value = value;
    this.onChange(value);
    this.valueChange.emit(value);
  }

  private clamp(value: number): number { return Math.max(this.min, Math.min(this.max, value)); }
}

@Component({
  selector: 'ui-select',
  standalone: true,
  imports: [CommonModule, MatSelectModule, MatFormFieldModule],
  providers: [{ provide: NG_VALUE_ACCESSOR, multi: true, useExisting: forwardRef(() => UiSelect) }],
  template: `
    <mat-form-field appearance="outline" class="ui-material-field">
      <mat-label>{{ label }}</mat-label>
      <mat-select [value]="value" [disabled]="disabled" panelClass="ui-select-panel"
        (selectionChange)="select($event.value)" (closed)="onTouched()">
        <mat-option *ngFor="let option of options" [value]="option.value" [disabled]="option.disabled">{{ option.label }}</mat-option>
      </mat-select>
    </mat-form-field>
  `,
})
export class UiSelect implements ControlValueAccessor {
  @Input({ required: true }) label!: string;
  @Input() options: readonly UiOption[] = [];
  @Output() readonly valueChange = new EventEmitter<string>();
  protected value: string | null = null;
  protected disabled = false;
  protected onTouched = () => {};
  private onChange = (_value: string) => {};

  writeValue(value: string | null): void { this.value = value; }
  registerOnChange(change: (value: string) => void): void { this.onChange = change; }
  registerOnTouched(touched: () => void): void { this.onTouched = touched; }
  setDisabledState(disabled: boolean): void { this.disabled = disabled; }

  protected select(value: string): void {
    this.value = value;
    this.onChange(value);
    this.valueChange.emit(value);
  }
}
