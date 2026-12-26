import { DestroyRef, Injectable } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Subscription } from 'rxjs';
import { Actividad, ProyectosApi, PullRequestGithub } from './proyectos.api';

/** Mantiene los nombres de los PR mientras cambian las páginas y se actualizan las revisiones. */
@Injectable()
export class DatosPullRequests {
  private readonly datos = new Map<number, PullRequestGithub>();
  private proyecto?: string;
  private clave = '';
  private siguienteConsulta = 0;
  private consulta?: Subscription;

  constructor(private api: ProyectosApi, private destroy: DestroyRef) {}

  obtener(numero?: number): PullRequestGithub | undefined {
    return numero ? this.datos.get(numero) : undefined;
  }

  actualizar(proyecto: string, revisiones: readonly Actividad[]): void {
    if (this.proyecto !== proyecto) {
      this.consulta?.unsubscribe();
      this.proyecto = proyecto;
      this.datos.clear();
      this.clave = '';
      this.siguienteConsulta = 0;
    }
    const numeros = Array.from(new Set(revisiones.flatMap(r => r.pr ? [r.pr] : []))).sort((a, b) => a - b);
    const clave = numeros.join(',');
    if (clave === this.clave && Date.now() < this.siguienteConsulta) return;

    this.consulta?.unsubscribe();
    this.clave = clave;
    this.siguienteConsulta = Date.now() + 90_000;
    if (!numeros.length) return;
    this.consulta = this.api.datosPulls(proyecto, numeros).pipe(takeUntilDestroyed(this.destroy)).subscribe({
      next: datos => {
        for (const pr of datos) this.datos.set(pr.numero, pr);
        if (datos.length < numeros.length) this.siguienteConsulta = Date.now() + 30_000;
      },
      error: () => this.siguienteConsulta = Date.now() + 30_000,
    });
  }
}
