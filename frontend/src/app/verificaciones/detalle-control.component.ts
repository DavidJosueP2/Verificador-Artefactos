import { CommonModule } from '@angular/common';
import { Clipboard } from '@angular/cdk/clipboard';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, Input, OnChanges, SimpleChanges } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { UiBadge, UiButton, UiInput } from '../ui/primitives';
import { VolverComponent } from '../ui/volver.component';
import { variantesControl } from './estado-revision';

interface Paso {
  id: string;
  estado: string;
  observado: string | null;
  codigo: string | null;
  evidencia: string | null;
}

interface Evaluacion {
  estado: string;
  detalle: string;
  version: string;
  fecha: string;
  duracionMs: number;
  tipoArtefacto: string;
  archivosInventariados: number | null;
  verificaciones: Paso[];
}

interface Ficha {
  id: string;
  nombre: string;
  version: string;
  dimension: string;
  descripcion: string;
  objetivo: string;
  justificacion: string;
  riesgo: string;
  obligatoriedad: string;
  objeto: string;
  aplicabilidad: string;
  precondiciones: string;
  momento: string;
  responsabilidades: string;
  dependencias: string;
  limitaciones: string;
  metodo: string;
  herramientas: string;
  entradas: { id: string; nombre: string; formato: string; fuente: string; requisito: string }[];
  parametros: string[];
  criterios: { estado: string; descripcion: string }[];
  salidas: string;
  reevaluacion: string;
  relacionados: { id: string; relacion: string }[];
  referencias: { nombre: string; url: string; uso: string }[];
  verificaciones: { id: string; nombre: string; esperado: string; remediacion: string; metodo?: string; disposiciones?: string[] }[];
}

interface Detalle {
  idRevision: string;
  archivo: string;
  nombresVisibles?: Record<string, string>;
  nombresDescarga?: Record<string, string>;
  bytes: number;
  estadoRevision: string;
  finalizacionRevision: string;
  perfil: string | null;
  sha256: string | null;
  especificacion: Ficha;
  resultado: { estado: string; detalle: string; disposiciones?: string[] } | null;
  evaluacion: Evaluacion | null;
  evidencias: Record<string, string>;
}

interface Inventario {
  pagina: number;
  tamano: number;
  total: number;
  archivos: { ruta: string; bytes: number; sha256: string }[];
}

const etiquetas: Record<string, string> = {
  ACREDITADO: 'Acreditado', REFUTADO: 'Refutado', ERROR: 'Error técnico',
  INDETERMINADO: 'Indeterminado', NO_APLICA: 'No aplica', ACREDITADA: 'Satisfecha',
  REFUTADA: 'Incumplida', INDETERMINADA: 'Indeterminada', NO_EJECUTADA: 'Sin ejecutar',
  COMPLETADA: 'Completada', FALLIDA: 'Fallida',
};

@Component({
  selector: 'app-detalle-control',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink, UiBadge, UiButton, UiInput, VolverComponent],
  templateUrl: './detalle-control.component.html',
})
export class DetalleControlComponent implements OnChanges {
  @Input({ required: true }) entrega!: string;
  @Input({ required: true }) control!: string;
  @Input({ required: true }) volver!: string[];
  protected readonly secciones = [
    { id: 'resultados', nombre: 'Resultados' }, { id: 'ficha', nombre: 'Ficha técnica' },
    { id: 'evidencias', nombre: 'Evidencias' }, { id: 'trazabilidad', nombre: 'Trazabilidad' },
  ];
  protected readonly etiquetas = etiquetas;
  protected readonly variantes = variantesControl;
  protected seccion = 'resultados';
  protected detalle?: Detalle;
  protected totales: { estado: string; cantidad: number }[] = [];
  protected inventario?: Inventario;
  protected buscar = '';
  protected copiado = '';
  protected error = '';
  protected errorInventario = '';
  protected cargandoInventario = false;
  private filtro = '';
  private consulta?: Subscription;
  private consultaInventario?: Subscription;

