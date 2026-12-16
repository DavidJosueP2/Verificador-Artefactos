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
      <span class="whitespace-nowrap text-sm tabular-nums text-muted-foreground" aria-live="polite">
        {{ current }} de {{ pages }}
      </span>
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

  protected go(page: number): void {
    if (page >= 1 && page <= this.pages) this.pageChange.emit(page);
  }
}

type Cell = string | number | null;
export interface UiColumn {
  label: string;
  key: string;
  sortable?: boolean;
}

@Component({
  selector: 'ui-data-table',
  standalone: true,
  imports: [CommonModule, UiPagination],
  template: `
    <div class="ui-table-wrapper">
      <table class="ui-table" [attr.aria-label]="label">
        <thead><tr>
          <th *ngFor="let column of columns; trackBy: trackColumn" scope="col" [attr.aria-sort]="sortLabel(column)">
            <button *ngIf="column.sortable; else staticLabel" type="button"
              class="font-semibold underline-offset-4 hover:underline" (click)="sortBy(column.key)">{{ column.label }}</button>
            <ng-template #staticLabel>{{ column.label }}</ng-template>
          </th>
        </tr></thead>
        <tbody>
          <tr *ngFor="let row of visibleRows"><td *ngFor="let column of columns">{{ row[column.key] ?? '—' }}</td></tr>
          <tr *ngIf="!visibleRows.length"><td [attr.colspan]="columnSpan" class="text-muted-foreground">{{ emptyText }}</td></tr>
        </tbody>
      </table>
    </div>
    <ui-pagination *ngIf="totalPages > 1" class="mt-3 block" [page]="page" [total]="totalPages" (pageChange)="showPage($event)"></ui-pagination>
  `,
})
export class UiDataTable implements OnChanges {
  @Input({ required: true }) label!: string;
  @Input() columns: readonly UiColumn[] = [];
  @Input() rows: readonly Readonly<Record<string, Cell>>[] = [];
  @Input() pageSize = 10;
  @Input() emptyText = 'No hay registros.';
  protected visibleRows: readonly Readonly<Record<string, Cell>>[] = [];
  protected page = 1;
  private sortKey?: string;
  private direction = 1;
  private readonly collator = new Intl.Collator('es', { numeric: true, sensitivity: 'base' });

  protected get columnSpan(): number { return Math.max(this.columns.length, 1); }
  protected get totalPages(): number { return Math.max(Math.ceil(this.rows.length / this.limit), 1); }
  private get limit(): number { return Math.max(Math.trunc(this.pageSize) || 1, 1); }

  ngOnChanges(changes: SimpleChanges): void {
    if (changes['columns'] && !this.columns.some((column) => column.key === this.sortKey && column.sortable)) {
      this.sortKey = undefined;
    }
    this.showPage(Math.min(this.page, this.totalPages));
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

  protected showPage(page: number): void {
    const key = this.sortKey;
    const rows = key ? [...this.rows].sort((left, right) => {
      const a = left[key];
      const b = right[key];
      const order = typeof a === 'number' && typeof b === 'number'
        ? a - b : this.collator.compare(String(a ?? ''), String(b ?? ''));
      return this.direction * order;
    }) : this.rows;
    this.page = page;
    const start = (page - 1) * this.limit;
    this.visibleRows = rows.slice(start, start + this.limit);
  }
}
