import { CommonModule } from '@angular/common';
import { Component, DestroyRef, OnInit } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { ChevronRight, GitBranch, GitCommitHorizontal, LucideAngularModule } from 'lucide-angular';
import { catchError, EMPTY, exhaustMap, finalize, timer } from 'rxjs';
import { UiBadge, UiButton } from '../ui/primitives';
import { VolverComponent } from '../ui/volver.component';
import { IconoProyectoComponent } from './icono-proyecto.component';
import { AutorPullRequestComponent } from './autor-pull-request.component';
import { DatosPullRequests } from './datos-pull-requests';
import { Actividad, Proyecto, ProyectosApi, autorizarGithub, errorProyecto, estadoActividad, origenActividad, proyectoActivo } from './proyectos.api';

@Component({
  standalone: true,
  imports: [CommonModule, RouterLink, LucideAngularModule, UiBadge, UiButton, IconoProyectoComponent, VolverComponent, AutorPullRequestComponent],
  providers: [DatosPullRequests],
  templateUrl: './proyecto-actividad.component.html',
})
export class ProyectoActividadComponent implements OnInit {
  protected readonly proyecto: Proyecto | undefined;
  protected readonly vista: 'resumen' | 'prs' | 'pr';
  protected registros?: Actividad[];
  protected prs: { numero: number; revisiones: Actividad[] }[] = [];
  protected error = '';
  protected lanzando = false;
  protected autorizacion: string | null = null;
  protected readonly estado = estadoActividad;
  protected readonly origen = origenActividad;
  protected readonly flechaIngreso = ChevronRight;
  protected readonly iconoRama = GitBranch;
  protected readonly iconoCommit = GitCommitHorizontal;

  protected enlaceCommit(proyecto: Proyecto, sha: string): string {
    return 'https://github.com/' + proyecto.nombreRepositorio + '/commit/' + encodeURIComponent(sha);
  }

  constructor(private api: ProyectosApi, protected ruta: ActivatedRoute, private router: Router,
              private destroy: DestroyRef, protected datosPulls: DatosPullRequests) {
    this.proyecto = proyectoActivo(ruta.snapshot).proyecto;
    this.vista = ruta.snapshot.data['vista'];
  }

  protected get numero(): number { return Number(this.ruta.snapshot.paramMap.get('numero')); }

  protected get revisionesPr(): Actividad[] {
    return this.prs.find(pr => pr.numero === this.numero)?.revisiones ?? [];
  }

  ngOnInit(): void {
    const id = this.proyecto?.id;
    if (!id) return;
    timer(0, 5000).pipe(
      exhaustMap(() => this.api.historial(id).pipe(catchError(e => {
        this.error = errorProyecto(e, 'No se pudo consultar la actividad.');
        return EMPTY;
      }))),
      takeUntilDestroyed(this.destroy),
    ).subscribe(registros => {
      this.error = '';
      this.registros = registros;
      const porNumero = new Map<number, Actividad[]>();
      for (const registro of registros) {
        if (!registro.pr) continue;
        const anteriores = porNumero.get(registro.pr) ?? [];
        anteriores.push(registro);
        porNumero.set(registro.pr, anteriores);
      }
      this.prs = Array.from(porNumero, ([numero, revisiones]) => ({ numero, revisiones }));
      const visibles = this.vista === 'resumen' ? registros.slice(0, 1)
        : this.vista === 'pr' ? this.revisionesPr : registros;
      this.datosPulls.actualizar(id, visibles);
    });
  }

  protected compilar(): void {
    const p = this.proyecto;
    if (!p || this.lanzando) return;
    this.autorizacion = null;
    this.lanzando = true;
    this.api.compilar(p.id).pipe(takeUntilDestroyed(this.destroy), finalize(() => this.lanzando = false)).subscribe({
      next: () => void this.router.navigate(['/proyectos', p.id, 'historial']),
      error: e => {
        if (e.status === 401) {
          this.autorizacion = autorizarGithub(this.router.url);
          return;
        }
        this.error = errorProyecto(e, 'No se pudo iniciar la compilación.');
      },
    });
  }
}
