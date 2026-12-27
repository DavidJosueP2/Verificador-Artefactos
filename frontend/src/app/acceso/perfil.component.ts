import { CommonModule } from '@angular/common';
import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ChevronRight, ExternalLink, Github, LucideAngularModule, UserRound } from 'lucide-angular';
import { catchError, map, of, shareReplay } from 'rxjs';
import { autorizarGithub, ProyectosApi } from '../github/proyectos.api';
import { UiBadge, UiButton } from '../ui/primitives';
import { SesionService } from './sesion.service';
import { ClaveFirmaComponent } from './clave-firma.component';

@Component({
  standalone: true,
  imports: [CommonModule, RouterLink, UiBadge, UiButton, LucideAngularModule, ClaveFirmaComponent],
  template: `
    <section class="mx-auto grid max-w-3xl gap-7 px-4 py-8 sm:px-8 sm:py-10" aria-labelledby="titulo-perfil">
      <h1 id="titulo-perfil" class="font-serif text-3xl font-medium tracking-tight">Mi perfil</h1>
      <ng-container *ngIf="sesion.estado()?.usuario as usuario">
        <div class="divide-y divide-border rounded-xl bg-card px-5 sm:px-6 text-sm">
          <div class="flex items-center gap-3 py-5">
            <div class="flex size-12 items-center justify-center rounded-full bg-secondary"><lucide-icon [img]="persona" [size]="23" aria-hidden="true"></lucide-icon></div>
            <div class="min-w-0"><p class="break-words text-lg font-semibold">{{ usuario }}</p><p class="text-muted-foreground">Cuenta de Consta Origen</p></div>
          </div>
          <div class="flex flex-wrap items-center gap-3 py-5">
            <div class="flex size-12 items-center justify-center rounded-lg bg-secondary"><lucide-icon [img]="githubIcono" [size]="23" aria-hidden="true"></lucide-icon></div>
            <div class="min-w-0 flex-1"><h2 class="font-semibold">GitHub</h2>
              <ng-container *ngIf="conexion | async as github; else consultando">
                <a *ngIf="github.usuario" class="inline-flex items-center gap-1 text-muted-foreground hover:underline" [href]="'https://github.com/'+github.usuario" target="_blank" rel="noopener noreferrer">{{ github.usuario }} <lucide-icon [img]="externo" [size]="13" aria-hidden="true"></lucide-icon></a>
                <p *ngIf="!github.usuario" class="text-muted-foreground">{{ github.vinculada ? 'Cuenta vinculada' : 'Sin vincular' }}</p>
              </ng-container>
              <ng-template #consultando><p class="text-muted-foreground">{{ errorGitHub ? 'No se pudo consultar la conexión.' : 'Consultando GitHub…' }}</p></ng-template>
            </div>
            <ng-container *ngIf="conexion | async as github">
              <span *ngIf="github.usuario" uiBadge variant="success">Conectado</span>
              <a *ngIf="!github.usuario && github.habilitado" uiButton variant="secondary" size="sm" [href]="autorizar">{{ github.vinculada ? 'Reconectar' : 'Vincular' }}</a>
            </ng-container>
          </div>
        </div>
        <ng-container *ngIf="conexion | async as github">
          <app-clave-firma *ngIf="github.vinculada"></app-clave-firma>
          <section *ngIf="github.vinculada && (proyectos | async) as lista" class="grid gap-4" aria-labelledby="titulo-autorizaciones">
            <h2 id="titulo-autorizaciones" class="font-serif text-xl font-medium">Autorizaciones de proyectos</h2>
            <div *ngIf="lista.length" class="divide-y divide-border rounded-xl bg-card px-5 sm:px-6">
              <a *ngFor="let proyecto of lista" [routerLink]="['/proyectos',proyecto.id,'autorizacion']" class="flex items-center justify-between gap-3 py-4 text-sm hover:text-muted-foreground">
                <div class="min-w-0"><p class="truncate font-semibold">{{ proyecto.nombre }}</p><p class="truncate text-muted-foreground">{{ proyecto.nombreRepositorio }}</p></div>
                <lucide-icon [img]="flecha" [size]="16" aria-hidden="true"></lucide-icon>
              </a>
            </div>
            <p *ngIf="!lista.length" class="text-sm text-muted-foreground">Todavía no tienes proyectos con compilación propia.</p>
          </section>
        </ng-container>
      </ng-container>
    </section>
  `,
})
export class PerfilComponent {
  protected readonly persona=UserRound;
  protected readonly githubIcono=Github;
  protected readonly externo=ExternalLink;
  protected readonly flecha=ChevronRight;
  protected readonly autorizar=autorizarGithub('/perfil');
  protected errorGitHub = false;
  protected readonly conexion = this.api.conexion().pipe(catchError(() => {
    this.errorGitHub = true;
    return of(null);
  }), shareReplay(1));
  protected readonly proyectos=this.api.listar().pipe(map(lista=>lista.filter(p=>!!p.comando)),catchError(()=>of([])));

  constructor(protected sesion: SesionService, private api: ProyectosApi) {}
}
