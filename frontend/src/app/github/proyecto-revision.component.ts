import { CommonModule } from '@angular/common';
import { Component, DestroyRef, OnInit } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink, RouterLinkActive } from '@angular/router';
import { ChevronLeft, ExternalLink, GitPullRequest, LucideAngularModule } from 'lucide-angular';
import { catchError, distinctUntilChanged, EMPTY, exhaustMap, map, Subscription, switchMap, takeWhile, throwError, timer } from 'rxjs';
import { UiBadge, UiButton } from '../ui/primitives';
import { UiAvatar } from '../ui/media';
import { ReporteRevisionComponent } from '../verificaciones/reporte-revision.component';
import { DetalleControlComponent } from '../verificaciones/detalle-control.component';
import { ProgresoConstruccionComponent } from './progreso-construccion.component';
import { BitacoraRevisionComponent } from './bitacora-revision.component';
import { Actividad, ProyectosApi, PullRequestGithub, errorProyecto, estadoActividad, origenActividad, proyectoActivo, urlRepositorio } from './proyectos.api';

@Component({
  standalone: true,
  imports: [CommonModule, RouterLink, RouterLinkActive, UiBadge, UiButton, UiAvatar, LucideAngularModule,
    ReporteRevisionComponent, DetalleControlComponent, BitacoraRevisionComponent, ProgresoConstruccionComponent],
  templateUrl: './proyecto-revision.component.html',
})
export class ProyectoRevisionComponent implements OnInit {
  protected readonly proyecto = proyectoActivo(this.ruta.snapshot).proyecto;
  protected readonly vista: 'resultado' | 'evidencias' | 'control' | 'bitacora' | 'sbom' = this.ruta.snapshot.data['vista'];
  protected readonly estado = estadoActividad;
  protected readonly origen = origenActividad;
  protected readonly pullRequest = GitPullRequest;
  protected readonly externo = ExternalLink;
  protected readonly volver = ChevronLeft;
  protected registro?: Actividad;
  protected datosPr?: PullRequestGithub;
  protected datosPrNoDisponibles = false;
  protected rutaRevision: string[] = [];
  protected error = '';
  private consultaPr?: Subscription;
  private prConsultado?: number;

  constructor(private api: ProyectosApi, private ruta: ActivatedRoute, private destroy: DestroyRef) {}

  protected get control(): string { return this.ruta.snapshot.paramMap.get('controlId') ?? ''; }

  protected get enlacePr(): string | null {
    const repo = this.datosPr?.repositorio ?? this.proyecto?.nombreRepositorio;
    const numero = this.registro?.pr;
    if (!repo || !numero) return null;
    return urlRepositorio(repo) + '/pull/' + numero;
  }

  ngOnInit(): void {
    const proyectoId = this.proyecto?.id;
    if (!proyectoId) return;
    this.ruta.paramMap.pipe(
      map(params => params.get('revisionId') ?? ''),
      distinctUntilChanged(),
      switchMap(id => {
        this.consultaPr?.unsubscribe();
        this.prConsultado = undefined;
        this.datosPr = undefined;
        this.datosPrNoDisponibles = false;
        this.registro = undefined;
        this.rutaRevision = ['/proyectos', proyectoId, 'revisiones', id];
        this.error = '';
        return timer(0, 1500).pipe(
          exhaustMap(() => this.api.revision(proyectoId, id).pipe(
            catchError(e => {
              if (e.status !== 0 && e.status < 500) return throwError(() => e);
              this.error = 'Se perdió la conexión con el servidor. Reintentando…';
              return EMPTY;
            }),
          )),
          takeWhile(r => !['COMPLETADA', 'TERMINADA', 'FALLIDA'].includes(r.estado), true),
          catchError(e => {
            this.error = errorProyecto(e, 'No se pudo consultar la revisión.');
            return EMPTY;
          }),
        );
      }),
      takeUntilDestroyed(this.destroy),
    ).subscribe(registro => {
      this.error = '';
      this.registro = registro;
      this.consultarPr(registro);
    });
  }

  private consultarPr(registro: Actividad): void {
    const numero = registro.pr;
    if (numero === this.prConsultado) return;
    this.consultaPr?.unsubscribe();
    this.prConsultado = numero;
    this.datosPr = undefined;
    this.datosPrNoDisponibles = false;
    if (!numero || !this.proyecto) return;

    this.consultaPr = this.api.pullRequest(this.proyecto.id, registro.id).pipe(
      takeUntilDestroyed(this.destroy),
    ).subscribe({
      next: datos => {
        if (datos?.numero === numero) this.datosPr = datos;
        else this.datosPrNoDisponibles = true;
      },
      error: () => this.datosPrNoDisponibles = true,
    });
  }
}
