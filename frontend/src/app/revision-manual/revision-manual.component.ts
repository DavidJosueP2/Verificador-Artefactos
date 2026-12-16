import { Clipboard } from '@angular/cdk/clipboard';
import { CommonModule } from '@angular/common';
import { HttpErrorResponse, HttpEventType } from '@angular/common/http';
import { Component, DestroyRef, ElementRef, OnInit, ViewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { LucideAngularModule } from 'lucide-angular';
import { distinctUntilChanged, exhaustMap, finalize, map, Subscription, takeWhile, timer } from 'rxjs';
import { UiProgress } from '../ui/media';
import { UiBadge, UiButton } from '../ui/primitives';
import { EstadoRevision, Revision, RevisionService } from './revision.service';

type EstadoPaso = 'pendiente' | 'activo' | 'hecho' | 'error';

const etapas: readonly EstadoRevision[] = ['EN_COLA', 'VALIDANDO_WAR', 'CALCULANDO_HUELLA'];
const etiquetas: Record<EstadoRevision, string> = {
  EN_COLA: 'En cola',
  VALIDANDO_WAR: 'Validando WAR',
  CALCULANDO_HUELLA: 'Calculando SHA-256',
  PREPARADA: 'WAR preparado',
  FALLIDA: 'Fallida',
};
const etiquetasPaso: Record<EstadoPaso, string> = {
  pendiente: 'Pendiente',
  activo: 'En curso',
  hecho: 'Completado',
  error: 'Fallido',
};

@Component({
  selector: 'app-revision-manual',
  standalone: true,
  imports: [CommonModule, UiBadge, UiButton, UiProgress, LucideAngularModule],
  templateUrl: './revision-manual.component.html',
})
export class RevisionManualComponent implements OnInit {
  @ViewChild('seleccionar', { read: ElementRef }) private seleccionar?: ElementRef<HTMLButtonElement>;
  protected archivo: File | null = null;
  protected revision: Revision | null = null;
  protected maximoBytes: number | null = null;
  protected errorCarga = '';
  protected errorConsulta = '';
  protected mensajeCopia = '';
  protected cargando = false;
  protected arrastrando = false;
  protected consultando = false;
  protected porcentaje: number | null = null;
  protected idActual: string | null = null;
  private seguimiento?: Subscription;
  private readonly formatoNumero = new Intl.NumberFormat('es-EC', { maximumFractionDigits: 1 });

  constructor(
    private readonly api: RevisionService,
    private readonly route: ActivatedRoute,
    private readonly router: Router,
    private readonly clipboard: Clipboard,
    private readonly destroy: DestroyRef,
  ) {}

  ngOnInit(): void {
    this.api.configuracion().pipe(takeUntilDestroyed(this.destroy)).subscribe({
      next: ({ maximoBytes }) => {
        this.maximoBytes = maximoBytes > 0 ? maximoBytes : null;
        if (this.archivo && this.excedeLimite(this.archivo)) this.elegir(this.archivo);
      },
      error: () => { /* El servidor también valida el tamaño al recibir el archivo. */ },
    });

    this.route.queryParamMap.pipe(
      map((parametros) => parametros.get('revision')),
      distinctUntilChanged(),
      takeUntilDestroyed(this.destroy),
    ).subscribe((id) => {
      this.seguimiento?.unsubscribe();
      this.idActual = id;
      if (this.revision?.id !== id) this.revision = null;
      this.errorConsulta = '';
      this.mensajeCopia = '';
      this.consultando = false;
      if (id) this.seguir(id);
    });
  }

  protected get nombreArchivo(): string {
    return this.revision?.archivo ?? this.archivo?.name ?? '';
  }

  protected get bytesArchivo(): number {
    return this.revision?.bytes ?? this.archivo?.size ?? 0;
  }

  protected get estadoVisible(): string {
    if (this.revision) return etiquetas[this.revision.estado];
    if (this.cargando) return 'Cargando WAR';
    if (this.consultando) return 'Consultando';
    return this.errorConsulta ? 'Estado no disponible' : 'Sin iniciar';
  }

  protected get pasos(): ReadonlyArray<{ nombre: string; estado: EstadoPaso; etiqueta: string }> {
    const estado = this.revision?.estado;
    const etapa = estado === 'FALLIDA' ? this.revision?.etapaFallida : estado;
    const indice = etapa === 'PREPARADA' ? etapas.length : etapas.indexOf(etapa ?? 'FALLIDA');
    const estados: EstadoPaso[] = [this.revision ? 'hecho' : this.cargando ? 'activo' : 'pendiente'];
    for (let pos = 1; pos < etapas.length; pos++) {
      estados.push(indice > pos ? 'hecho' : indice < pos ? 'pendiente' : estado === 'FALLIDA' ? 'error' : 'activo');
    }
    return ['Cargar WAR', 'Validar estructura', 'Calcular SHA-256'].map((nombre, index) => ({
      nombre,
      estado: estados[index],
      etiqueta: etiquetasPaso[estados[index]],
    }));
  }

  protected formatoBytes(bytes: number): string {
    if (bytes < 1024) return this.formatoNumero.format(bytes) + ' B';
    if (bytes < 1024 ** 2) return this.formatoNumero.format(bytes / 1024) + ' KiB';
    return this.formatoNumero.format(bytes / 1024 ** 2) + ' MiB';
  }

  protected desdeSelector(evento: Event): void {
    const input = evento.target as HTMLInputElement;
    const archivo = input.files?.item(0);
    if (archivo) this.elegir(archivo);
    input.value = '';
  }

  protected sobreZona(evento: DragEvent): void {
    if (!evento.dataTransfer?.types.includes('Files')) return;
    evento.preventDefault();
    evento.dataTransfer.dropEffect = 'copy';
    this.arrastrando = true;
  }

  protected fueraDeZona(evento: DragEvent): void {
    const zona = evento.currentTarget as HTMLElement;
    if (!(evento.relatedTarget instanceof Node) || !zona.contains(evento.relatedTarget)) this.arrastrando = false;
  }

  protected soltar(evento: DragEvent): void {
    evento.preventDefault();
    this.arrastrando = false;
    const archivos = evento.dataTransfer?.files;
    if (!archivos?.length) return;
    if (archivos.length !== 1) {
      this.errorCarga = 'Selecciona un solo archivo WAR por revisión.';
      return;
    }
    this.elegir(archivos[0]);
  }

  protected retirar(): void {
    this.archivo = null;
    this.errorCarga = '';
    requestAnimationFrame(() => this.seleccionar?.nativeElement.focus());
  }

  protected iniciar(): void {
    if (!this.archivo || this.cargando || this.idActual) return;
    this.cargando = true;
    this.porcentaje = null;
    this.errorCarga = '';
    this.api.iniciar(this.archivo).pipe(
      takeUntilDestroyed(this.destroy),
      finalize(() => { this.cargando = false; }),
    ).subscribe({
      next: (evento) => {
        if (evento.type === HttpEventType.UploadProgress && evento.total) {
          this.porcentaje = Math.min(100, Math.floor((evento.loaded / evento.total) * 100));
        } else if (evento.type === HttpEventType.Response && evento.body) {
          this.revision = evento.body;
          this.idActual = this.revision.id;
          this.archivo = null;
          void this.router.navigate([], {
            relativeTo: this.route,
            queryParams: { revision: this.revision.id },
            replaceUrl: true,
          });
        }
      },
      error: (error: unknown) => {
        this.errorCarga = this.mensajeError(error, 'No se pudo recibir el WAR. Puedes intentar nuevamente.');
      },
    });
  }

  protected reconsultar(): void {
    if (this.idActual) this.seguir(this.idActual);
  }

  protected nueva(): void {
    this.retirar();
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: {},
      replaceUrl: true,
    });
  }

  protected copiarHuella(huella: string): void {
    this.mensajeCopia = this.clipboard.copy(huella) ? 'Huella copiada.' : 'No se pudo copiar la huella.';
  }

  private elegir(archivo: File): void {
    if (this.cargando || this.idActual) return;
    this.errorCarga = '';
    this.archivo = null;
    if (!archivo.name.toLowerCase().endsWith('.war') || !archivo.size) {
      this.errorCarga = 'Selecciona un archivo .war que no esté vacío.';
    } else if (this.excedeLimite(archivo)) {
      this.errorCarga = 'El WAR supera el tamaño máximo permitido.';
    } else {
      this.archivo = archivo;
    }
  }

  private excedeLimite(archivo: File): boolean {
    return this.maximoBytes !== null && archivo.size > this.maximoBytes;
  }

  private seguir(id: string): void {
    this.seguimiento?.unsubscribe();
    this.consultando = !this.revision;
    this.errorConsulta = '';
    this.seguimiento = timer(0, 1000).pipe(
      exhaustMap(() => this.api.consultar(id)),
      takeWhile((revision) => revision.estado !== 'PREPARADA' && revision.estado !== 'FALLIDA', true),
      takeUntilDestroyed(this.destroy),
    ).subscribe({
      next: (revision) => {
        this.revision = revision;
        this.consultando = false;
      },
      error: (error: unknown) => {
        this.consultando = false;
        this.errorConsulta = this.mensajeError(error, 'No se pudo actualizar el estado de la revisión.');
      },
    });
  }

  private mensajeError(error: unknown, alternativa: string): string {
    if (error instanceof HttpErrorResponse) {
      if (error.status === 0) return 'No hay conexión con el servidor. Comprueba la conexión e intenta nuevamente.';
      const respuesta: unknown = error.error;
      if (respuesta && typeof respuesta === 'object' && 'mensaje' in respuesta && typeof respuesta.mensaje === 'string') {
        return respuesta.mensaje;
      }
      if (error.status === 413) return 'El WAR supera el tamaño máximo permitido.';
    }
    return alternativa;
  }
}
