import { CommonModule } from '@angular/common';
import { CdkMenuModule } from '@angular/cdk/menu';
import { Component, ElementRef, EventEmitter, forwardRef, Input, Output, QueryList, ViewChildren } from '@angular/core';
import { ControlValueAccessor, NG_VALUE_ACCESSOR } from '@angular/forms';
import { RouterModule } from '@angular/router';
import { UiOption } from './forms';

let nextCommandId = 0;

export interface UiCommandItem extends UiOption {
  keywords?: readonly string[];
  shortcut?: string;
}

export interface UiCommandGroup {
  label: string;
  items: readonly UiCommandItem[];
}

@Component({
  selector: 'ui-command',
  standalone: true,
  imports: [CommonModule],
  host: { class: 'ui-command' },
  template: `
    <label class="sr-only" [for]="id">{{ label }}</label>
    <input [id]="id" class="ui-input" [placeholder]="placeholder" type="search" role="combobox"
      cdkFocusInitial autocomplete="off" aria-autocomplete="list" aria-expanded="true"
      [attr.aria-controls]="id + '-list'" [attr.aria-activedescendant]="active ? optionId(active) : null"
      [value]="query" (input)="search($event)" (keydown)="onKey($event)">
    <div [id]="id + '-list'" role="listbox" [attr.aria-label]="label" class="max-h-56 overflow-auto">
      <div *ngFor="let group of filteredGroups; index as i" role="group" [attr.aria-labelledby]="id + '-group-' + i"
        [class.border-t]="i > 0" class="border-border py-1.5">
        <p [id]="id + '-group-' + i" class="px-2.5 py-1 text-xs font-semibold text-muted-foreground">{{ group.label }}</p>
        <div *ngFor="let item of group.items" role="option" class="ui-menu-item cursor-default aria-disabled:opacity-50"
          [id]="optionId(item)" [attr.aria-disabled]="item.disabled ? true : null" [attr.aria-selected]="item === active"
          [class.bg-accent]="item === active" (pointerenter)="activate(item)" (mousedown)="$event.preventDefault()" (click)="choose(item)">
          <span class="flex-1">{{ item.label }}</span><kbd class="ui-kbd" *ngIf="item.shortcut">{{ item.shortcut }}</kbd>
        </div>
      </div>
    </div>
    <p *ngIf="!filteredGroups.length" class="px-2.5 py-2 text-sm text-muted-foreground" role="status">{{ emptyText }}</p>
  `,
})
export class UiCommand {
  @Input() label = 'Buscar una acción';
  @Input() placeholder = 'Escribe un comando…';
  @Input() emptyText = 'No hay acciones que coincidan.';
  @Input() set groups(groups: readonly UiCommandGroup[]) {
    this.source = groups;
    this.filter();
  }
  @Output() readonly commandSelected = new EventEmitter<UiCommandItem>();
  protected readonly id = `ui-command-${++nextCommandId}`;
  protected query = '';
  protected active?: UiCommandItem;
  protected filteredGroups: readonly UiCommandGroup[] = [];
  private enabled: UiCommandItem[] = [];
  private source: readonly UiCommandGroup[] = [];
  private readonly itemIds = new WeakMap<UiCommandItem, string>();
  private nextItemId = 0;

  constructor(private readonly host: ElementRef<HTMLElement>) {}

  protected optionId(item: UiCommandItem): string {
    let optionId = this.itemIds.get(item);
    if (!optionId) {
      optionId = `${this.id}-option-${++this.nextItemId}`;
      this.itemIds.set(item, optionId);
    }
    return optionId;
  }

  protected search(event: Event): void {
    this.query = (event.target as HTMLInputElement).value;
    this.filter();
  }

  protected activate(item: UiCommandItem): void {
    if (!item.disabled) this.active = item;
  }

  protected choose(item?: UiCommandItem): void {
    if (item && !item.disabled) this.commandSelected.emit(item);
  }

  protected onKey(event: KeyboardEvent): void {
    if (event.key === 'Enter' && this.active) {
      event.preventDefault();
      this.choose(this.active);
      return;
    }
    if (!this.enabled.length || (event.key !== 'ArrowUp' && event.key !== 'ArrowDown')) return;
    event.preventDefault();
    const index = this.active ? this.enabled.indexOf(this.active) : -1;
    const step = event.key === 'ArrowDown' ? 1 : -1;
    const next = index < 0 ? (step > 0 ? 0 : this.enabled.length - 1)
      : (index + step + this.enabled.length) % this.enabled.length;
    this.active = this.enabled[next];
    this.host.nativeElement.ownerDocument.getElementById(this.optionId(this.active))?.scrollIntoView({ block: 'nearest' });
  }

  private filter(): void {
    const terms = this.normalize(this.query.trim()).split(/\s+/).filter(Boolean);
    this.filteredGroups = this.source.map((group) => ({
      ...group,
      items: group.items.filter((item) => {
        const text = this.normalize([item.label, item.value, group.label, ...(item.keywords ?? [])].join(' '));
        return terms.every((term) => text.includes(term));
      }),
    })).filter((group) => group.items.length);
    this.enabled = this.filteredGroups.flatMap((group) => group.items.filter((item) => !item.disabled));
    this.active = this.enabled[0];
  }

  private normalize(value: string): string {
    return value.toLocaleLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '');
  }
}

