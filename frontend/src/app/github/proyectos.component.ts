import { CommonModule } from '@angular/common';
import { Component, DestroyRef, OnInit } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { LucideAngularModule, Plus } from 'lucide-angular';
import { UiBadge, UiButton } from '../ui/primitives';
import { IconoProyectoComponent } from './icono-proyecto.component';
import { Proyecto, ProyectosApi, avisoConexion, errorProyecto } from './proyectos.api';

@Component({
  standalone: true,
  imports: [CommonModule, RouterLink, LucideAngularModule, UiBadge, UiButton, IconoProyectoComponent],
  templateUrl: './proyectos.component.html',
})
export class ProyectosComponent implements OnInit {
  protected readonly agregar = Plus;
  protected proyectos?: Proyecto[];
  protected error = '';
  protected aviso = '';

  constructor(private api: ProyectosApi, private ruta: ActivatedRoute, private destroy: DestroyRef) {}

  ngOnInit(): void {
    this.aviso = avisoConexion(this.ruta.snapshot.queryParamMap.get('conexion'));
    this.cargar();
  }

  protected cargar(): void {
    this.error = '';
    this.api.listar().pipe(takeUntilDestroyed(this.destroy)).subscribe({
      next: proyectos => this.proyectos = proyectos,
      error: error => this.error = errorProyecto(error, 'No se pudo cargar el listado de proyectos.'),
    });
  }
}
