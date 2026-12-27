import { CommonModule } from '@angular/common';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, Input, OnChanges, SimpleChanges } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { ChevronRight, CircleAlert, CircleCheck, CircleX, Download, Layers3, ListFilter, LucideAngularModule } from 'lucide-angular';
import { catchError, EMPTY, exhaustMap, Subscription, takeWhile, throwError, timer } from 'rxjs';
import type { ProgresoConstruccion } from '../github/proyectos.api';
import { filterTableRows, UiColumn, UiPagination } from '../ui/collections';
import { UiBadge, UiButton } from '../ui/primitives';
import { UiClearFilters } from '../ui/clear-filters.component';
import { UiOption, UiSelect } from '../ui/select.component';
import { DecisionRevision, decisionesRevision, variantesControl } from './estado-revision';
import { archivosSbom, OrigenSbom } from './sbom-cyclonedx';
import { SbomRevisionComponent } from './sbom-revision.component';

type EstadoControl = 'ACREDITADO' | 'REFUTADO' | 'INDETERMINADO' | 'NO_APLICA' | 'ERROR';
type CampoFiltroControl = 'estado' | 'unidad';

type ControlEvaluado = {
  id: string;
  disposiciones: string[];
  estado: EstadoControl;
  detalle: string;
};

type FilaControl = ControlEvaluado & { nombre: string; unidad: string };

const camposBusqueda: readonly UiColumn[] = [
  { key: 'id', label: 'Código' },
  { key: 'nombre', label: 'Nombre' },
  { key: 'detalle', label: 'Descripción' },
];

export interface Catalogo {
  version: string;
  fichas?: string[];
  unidades: Array<{ id: string; nombre: string; controles: Array<{ id: string; nombre: string; disponible: boolean }> }>;
  referencias: Record<string, string>;
}

interface Revision {
  id: string;
  archivo: string;
  nombresVisibles?: Record<string, string>;
  nombresDescarga?: Record<string, string>;
  bytes: number;
  estado: 'EN_COLA' | 'EN_EJECUCION' | 'COMPLETADA' | 'FALLIDA';
  error?: string;
  controlesDetallados?: string[];
  creadaEn?: string;
  actualizadaEn?: string;
  progreso?: { actual: string | null; evaluados: number; total: number };
  informe?: {
    perfil: string;
    sha256: string;
    decision: DecisionRevision;
    controles: ControlEvaluado[];
    evidencias: Record<string, string>;
  };
}

export const verificacionesApi = '/verificador-artefactos/api/verificaciones';

@Component({
  selector: 'app-reporte-revision',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink, LucideAngularModule, UiBadge, UiButton, UiSelect,
    UiPagination, UiClearFilters, SbomRevisionComponent],
  templateUrl: './reporte-revision.component.html',
})
export class ReporteRevisionComponent implements OnChanges {
  @Input({ required: true }) id!: string;
  @Input() vista: 'resultado' | 'evidencias' | 'sbom' = 'resultado';
  @Input() rutaRevision: string[] = [];
  @Input() construccion?: ProgresoConstruccion;
  @Input() encoladaEn?: string;
  protected readonly flechaIngreso = ChevronRight;
  protected readonly iconoDescarga = Download;
  protected readonly decisiones = decisionesRevision;
  protected readonly variantes = variantesControl;
  protected readonly iconosDecision = {
    SATISFACE_PERFIL: CircleCheck, NO_SATISFACE_PERFIL: CircleX, NO_DETERMINADA: CircleAlert,
  };
  protected get acreditados(): number {
    const controles = this.revision?.informe?.controles ?? [];
    return controles.filter(control => control.id && control.estado === 'ACREDITADO'
      && controles.filter(otro => otro.id === control.id).length === 1).length;
  }
  protected get fichas(): string[] { return this.catalogo?.fichas ?? ['LOCAL-01']; }

  protected readonly api = verificacionesApi;
  protected readonly estados = {
    EN_COLA: 'En cola', EN_EJECUCION: 'Verificando', COMPLETADA: 'Sin veredicto', FALLIDA: 'Ejecución fallida',
    ACREDITADO: 'Acreditado', REFUTADO: 'Refutado', INDETERMINADO: 'Indeterminado',
    NO_APLICA: 'No aplica', ERROR: 'Error técnico',
  };
  protected readonly filtrosControl = [
    { campo: 'estado', etiqueta: 'Estado', icono: ListFilter },
    { campo: 'unidad', etiqueta: 'Unidad', icono: Layers3 },
  ] as const;
  protected opcionesControl: Record<CampoFiltroControl, readonly UiOption[]> = { estado: [], unidad: [] };
  protected seleccionControl: Partial<Record<CampoFiltroControl, readonly string[]>> = {};
  protected busquedaControl = '';
  protected paginaControl = 1;
  protected readonly controlesPorPagina = 10;
  private filasControl: FilaControl[] = [];
  private readonly unidadesPorControl = new Map<string, string>([
    ['LOCAL-01', 'Controles locales'], ['LOCAL-02', 'Controles locales'],
  ]);
  protected readonly nombresArchivo: Record<string, string> = {
    'inventario.json': 'Inventario de archivos',
    'sbom.cdx.json': 'SBOM de la entrega',
    'sbom.workspace.cdx.json': 'SBOM de los manifiestos del repositorio',
    'autorizacion.json': 'Autorización de firma y clave pública del responsable',
    'contrato-construccion.json': 'Contrato del tipo de construcción',
    'publicacion.json': 'Índice de publicación de la procedencia',
    'construccion.json': 'Registro de construcción y recibo del worker',
    'procedencia.json': 'Declaración de procedencia',
    'firma.sigstore.json': 'Bundle Sigstore',
    'perfil.json': 'Perfil aplicado',
    'verificacion.rego': 'Política Rego',
    'evaluacion-opa.json': 'Evaluación de OPA',
    'firma.constructor.sig': 'Firma de procedencia del constructor',
    'clave-constructor.pem': 'Clave pública del constructor',
  };
  protected readonly origenesSbom: Partial<Record<string, OrigenSbom>> = {
    [archivosSbom.entrega]: 'entrega',
    [archivosSbom.repositorio]: 'repositorio',
  };
  protected revision?: Revision;
  protected catalogo?: Catalogo;
  protected error = '';
  private seguimiento?: Subscription;
  private catalogoSolicitado = false;
  private readonly nombres = new Map<string, string>([
    ['LOCAL-01', 'Contenedor e inventario de archivos'], ['LOCAL-02', 'Generación del SBOM'],
  ]);