@Component({
  selector: 'ui-toggle-group',
  standalone: true,
  imports: [CommonModule],
  providers: [{ provide: NG_VALUE_ACCESSOR, multi: true, useExisting: forwardRef(() => UiToggleGroup) }],
  template: `
    <div role="group" [attr.aria-label]="label" [attr.aria-disabled]="disabled ? true : null"
      class="inline-flex flex-wrap gap-1" [class.flex-col]="orientation === 'vertical'"
      [class.ui-button-group]="connected" [class.gap-0]="connected" (keydown)="onKey($event)">
      <button #item type="button" *ngFor="let option of options; index as i"
        class="ui-button" data-size="sm" [attr.data-variant]="pressed(option) ? 'secondary' : variant"
        [disabled]="disabled || option.disabled" [attr.aria-pressed]="pressed(option)"
        [attr.tabindex]="i === tabStop ? 0 : -1" (focus)="focused = i"
        (blur)="onTouched()" (click)="toggle(option)">{{ option.label }}</button>
    </div>
  `,
})
export class UiToggleGroup implements ControlValueAccessor {
  @Input({ required: true }) label!: string;
  @Input() options: readonly UiOption[] = [];
  @Input() multiple = false;
  @Input() connected = false;
  @Input() orientation: 'horizontal' | 'vertical' = 'horizontal';
  @Input() variant: 'ghost' | 'outline' = 'outline';
  @Input() value: readonly string[] = [];
  @Input() disabled = false;
  @Output() readonly valueChange = new EventEmitter<readonly string[]>();
  @ViewChildren('item') private buttons!: QueryList<ElementRef<HTMLButtonElement>>;
  protected focused = -1;
  protected onTouched = () => {};
  private onChange = (_value: readonly string[]) => {};

  protected get tabStop(): number {
    if (this.options[this.focused] && !this.options[this.focused].disabled) return this.focused;
    const pressed = this.options.findIndex((option) => !option.disabled && this.pressed(option));
    return pressed >= 0 ? pressed : this.options.findIndex((option) => !option.disabled);
  }

  writeValue(value: readonly string[] | null): void { this.value = value ?? []; }
  registerOnChange(change: (value: readonly string[]) => void): void { this.onChange = change; }
  registerOnTouched(touched: () => void): void { this.onTouched = touched; }
  setDisabledState(disabled: boolean): void { this.disabled = disabled; }

  protected pressed(option: UiOption): boolean { return this.value.includes(option.value); }

  protected toggle(option: UiOption): void {
    if (this.disabled || option.disabled) return;
    this.value = this.pressed(option)
      ? this.value.filter((value) => value !== option.value)
      : this.multiple ? [...this.value, option.value] : [option.value];
    this.onChange(this.value);
    this.valueChange.emit(this.value);
  }

  protected onKey(event: KeyboardEvent): void {
    const enabled = this.options.map((option, index) => option.disabled ? -1 : index).filter((index) => index >= 0);
    if (this.disabled || !enabled.length) return;
    let next: number;
    if (event.key === 'Home') next = enabled[0];
    else if (event.key === 'End') next = enabled[enabled.length - 1];
    else {
      const vertical = this.orientation === 'vertical';
      const rtl = !vertical && getComputedStyle(event.currentTarget as HTMLElement).direction === 'rtl';
      const forward = vertical ? 'ArrowDown' : rtl ? 'ArrowLeft' : 'ArrowRight';
      const backward = vertical ? 'ArrowUp' : rtl ? 'ArrowRight' : 'ArrowLeft';
      if (event.key !== forward && event.key !== backward) return;
      const current = enabled.indexOf(this.tabStop);
      next = enabled[(current + (event.key === forward ? 1 : -1) + enabled.length) % enabled.length];
    }
    event.preventDefault();
    this.buttons.get(next)?.nativeElement.focus();
  }
}

export interface UiNavigationLink {
  label: string;
  route: string;
  description?: string;
}
export interface UiNavigationGroup {
  label: string;
  links: readonly UiNavigationLink[];
}

@Component({
  selector: 'ui-navigation-menu',
  standalone: true,
  imports: [CommonModule, RouterModule, CdkMenuModule],
  template: `
    <nav [attr.aria-label]="label">
      <ul class="ui-navigation-menu">
        <li *ngFor="let item of items">
          <ng-container *ngIf="isGroup(item); else direct">
            <button type="button" class="ui-button" data-size="sm" data-variant="ghost" [cdkMenuTriggerFor]="submenu">
              {{ item.label }}<svg aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.75"><path d="m6 9 6 6 6-6"/></svg>
            </button>
            <ng-template #submenu>
              <div class="ui-menu min-w-48" cdkMenu>
                <a *ngFor="let link of item.links" class="ui-menu-item grid gap-1" cdkMenuItem
                  [routerLink]="link.route" routerLinkActive="bg-accent" ariaCurrentWhenActive="page"
                  [routerLinkActiveOptions]="{ exact: true }">
                  <strong>{{ link.label }}</strong><span *ngIf="link.description" class="text-xs text-muted-foreground">{{ link.description }}</span>
                </a>
              </div>
            </ng-template>
          </ng-container>
          <ng-template #direct>
            <a *ngIf="isLink(item)" class="ui-button" data-size="sm" data-variant="ghost" [routerLink]="item.route"
              routerLinkActive="bg-accent" ariaCurrentWhenActive="page" [routerLinkActiveOptions]="{ exact: true }">{{ item.label }}</a>
          </ng-template>
        </li>
      </ul>
    </nav>
  `,
})
export class UiNavigationMenu {
  @Input() label = 'Navegación';
  @Input() items: readonly (UiNavigationLink | UiNavigationGroup)[] = [];

  protected isGroup(item: UiNavigationLink | UiNavigationGroup): item is UiNavigationGroup { return 'links' in item; }
  protected isLink(item: UiNavigationLink | UiNavigationGroup): item is UiNavigationLink { return 'route' in item; }
}