  constructor(private http: HttpClient, private ruta: ActivatedRoute,
              private destroy: DestroyRef, private clipboard: Clipboard) {
    ruta.queryParamMap.pipe(takeUntilDestroyed(destroy)).subscribe(parametros => {
      const id = parametros.get('seccion');
      this.seccion = this.secciones.find(s => s.id === id)?.id ?? 'resultados';
      if (this.seccion === 'evidencias' && !this.inventario && !this.cargandoInventario) this.pagina(1);
    });
  }

  ngOnChanges(cambios: SimpleChanges): void {
    if (cambios['entrega'] || cambios['control']) this.consultar();
  }

  protected get estado(): string {
    return this.detalle?.evaluacion?.estado ?? this.detalle?.resultado?.estado ?? '';
  }

  protected get justificacion(): string {
    return this.detalle?.evaluacion?.detalle ?? this.detalle?.resultado?.detalle ?? '';
  }

  protected descarga(archivo: string): string {
    return '/verificador-artefactos/api/verificaciones/' + encodeURIComponent(this.entrega) + '/evidencias/' + encodeURIComponent(archivo);
  }

  protected get evidenciaInventario(): boolean {
    return this.control === 'LOCAL-01' && !!this.detalle?.evidencias['inventario.json'];
  }

  protected get ejecucionProyecto(): string { return this.volver[this.volver.length - 1]; }

  private get api(): string {
    return '/verificador-artefactos/api/verificaciones/' + encodeURIComponent(this.entrega)
      + '/controles/' + encodeURIComponent(this.control);
  }

  protected consultar(): void {
    this.consulta?.unsubscribe();
    this.consultaInventario?.unsubscribe();
    this.detalle = undefined;
    this.inventario = undefined;
    this.cargandoInventario = false;
    this.buscar = this.filtro = this.error = this.errorInventario = this.copiado = '';
    this.consulta = this.http.get<Detalle>(this.api).pipe(takeUntilDestroyed(this.destroy)).subscribe({
      next: detalle => {
        this.detalle = detalle;
        const pasos = detalle.evaluacion?.verificaciones ?? [];
        this.totales = ['ACREDITADA', 'REFUTADA', 'INDETERMINADA', 'ERROR', 'NO_EJECUTADA', 'NO_APLICA']
          .map(estado => ({ estado, cantidad: pasos.filter(paso => paso.estado === estado).length }));
        if (this.seccion === 'evidencias') this.pagina(1);
      },
      error: (e: HttpErrorResponse) => {
        this.error = e.status === 404 ? 'El control no está disponible en esta revisión.' : 'No se pudo cargar el detalle del control.';
      },
    });
  }

  protected buscarArchivos(): void {
    this.filtro = this.buscar.trim();
    this.pagina(1);
  }

  protected pagina(pagina: number): void {
    if (!this.evidenciaInventario) return;
    this.consultaInventario?.unsubscribe();
    this.cargandoInventario = true;
    this.errorInventario = this.copiado = '';
    this.consultaInventario = this.http.get<Inventario>(this.api + '/inventario', {
      params: { pagina, tamano: 25, buscar: this.filtro },
    }).pipe(takeUntilDestroyed(this.destroy)).subscribe({
      next: inventario => { this.inventario = inventario; this.cargandoInventario = false; },
      error: () => {
        this.inventario = undefined;
        this.errorInventario = 'No se pudo consultar el inventario almacenado.';
        this.cargandoInventario = false;
      },
    });
  }

  protected definicion(paso: Paso) {
    return this.detalle?.especificacion.verificaciones.find(item => item.id === paso.id);
  }

  protected copiar(sha256: string): void {
    this.copiado = this.clipboard.copy(sha256) ? 'SHA-256 copiado.' : 'No se pudo copiar el SHA-256.';
  }
}