  constructor(private http: HttpClient, private destroy: DestroyRef) {}

  ngOnChanges(cambios: SimpleChanges): void {
    if (cambios['id']) {
      this.busquedaControl = '';
      this.seleccionControl = {};
      this.paginaControl = 1;
      this.consultar();
    }
    if (this.vista === 'resultado' && !this.catalogoSolicitado) {
      this.catalogoSolicitado = true;
      this.http.get<Catalogo>(this.api + '/catalogo').pipe(takeUntilDestroyed(this.destroy)).subscribe({
        next: catalogo => {
          this.catalogo = catalogo;
          for (const unidad of catalogo.unidades) {
            for (const control of unidad.controles) {
              this.nombres.set(control.id, control.nombre);
              this.unidadesPorControl.set(control.id, unidad.id + ' · ' + unidad.nombre);
            }
          }
          this.actualizarFilasControl();
        },
        error: () => {},
      });
    }
  }

  protected consultar(): void {
    this.seguimiento?.unsubscribe();
    this.revision = undefined;
    this.error = '';
    if (!/^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(this.id)) {
      this.error = 'Identificador de revisión inválido.';
      return;
    }
    this.seguimiento = timer(0, 800).pipe(
      exhaustMap(() => this.http.get<Revision>(this.api + '/' + this.id).pipe(
        catchError((e: HttpErrorResponse) => {
          if (e.status !== 0 && e.status < 500) return throwError(() => e);
          this.error = 'Se perdió la conexión con el servidor. Reintentando…';
          return EMPTY;
        }),
      )),
      takeWhile(r => r.estado === 'EN_COLA' || r.estado === 'EN_EJECUCION', true),
      takeUntilDestroyed(this.destroy),
    ).subscribe({
      next: revision => {
        this.error = '';
        this.revision = revision;
        this.actualizarFilasControl();
      },
      error: (e: HttpErrorResponse) => {
        this.error = e.status === 404 ? 'La entrega no está disponible para esta cuenta.' : 'No se pudo cargar el expediente.';
      },
    });
  }

  protected get controlesFiltrados(): readonly FilaControl[] {
    const filtros = Object.entries(this.seleccionControl).map(([key, value]) => ({ key, value }));
    return filterTableRows(this.filasControl, camposBusqueda, filtros, this.busquedaControl);
  }

  protected get inicioPaginaControl(): number {
    return (this.paginaControl - 1) * this.controlesPorPagina;
  }

  protected finPaginaControl(total: number): number {
    return Math.min(this.inicioPaginaControl + this.controlesPorPagina, total);
  }

  protected paginasControl(total: number): number {
    return Math.ceil(total / this.controlesPorPagina);
  }

  protected filtrarControles(campo: CampoFiltroControl, valores: readonly string[] | null): void {
    if (valores?.length) this.seleccionControl[campo] = valores;
    else delete this.seleccionControl[campo];
    this.paginaControl = 1;
  }

  protected get filtrosControlActivos(): boolean {
    return !!this.busquedaControl.trim() || Object.values(this.seleccionControl).some(valores => !!valores?.length);
  }

  protected limpiarControles(): void {
    this.busquedaControl = '';
    this.seleccionControl = {};
    this.paginaControl = 1;
  }

  private actualizarFilasControl(): void {
    this.filasControl = (this.revision?.informe?.controles ?? []).map(control => ({
      ...control,
      nombre: this.nombre(control.id),
      unidad: this.unidadesPorControl.get(control.id) ?? 'Sin unidad registrada',
    }));
    const estados = [...new Set(this.filasControl.map(control => control.estado))];
    const unidades = [...new Set(this.filasControl.map(control => control.unidad))];
    this.opcionesControl = {
      estado: estados.map(estado => ({ value: estado, label: this.estados[estado] }))
        .sort((a, b) => a.label.localeCompare(b.label, 'es')),
      unidad: unidades.sort((a, b) => a.localeCompare(b, 'es')).map(unidad => ({ value: unidad, label: unidad })),
    };
    this.paginaControl = Math.min(this.paginaControl, Math.max(1, this.paginasControl(this.controlesFiltrados.length)));
  }

  protected duracion(inicio: string, fin: string): string {
    const segundos = Math.max(0, (Date.parse(fin) - Date.parse(inicio)) / 1000);
    if (segundos < 60) return segundos.toLocaleString('es', { maximumFractionDigits: 1 }) + ' s';
    return Math.floor(segundos / 60) + ' min ' + Math.floor(segundos % 60) + ' s';
  }

  protected nombre(id: string): string { return this.nombres.get(id) ?? id; }

  protected enlace(id: string, archivo: string): string {
    return this.api + '/' + id + '/evidencias/' + encodeURIComponent(archivo);
  }
}
