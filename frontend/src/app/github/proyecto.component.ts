import { CommonModule } from '@angular/common';
import { Component } from '@angular/core';
import { ActivatedRoute, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { map } from 'rxjs';
import { ExternalLink, Github, LucideAngularModule } from 'lucide-angular';
import { UiBadge, UiButton } from '../ui/primitives';
import { IconoProyectoComponent } from './icono-proyecto.component';
import { ProyectoCargado, avisoConexion, urlRepositorio } from './proyectos.api';

@Component({
  standalone: true,
  imports: [CommonModule, RouterLink, RouterLinkActive, RouterOutlet, UiBadge, UiButton, IconoProyectoComponent, LucideAngularModule],
  templateUrl: './proyecto.component.html',
})
export class ProyectoComponent {
  protected readonly github = Github;
  protected readonly externo = ExternalLink;
  protected readonly repositorio = urlRepositorio;
  protected readonly datos = this.ruta.data.pipe(map(data => data['proyecto'] as ProyectoCargado));
  protected readonly aviso = this.ruta.queryParamMap.pipe(map(params => avisoConexion(params.get('conexion'))));

  constructor(private ruta: ActivatedRoute, private router: Router) {}

  protected get enRevision(): boolean {
    return this.ruta.firstChild?.snapshot.paramMap.has('revisionId') ?? false;
  }

  protected get volver(): string { return this.router.url.split(/[?#]/, 1)[0]; }
}
