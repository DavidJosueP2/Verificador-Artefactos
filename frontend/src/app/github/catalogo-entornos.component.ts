import { CommonModule } from '@angular/common';
import { Component, DestroyRef, OnInit, inject } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Activity, Coffee, Layers3 } from 'lucide-angular';
import { EMPTY, catchError, exhaustMap, finalize, timer } from 'rxjs';
import { UiBadge, UiButton } from '../ui/primitives';
import { UiClearFilters } from '../ui/clear-filters.component';
import { UiSelect } from '../ui/select.component';
import { Catalogo, Entorno, ecosistemaEntorno, estadosEntorno, iconoEcosistema, iconoEntorno, nombreEntorno } from './entornos';
import { ProyectosApi, autorizarGithub, errorProyecto } from './proyectos.api';

@Component({
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink, UiButton, UiBadge, UiSelect, UiClearFilters],
  templateUrl: './catalogo-entornos.component.html',
})
export class CatalogoEntornosComponent implements OnInit {
  private readonly api = inject(ProyectosApi);
  private readonly fin = inject(DestroyRef);
  protected readonly estados = estadosEntorno;
  protected readonly nombre = nombreEntorno;
  protected readonly autorizar = autorizarGithub('/entornos');
  protected readonly icono = iconoEntorno;
  protected readonly filtros = [
    { campo: 'ecosistema', etiqueta: 'Ecosistema', icono: Layers3, opciones: [
      {value: 'npm', label: 'npm', icono: iconoEcosistema('npm')},
      {value: 'maven', label: 'Maven', icono: iconoEcosistema('maven')},
      {value: 'gradle', label: 'Gradle', icono: iconoEcosistema('gradle')},
    ] },
    { campo: 'estado', etiqueta: 'Estado', icono: Activity, opciones: [
      {value: 'activo', label: 'Activo'}, {value: 'inactivo', label: 'Inactivo'},
    ] },
    { campo: 'java', etiqueta: 'Java', icono: Coffee, opciones: [
      {value: '17', label: 'Java 17'}, {value: '21', label: 'Java 21'},
    ] },
  ];
  protected seleccion: Record<string, string[] | null> = {};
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
    const {ecosistema, estado, java} = this.seleccion;
    return (this.catalogo?.entornos ?? []).filter(e =>
      (!ecosistema?.length || ecosistema.includes(ecosistemaEntorno(e))) &&
      (!estado?.length || estado.includes(e.activo ? 'activo' : 'inactivo')) &&
      (!java?.length || java.includes(String(e.jdk))));
  }

  protected identificar(_:number, e: Entorno): string { return e.id; }

  protected get filtrosActivos(): boolean {
    return Object.values(this.seleccion).some(valores => !!valores?.length);
  }

  protected limpiar(): void { this.seleccion = {}; }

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
