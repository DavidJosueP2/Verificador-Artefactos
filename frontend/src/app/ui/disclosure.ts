import { CommonModule, DOCUMENT } from '@angular/common';
import { AfterContentInit, Component, ContentChildren, Directive, ElementRef, EventEmitter, Inject, Input, OnDestroy, Output, QueryList, TemplateRef, ViewChildren } from '@angular/core';
import { Subscription } from 'rxjs';

let nextTabsId = 0;

@Directive({ selector: 'ng-template[uiTab]', standalone: true })
export class UiTab {
  @Input({ required: true }) uiTab!: string;
  @Input() disabled = false;

  constructor(readonly template: TemplateRef<unknown>) {}
}

@Component({
  selector: 'ui-tabs',
  standalone: true,
  imports: [CommonModule],
  template: `
    <div class="ui-tabs-list" role="tablist" [attr.aria-label]="label" (keydown)="onKey($event)">
      <button *ngFor="let tab of tabs; let index = index" #trigger type="button" role="tab"
        [id]="id + '-tab-' + index" [disabled]="tab.disabled" [attr.aria-selected]="index === selected"
        [attr.aria-controls]="id + '-panel-' + index" [attr.tabindex]="index === selected ? 0 : -1"
        (click)="select(index)">{{ tab.uiTab }}</button>
    </div>
    <section *ngFor="let tab of tabs; let index = index" role="tabpanel" tabindex="0" class="ui-tabs-panel"
      [hidden]="index !== selected" [id]="id + '-panel-' + index" [attr.aria-labelledby]="id + '-tab-' + index">
      <ng-container *ngIf="visited.has(tab)" [ngTemplateOutlet]="tab.template"></ng-container>
    </section>
  `,
})
export class UiTabs implements AfterContentInit, OnDestroy {
  @Input() label = 'Pestañas';
  @Input() selected = 0;
  @Output() readonly selectedChange = new EventEmitter<number>();
  @ContentChildren(UiTab) protected tabs!: QueryList<UiTab>;
  @ViewChildren('trigger') private buttons!: QueryList<ElementRef<HTMLButtonElement>>;
  protected readonly id = `ui-tabs-${++nextTabsId}`;
  protected readonly visited = new Set<UiTab>();
  private changes?: Subscription;

  ngAfterContentInit(): void {
    this.ensureSelection();
    this.changes = this.tabs.changes.subscribe(() => this.ensureSelection());
  }

  ngOnDestroy(): void {
    this.changes?.unsubscribe();
  }

  select(index: number): void {
    const tab = this.tabs.get(index);
    if (!tab || tab.disabled) return;
    this.selected = index;
    this.visited.add(tab);
    this.selectedChange.emit(index);
  }

  protected onKey(event: KeyboardEvent): void {
    const enabled = this.tabs.map((tab, index) => tab.disabled ? -1 : index).filter((index) => index >= 0);
    if (!enabled.length) return;
    const current = enabled.indexOf(this.selected);
    const rtl = getComputedStyle(event.currentTarget as HTMLElement).direction === 'rtl';
    let index: number;
    switch (event.key) {
      case 'Home': index = enabled[0]; break;
      case 'End': index = enabled[enabled.length - 1]; break;
      case 'ArrowLeft':
      case 'ArrowRight': {
        const step = (event.key === 'ArrowRight') !== rtl ? 1 : -1;
        index = enabled[(current + step + enabled.length) % enabled.length];
        break;
      }
      default: return;
    }
    event.preventDefault();
    this.select(index);
    this.buttons.get(index)?.nativeElement.focus();
  }

  private ensureSelection(): void {
    const tabs = this.tabs.toArray();
    this.visited.forEach((tab) => { if (!tabs.includes(tab)) this.visited.delete(tab); });
    if (!tabs[this.selected] || tabs[this.selected].disabled) this.selected = tabs.findIndex((tab) => !tab.disabled);
    if (this.selected >= 0) this.visited.add(tabs[this.selected]);
  }
}

@Directive({
  selector: '[uiAccordion]',
  standalone: true,
  host: { class: 'ui-accordion' },
})
export class UiAccordion {
  @Input() multiple = false;
  private readonly listener = (event: Event) => this.onToggle(event);

  constructor(private readonly host: ElementRef<HTMLElement>) {
    this.host.nativeElement.addEventListener('toggle', this.listener, true);
  }

  ngOnDestroy(): void {
    this.host.nativeElement.removeEventListener('toggle', this.listener, true);
  }

  onToggle(event: Event): void {
    const details = event.target;
    if (this.multiple || !(details instanceof HTMLDetailsElement) || !details.open
      || details.closest('[uiAccordion]') !== this.host.nativeElement) return;

    this.host.nativeElement.querySelectorAll<HTMLDetailsElement>('details[open]').forEach((item) => {
      if (details !== item && item.closest('[uiAccordion]') === this.host.nativeElement) item.open = false;
    });
  }
}

@Directive({
  selector: '[uiDirection]',
  standalone: true,
  host: { '[attr.dir]': 'uiDirection' },
})
export class UiDirection {
  @Input() uiDirection: 'ltr' | 'rtl' | 'auto' = 'ltr';
}

@Component({
  selector: 'ui-theme-toggle',
  standalone: true,
  imports: [CommonModule],
  template: `<button type="button" class="ui-button" data-variant="outline" data-size="icon"
    [attr.aria-label]="label" [title]="label" (click)="toggle()">
    <svg *ngIf="!dark" aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round"><path d="M20.985 12.486a9 9 0 1 1-9.471-9.471 7 7 0 0 0 9.471 9.471"/></svg>
    <svg *ngIf="dark" aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round"><circle cx="12" cy="12" r="4"/><path d="M12 2v2m0 16v2M2 12h2m16 0h2M5 5l1.4 1.4m11.2 11.2L19 19M5 19l1.4-1.4M17.6 6.4 19 5"/></svg>
  </button>`,
})
export class UiThemeToggle {
  protected dark: boolean;

  constructor(@Inject(DOCUMENT) private readonly document: Document) {
    this.dark = this.document.documentElement.classList.contains('dark');
  }

  protected get label(): string { return this.dark ? 'Activar tema claro' : 'Activar tema oscuro'; }

  protected toggle(): void {
    this.dark = !this.dark;
    this.document.documentElement.classList.toggle('dark', this.dark);
    try { this.document.defaultView?.localStorage.setItem('ui-theme', this.dark ? 'dark' : 'light'); }
    catch { /* La preferencia sigue activa en esta página. */ }
  }
}
