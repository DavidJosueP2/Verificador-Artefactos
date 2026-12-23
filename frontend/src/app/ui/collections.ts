import { CommonModule } from '@angular/common';
import { Component, EventEmitter, Input, OnChanges, Output, SimpleChanges } from '@angular/core';

@Component({
  selector: 'ui-pagination',
  standalone: true,
  imports: [CommonModule],
  template: `
    <nav class="ui-pagination" [attr.aria-label]="label">
      <button type="button" class="ui-button" data-variant="outline" data-size="sm"
        [disabled]="current <= 1" (click)="go(current - 1)">Anterior</button>
      <ng-container *ngFor="let item of visible">
        <button *ngIf="isPage(item); else gap" type="button" class="ui-button" data-size="sm"
          [attr.data-variant]="item === current ? 'outline' : 'ghost'"
          [attr.aria-label]="'Página ' + item" [attr.aria-current]="item === current ? 'page' : null" (click)="go(item)">{{ item }}</button>
        <ng-template #gap><span aria-hidden="true" class="px-1 text-muted-foreground">…</span></ng-template>
      </ng-container>
      <span class="sr-only" aria-live="polite">Página {{ current }} de {{ pages }}</span>
      <button type="button" class="ui-button" data-variant="outline" data-size="sm"
        [disabled]="current >= pages" (click)="go(current + 1)">Siguiente</button>
    </nav>
  `,
})
export class UiPagination {
  @Input() label = 'Paginación';
  @Input() page = 1;
  @Input() total = 1;
  @Output() readonly pageChange = new EventEmitter<number>();

  protected get pages(): number { return Math.max(1, Math.trunc(this.total) || 1); }
  protected get current(): number { return Math.min(this.pages, Math.max(1, Math.trunc(this.page) || 1)); }
  protected get visible(): (number | 'gap-before' | 'gap-after')[] {
    if (this.pages <= 7) return Array.from({ length: this.pages }, (_, index) => index + 1);
    if (this.current <= 4) return [1, 2, 3, 4, 5, 'gap-after', this.pages];
    if (this.current >= this.pages - 3) {
      return [1, 'gap-before', this.pages - 4, this.pages - 3, this.pages - 2, this.pages - 1, this.pages];
    }
    return [1, 'gap-before', this.current - 1, this.current, this.current + 1, 'gap-after', this.pages];
  }

  protected isPage(item: number | string): item is number { return typeof item === 'number'; }

  protected go(page: number): void {
    if (page >= 1 && page <= this.pages) this.pageChange.emit(page);
  }
}

type Cell = string | number | null;
export type UiTableRow = Readonly<Record<string, Cell | readonly Cell[]>>;
export interface UiColumn {
  label: string;
  key: string;
  sortable?: boolean;
}

export interface UiColumnFilter {
  key: string;
  value: Cell | readonly Cell[];
}

export function filterTableRows<T extends UiTableRow>(
  rows: readonly T[], columns: readonly UiColumn[], filters: readonly UiColumnFilter[], search: string,
): readonly T[] {
  const normalize = (value: string) => value.toLocaleLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '');
  const term = normalize(search.trim());
  if (!term && !filters.length) return rows;
  return rows.filter(row => {
    const matches = filters.every(filter => {
      const value = row[filter.key];
      const options = Array.isArray(filter.value) ? filter.value : [filter.value];
      return options.some((option: Cell) => {
        if (!Array.isArray(value)) return value === option;
        return option === null ? value.length === 0 : value.includes(option);
      });
    });
    return matches && (!term || columns.some(column => normalize(String(row[column.key] ?? '')).includes(term)));
  });
}

