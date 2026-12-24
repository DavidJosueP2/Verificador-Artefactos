import { CommonModule } from '@angular/common';
import { Component } from '@angular/core';
import { catchError, of } from 'rxjs';
import { ProyectosApi } from '../github/proyectos.api';
import { UiBadge } from '../ui/primitives';
import { SesionService } from './sesion.service';

@Component({
  standalone: true,
  imports: [CommonModule, UiBadge],
  template: `
    <section class="mx-auto max-w-3xl px-4 py-8 sm:px-8 sm:py-10" aria-labelledby="titulo-perfil">
      <h1 id="titulo-perfil" class="mb-5 font-serif text-3xl font-medium tracking-tight">Mi perfil</h1>
      <ng-container *ngIf="sesion.estado()?.usuario as usuario">
        <div class="grid gap-5 rounded-xl bg-card p-5 sm:p-6">
          <div><h2 class="text-sm font-semibold">Cuenta del verificador</h2><p class="mt-1 break-words text-sm text-muted-foreground">{{ usuario }}</p></div>
          <div>
            <h2 class="mb-2 text-sm font-semibold">GitHub</h2>
            <ng-container *ngIf="conexion | async as github; else consultando">
              <span uiBadge variant="secondary">{{ github.usuario || (github.vinculada ? 'Vinculada' : 'Sin vincular') }}</span>
            </ng-container>
            <ng-template #consultando><p class="text-sm text-muted-foreground">{{ errorGitHub ? 'No se pudo consultar la conexión con GitHub.' : 'Consultando GitHub…' }}</p></ng-template>
          </div>
        </div>
      </ng-container>
    </section>
  `,
})
export class PerfilComponent {
  protected errorGitHub = false;
  protected readonly conexion = this.api.conexion().pipe(catchError(() => {
    this.errorGitHub = true;
    return of(null);
  }));

  constructor(protected sesion: SesionService, private api: ProyectosApi) {}
}
