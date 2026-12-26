import { CommonModule } from '@angular/common';
import { Component, DestroyRef, OnInit, inject } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { EMPTY, catchError, exhaustMap, finalize, timer } from 'rxjs';
import { UiBadge, UiButton } from '../ui/primitives';
import { Catalogo, Entorno, estadosEntorno, nombreEntorno } from './entornos';
import { ProyectosApi, autorizarGithub, errorProyecto } from './proyectos.api';

@Component({
  standalone: true,
  imports: [CommonModule, RouterLink, UiButton, UiBadge],
  templateUrl: './catalogo-entornos.component.html',
})
export class CatalogoEntornosComponent implements OnInit {
  private readonly api = inject(ProyectosApi);
  private readonly fin = inject(DestroyRef);
  protected readonly estados = estadosEntorno;
  protected readonly nombre = nombreEntorno;
  protected readonly autorizar = autorizarGithub('/entornos');
  protected readonly filtros = ['Todos', 'Activos', 'Solo Node', 'Java 17', 'Java 21'];
  protected filtro = 'Todos';
  protected catalogo?: Catalogo;
  protected error = '';
  protected errorCarga = '';
  protected enviando = '';
  protected reconectar = false;

  ngOnInit(): void {
    timer(0,5000).pipe(
      exhaustMap(() => this.api.entornos().pipe(catchError(e => {
        this.errorCarga = errorProyecto(e,'No se pudo actualizar el catálogo.');
        return EMPTY;
      }))), takeUntilDestroyed(this.fin)
    ).subscribe(c => { this.catalogo = {...c, entornos: c.entornos.filter(e => !e.jdk || !e.nodo)}; this.errorCarga = ''; });
  }

  protected get visibles(): Entorno[] {
    return (this.catalogo?.entornos ?? []).filter(e => this.filtro === 'Todos' ||
      (this.filtro === 'Activos' && e.activo) || (this.filtro === 'Solo Node' && !e.jdk) ||
      this.filtro === 'Java ' + e.jdk);
  }

  protected identificar(_:number, e: Entorno): string { return e.id; }

  protected gestionar(e: Entorno, accion:'preparar'|'pausar'): void {
    this.enviando = e.id;
    this.error = '';
    this.api.gestionarEntorno(e.id,accion).pipe(takeUntilDestroyed(this.fin),
      finalize(() => this.enviando = '')).subscribe({
      next: () => {
        e.activo = accion === 'preparar';
        if (e.activo) e.estado = 'PENDIENTE';
      },
      error: err => {
        this.error = errorProyecto(err,'No se pudo modificar el entorno.');
        this.reconectar = err.status === 401;
      },
    });
  }
}
