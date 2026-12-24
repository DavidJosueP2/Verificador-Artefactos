import { CommonModule } from '@angular/common';
import { Component, Input, OnChanges } from '@angular/core';
import { FolderGit2, LucideAngularModule } from 'lucide-angular';
import { githubApi } from './proyectos.api';

@Component({
  selector: 'app-icono-proyecto',
  standalone: true,
  imports: [CommonModule, LucideAngularModule],
  host: { class: 'inline-flex shrink-0', 'aria-hidden': 'true' },
  template: `
    <span class="inline-flex items-center justify-center overflow-hidden rounded-lg bg-secondary text-muted-foreground"
      [ngClass]="tamano === 'grande' ? 'size-12' : 'size-9'">
      <img *ngIf="imagen; else carpeta" [src]="imagen" alt="" decoding="async" loading="lazy"
        referrerpolicy="no-referrer" class="size-full object-contain" (error)="usarRespaldo()">
      <ng-template #carpeta><lucide-icon [img]="icono" [size]="tamano === 'grande' ? 22 : 17"></lucide-icon></ng-template>
    </span>
  `,
})
export class IconoProyectoComponent implements OnChanges {
  @Input({ required: true }) id!: string;
  @Input() ruta: string | null | undefined;
  @Input() tamano: 'normal' | 'grande' = 'normal';

  protected imagen: string | null = null;
  protected readonly icono = FolderGit2;

  ngOnChanges(): void {
    const consulta = this.ruta ? '?ruta=' + encodeURIComponent(this.ruta) : '';
    this.imagen = githubApi + '/proyectos/' + encodeURIComponent(this.id) + '/icono' + consulta;
  }

  protected usarRespaldo(): void {
    this.imagen = null;
  }
}