@Component({
  selector: 'ui-data-table',
  standalone: true,
  imports: [CommonModule, UiPagination],
  template: `
    <div class="flex flex-wrap items-end gap-x-3">
      <label *ngIf="filterable" class="ui-field mb-3 w-full max-w-xs">
        <span class="ui-label">Filtrar {{ label.toLocaleLowerCase() }}</span>
        <input type="search" class="ui-input" [value]="filter" (input)="applyFilter($event)">
      </label>
      <ng-content select="[uiTableFilter]"></ng-content>
    </div>
    <div class="ui-table-wrapper">
      <table class="ui-table" [attr.aria-label]="label">
        <thead><tr>
          <th *ngIf="selectable" scope="col">
            <input type="checkbox" class="ui-checkbox" aria-label="Seleccionar esta página" [checked]="allVisibleSelected"
              [indeterminate]="someVisibleSelected && !allVisibleSelected" [disabled]="!visibleRows.length"
              (change)="togglePage()">
          </th>
          <th *ngFor="let column of columns; trackBy: trackColumn" scope="col" [attr.aria-sort]="sortLabel(column)">
            <button *ngIf="column.sortable; else staticLabel" type="button"
              class="font-semibold underline-offset-4 hover:underline" (click)="sortBy(column.key)">{{ column.label }}</button>
            <ng-template #staticLabel>{{ column.label }}</ng-template>
          </th>
        </tr></thead>
        <tbody>
          <tr *ngFor="let row of visibleRows" [class.bg-muted]="selection.has(row)">
            <td *ngIf="selectable"><input type="checkbox" class="ui-checkbox" [checked]="selection.has(row)"
              [attr.aria-label]="'Seleccionar ' + rowLabel(row)" (change)="toggleRow(row)"></td>
            <td *ngFor="let column of columns">
              <button *ngIf="column.key === actionColumn; else value" type="button" aria-haspopup="dialog"
                class="rounded text-start font-semibold underline-offset-4 hover:underline focus-visible:underline"
                (click)="rowActivate.emit(row)">{{ row[column.key] ?? '—' }}</button>
              <ng-template #value>{{ row[column.key] ?? '—' }}</ng-template>
            </td>
          </tr>
          <tr *ngIf="!visibleRows.length"><td [attr.colspan]="columnSpan" class="text-muted-foreground">{{ emptyText }}</td></tr>
        </tbody>
      </table>
    </div>
    <p *ngIf="selectable" class="mt-2 text-sm text-muted-foreground" aria-live="polite">
      {{ selection.size }} {{ selection.size === 1 ? 'seleccionado' : 'seleccionados' }}
    </p>
    <ui-pagination *ngIf="totalPages > 1" class="mt-3 block" [page]="page" [total]="totalPages" (pageChange)="showPage($event)"></ui-pagination>
  `,
})
export class UiDataTable implements OnChanges {
  @Input({ required: true }) label!: string;
  @Input() columns: readonly UiColumn[] = [];
  @Input() rows: readonly UiTableRow[] = [];
  @Input() pageSize = 10;
  @Input() emptyText = 'No hay registros.';
  @Input() filterable = false;
  @Input() search?: string;
  @Input() columnFilters: readonly UiColumnFilter[] = [];
  @Input() selectable = false;
  @Input() actionColumn?: string;
  @Output() readonly selectionChange = new EventEmitter<readonly UiTableRow[]>();
  @Output() readonly rowActivate = new EventEmitter<UiTableRow>();
  protected visibleRows: readonly UiTableRow[] = [];
  protected filter = '';
  protected readonly selection = new Set<UiTableRow>();
  protected page = 1;
  private filteredRows: readonly UiTableRow[] = [];
  private sortKey?: string;
  private direction = 1;
  private readonly collator = new Intl.Collator('es', { numeric: true, sensitivity: 'base' });

  protected get columnSpan(): number { return Math.max(this.columns.length + Number(this.selectable), 1); }
  protected get totalPages(): number { return Math.max(Math.ceil(this.filteredRows.length / this.limit), 1); }
  protected get allVisibleSelected(): boolean { return this.visibleRows.length > 0 && this.visibleRows.every((row) => this.selection.has(row)); }
  protected get someVisibleSelected(): boolean { return this.visibleRows.some((row) => this.selection.has(row)); }
  private get limit(): number { return Math.max(Math.trunc(this.pageSize) || 1, 1); }

  ngOnChanges(changes: SimpleChanges): void {
    if (changes['columns'] && !this.columns.some((column) => column.key === this.sortKey && column.sortable)) {
      this.sortKey = undefined;
    }
    if (changes['rows']) {
      const valid = new Set(this.rows);
      const before = this.selection.size;
      this.selection.forEach((row) => { if (!valid.has(row)) this.selection.delete(row); });
      if (before !== this.selection.size) this.selectionChange.emit([...this.selection]);
    }
    this.refreshFilter();
    this.showPage(changes['columnFilters'] || changes['search'] ? 1 : Math.min(this.page, this.totalPages));
  }

  protected trackColumn(_: number, column: UiColumn): string { return column.key; }

  protected sortLabel(column: UiColumn): 'ascending' | 'descending' | null {
    if (column.key !== this.sortKey) return null;
    return this.direction === 1 ? 'ascending' : 'descending';
  }

  protected sortBy(key: string): void {
    this.direction = this.sortKey === key ? -this.direction : 1;
    this.sortKey = key;
    this.showPage(1);
  }

  protected applyFilter(event: Event): void {
    this.filter = (event.target as HTMLInputElement).value;
    this.refreshFilter();
    this.showPage(1);
  }

  protected rowLabel(row: UiTableRow): string {
    const firstColumn = this.columns[0];
    return String(firstColumn ? row[firstColumn.key] ?? 'fila' : 'fila');
  }

  protected toggleRow(row: UiTableRow): void {
    if (!this.selection.delete(row)) this.selection.add(row);
    this.selectionChange.emit([...this.selection]);
  }

  protected togglePage(): void {
    const remove = this.allVisibleSelected;
    this.visibleRows.forEach((row) => remove ? this.selection.delete(row) : this.selection.add(row));
    this.selectionChange.emit([...this.selection]);
  }

  protected showPage(page: number): void {
    const key = this.sortKey;
    const rows = key ? [...this.filteredRows].sort((left, right) => {
      const a = left[key];
      const b = right[key];
      const order = typeof a === 'number' && typeof b === 'number'
        ? a - b : this.collator.compare(String(a ?? ''), String(b ?? ''));
      return this.direction * order;
    }) : this.filteredRows;
    this.page = page;
    const start = (page - 1) * this.limit;
    this.visibleRows = rows.slice(start, start + this.limit);
  }

  private refreshFilter(): void {
    this.filteredRows = filterTableRows(this.rows, this.columns, this.columnFilters, this.search ?? (this.filterable ? this.filter : ''));
  }
}
