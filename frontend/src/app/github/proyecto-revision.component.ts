import { CommonModule } from '@angular/common';
import { Component, DestroyRef, OnInit } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink, RouterLinkActive } from '@angular/router';
import { catchError, distinctUntilChanged, EMPTY, exhaustMap, map, switchMap, takeWhile, timer } from 'rxjs';
import { UiBadge, UiButton } from '../ui/primitives';
import { VolverComponent } from '../ui/volver.component';
import { ReporteRevisionComponent } from '../verificaciones/reporte-revision.component';
import { DetalleControlComponent } from '../verificaciones/detalle-control.component';
import { BitacoraRevisionComponent } from './bitacora-revision.component';
import { Actividad, ProyectosApi, errorProyecto, estadoActividad, origenActividad, proyectoActivo } from './proyectos.api';

@Component({
  standalone: true,
  imports: [CommonModule, RouterLink, RouterLinkActive, UiBadge, UiButton, VolverComponent,
    ReporteRevisionComponent, DetalleControlComponent, BitacoraRevisionComponent],
  templateUrl: './proyecto-revision.component.html',
})
export class ProyectoRevisionComponent implements OnInit {
  protected readonly proyecto = proyectoActivo(this.ruta.snapshot).proyecto;
  protected readonly vista: 'resultado' | 'evidencias' | 'control' | 'bitacora' = this.ruta.snapshot.data['vista'];
  protected readonly estado = estadoActividad;
  protected readonly origen = origenActividad;
  protected registro?: Actividad;
  protected error = '';

  constructor(private api: ProyectosApi, private ruta: ActivatedRoute, private destroy: DestroyRef) {}

  protected get control(): string { return this.ruta.snapshot.paramMap.get('controlId') ?? ''; }

  protected get rutaRevision(): string[] {
    return ['/proyectos', this.proyecto?.id ?? '', 'revisiones', this.registro?.id ?? ''];
  }

  protected get fuenteZip(): string | null {
    const repo = this.proyecto?.nombreRepositorio ?? '';
    const commit = this.registro?.commit ?? '';
    if (this.registro?.commitDeCheck || !/^[0-9a-f]{40}$/i.test(commit) || !/^[\w.-]+\/[\w.-]+$/.test(repo)) {
      return null;
    }
    return 'https://github.com/' + repo + '/archive/' + commit + '.zip';
  }

  ngOnInit(): void {
    const proyectoId = this.proyecto?.id;
    if (!proyectoId) return;
    this.ruta.paramMap.pipe(
      map(params => params.get('revisionId') ?? ''),
      distinctUntilChanged(),
      switchMap(id => {
        this.registro = undefined;
        this.error = '';
        return timer(0, 3500).pipe(
          exhaustMap(() => this.api.revision(proyectoId, id)),
          takeWhile(r => !['COMPLETADA', 'TERMINADA', 'FALLIDA'].includes(r.estado), true),
          catchError(e => {
            this.error = errorProyecto(e, 'No se pudo consultar la revisión.');
            return EMPTY;
          }),
        );
      }),
      takeUntilDestroyed(this.destroy),
    ).subscribe(registro => this.registro = registro);
  }
}
