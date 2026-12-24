import { CommonModule } from '@angular/common';
import { Component, Input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Check, Clock3, LucideAngularModule, Terminal } from 'lucide-angular';
import { map, timer } from 'rxjs';
import { BitacoraRevisionComponent } from './bitacora-revision.component';
import type { Actividad, Proyecto } from './proyectos.api';

const etapas = [
  { nombre: 'Cola', titulo: 'Esperando un constructor' },
  { nombre: 'Fuente', titulo: 'Descargando el código de la revisión' },
  { nombre: 'Manifiestos', titulo: 'Analizando dependencias con Syft' },
  { nombre: 'Dependencias', titulo: 'Preparando y verificando dependencias' },
  { nombre: 'Compilación', titulo: 'Ejecutando el comando del proyecto' },
  { nombre: 'Entrega', titulo: 'Recuperando los archivos generados' },
  { nombre: 'Verificación', titulo: 'Verificando la entrega' },
];
const indices: Record<string, number> = {
  DESCARGA: 1, MANIFIESTOS: 2, PREPARACION: 3, COMPILACION: 4,
  SALIDAS: 5, EMPAQUETADO: 5, ENVIO: 5,
};

@Component({
  standalone: true,
  selector: 'app-progreso-construccion',
  imports: [CommonModule, RouterLink, LucideAngularModule, BitacoraRevisionComponent],
  templateUrl: './progreso-construccion.component.html',
})
export class ProgresoConstruccionComponent {
  @Input({ required: true }) proyecto!: Proyecto;
  @Input({ required: true }) registro!: Actividad;
  @Input({ required: true }) rutaRevision!: string[];
  @Input() enBitacora = false;

  protected readonly etapas = etapas;
  protected readonly check = Check;
  protected readonly reloj = Clock3;
  protected readonly terminal = Terminal;
  protected readonly ahora = timer(0, 1000).pipe(map(() => Date.now()));

  protected get indice(): number {
    if (this.registro.estado === 'EN_COLA') return 0;
    if (this.registro.estado === 'RECIBIENDO') return 5;
    return indices[this.registro.progreso?.etapa ?? ''] ?? -1;
  }

  protected get titulo(): string {
    if (this.registro.estado === 'RECIBIENDO') return 'Registrando la entrega y su procedencia';
    if (this.registro.progreso?.etapa === 'EMPAQUETADO') return 'Empaquetando las salidas';
    if (this.registro.progreso?.etapa === 'ENVIO') return 'Enviando el ZIP al verificador';
    return etapas[this.indice]?.titulo ?? 'Construcción en curso';
  }

  protected segundos(hora: number, fecha?: string): number {
    return fecha ? Math.max(0, Math.floor((hora - Date.parse(fecha)) / 1000)) : 0;
  }

  protected duracion(hora: number, fecha?: string): string {
    const segundos = this.segundos(hora, fecha);
    return Math.floor(segundos / 60) + ':' + String(segundos % 60).padStart(2, '0');
  }

  protected aviso(hora: number): string {
    const datos = this.registro.progreso;
    if (!datos || this.registro.estado === 'RECIBIENDO') return '';
    const contacto = datos.contacto ?? this.registro.fecha;
    if (this.segundos(hora, contacto) < 20) return '';
    if (this.indice === 0) return 'Sin señal reciente del constructor. Comprueba que el worker esté en ejecución.';
    return 'El constructor dejó de enviar actualizaciones. Se conserva la última etapa confirmada.';
  }
}
