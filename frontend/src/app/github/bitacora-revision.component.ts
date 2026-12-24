import { CommonModule } from '@angular/common';
import { Component, DestroyRef, Input, OnChanges, SimpleChanges } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Download, ExternalLink, LucideAngularModule } from 'lucide-angular';
import { Subscription } from 'rxjs';
import { UiButton } from '../ui/primitives';
import { Actividad, Proyecto, ProyectosApi, errorProyecto } from './proyectos.api';

@Component({
  selector: 'app-bitacora-revision',
  standalone: true,
  imports: [CommonModule, LucideAngularModule, UiButton],
  templateUrl: './bitacora-revision.component.html',
})
export class BitacoraRevisionComponent implements OnChanges {
  @Input({ required: true }) proyecto!: Proyecto;
  @Input({ required: true }) registro!: Actividad;
  @Input() resumen = false;
  protected readonly descarga = Download;
  protected readonly externo = ExternalLink;
  protected texto?: string;
  protected error = '';
  protected cargando = false;
  private solicitud?: Subscription;

  constructor(private api: ProyectosApi, private destroy: DestroyRef) {}

  protected get guardada(): boolean {
    return this.registro.tipo === 'servidor' && !!(this.registro.bitacoraDisponible || this.registro.aviso);
  }

  protected get rutaDescarga(): string {
    return this.api.rutaBitacora(this.proyecto.id, this.registro.id) + '?descargar=true';
  }

  protected get rutaWorkflow(): string {
    return 'https://github.com/' + this.proyecto.nombreRepositorio + '/actions/runs/' + this.registro.run;
  }

  ngOnChanges(cambios: SimpleChanges): void {
    const anterior = cambios['registro']?.previousValue as Actividad | undefined;
    if (anterior?.id === this.registro.id && anterior.bitacoraDisponible === this.registro.bitacoraDisponible
      && anterior.aviso === this.registro.aviso && anterior.estado === this.registro.estado
      && anterior.progreso?.contacto === this.registro.progreso?.contacto) return;
    this.cargar(anterior?.id === this.registro.id);
  }

  protected cargar(conservar = false): void {
    this.solicitud?.unsubscribe();
    if (!conservar) this.texto = undefined;
    this.error = '';
    this.cargando = this.guardada && !this.texto;
    if (!this.guardada) return;
    this.solicitud = this.api.bitacora(this.proyecto.id, this.registro.id).pipe(takeUntilDestroyed(this.destroy)).subscribe({
      next: texto => {
        this.texto = this.resumen ? texto.replace(/\x1b\[[0-9;]*m/g, '').split(/[\r\n]+/)
          .filter(linea => linea.trim()).slice(-3).map(linea => linea.slice(0, 240)).join('\n') : texto;
        this.cargando = false;
      },
      error: e => {
        this.error = errorProyecto(e, 'No se pudo cargar la bitácora.');
        this.cargando = false;
      },
    });
  }
}
