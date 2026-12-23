import { CommonModule } from '@angular/common';
import { Dialog, DialogModule, DialogRef } from '@angular/cdk/dialog';
import { Overlay } from '@angular/cdk/overlay';
import { HttpClient } from '@angular/common/http';
import { Component, DestroyRef, ElementRef, Input, OnChanges, ViewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { Download, Layers3, LucideAngularModule, Network, ScrollText, Table2, Workflow } from 'lucide-angular';
import { catchError, combineLatest, map, of, ReplaySubject, startWith, Subject, switchMap } from 'rxjs';
import { UiColumn, UiColumnFilter, UiDataTable, UiTableRow } from '../ui/collections';
import { UiButton } from '../ui/primitives';
import { UiOption, UiSelect } from '../ui/select.component';
import { DatosDetalleSbom, DetalleComponenteSbomComponent } from './detalle-componente-sbom.component';
import { archivosSbom, ComponenteSbom, InventarioSbom, leerSbom, OrigenSbom, relacionesSbom } from './sbom-cyclonedx';
import { SbomGrafoComponent } from './sbom-grafo.component';

interface FuenteSbom {
  origen: OrigenSbom;
  nombre: string;
  descripcion: string;
  archivo: string;
  sha256: string;
  enlace: string;
}

interface VistaSbom {
  fuentes: FuenteSbom[];
  fuente?: FuenteSbom;
  inventario?: InventarioSbom;
  opciones?: OpcionesSbom;
  cargando?: boolean;
  error?: string;
}

type CampoFiltroSbom = 'relacion' | 'ecosistema' | 'licenciasRegistradas';
type OpcionesSbom = Record<CampoFiltroSbom, readonly UiOption[]>;

function opcionesRegistradas(valores: string[], etiquetaSinDato: string): UiOption[] {
  return [...new Set(valores)].sort((a, b) => a.localeCompare(b, 'es'))
    .map(valor => ({ value: valor, label: valor || etiquetaSinDato }));
}

function opcionesPara(bom: InventarioSbom): OpcionesSbom {
  return {
    relacion: relacionesSbom.map(relacion => ({ value: relacion, label: relacion })),
    ecosistema: opcionesRegistradas(bom.componentes.map(componente => componente.ecosistema ?? ''), 'Sin ecosistema registrado'),
    licenciasRegistradas: opcionesRegistradas(bom.componentes.flatMap(componente =>
      componente.licenciasRegistradas.length ? componente.licenciasRegistradas : ['']), 'Sin licencia registrada'),
  };
}

const fuentesSbom = [
  { origen: 'repositorio', nombre: 'Repositorio', descripcion: 'Componentes registrados en los manifiestos y archivos de bloqueo de esta compilación.' },
  { origen: 'entrega', nombre: 'Entrega', descripcion: 'Componentes que el analizador pudo identificar en los archivos del artefacto evaluado.' },
] as const;

@Component({
  selector: 'app-sbom-revision',
  standalone: true,
  imports: [CommonModule, DialogModule, FormsModule, RouterLink, LucideAngularModule, SbomGrafoComponent, UiButton, UiDataTable, UiSelect],
  templateUrl: './sbom-revision.component.html',
})
export class SbomRevisionComponent implements OnChanges {
  @Input({ required: true }) id!: string;
  @Input({ required: true }) evidencias!: Record<string, string>;
  @ViewChild('controlGrafo') private controlGrafo?: ElementRef<HTMLButtonElement>;
  protected readonly descarga = Download;
  protected readonly iconoTabla = Table2;
  protected readonly iconoGrafo = Workflow;
  protected modo: 'tabla' | 'grafo' = 'tabla';
  protected busqueda = '';
  protected enfoque?: { componente: ComponenteSbom };
  protected readonly columnas: readonly UiColumn[] = [
    { key: 'nombre', label: 'Componente', sortable: true },
    { key: 'version', label: 'Versión', sortable: true },
    { key: 'relacion', label: 'Relación', sortable: true },
    { key: 'ecosistema', label: 'Ecosistema', sortable: true },
    { key: 'licencias', label: 'Licencias', sortable: true },
  ];
  protected readonly camposFiltro = [
    { campo: 'relacion', etiqueta: 'Relación', icono: Network },
    { campo: 'ecosistema', etiqueta: 'Ecosistema', icono: Layers3 },
    { campo: 'licenciasRegistradas', etiqueta: 'Licencia', icono: ScrollText },
  ] as const;
  protected seleccion: Partial<Record<CampoFiltroSbom, readonly string[]>> = {};
  protected filtros: UiColumnFilter[] = [];
  private fuenteFiltrada?: string;
  private readonly fuentes = new ReplaySubject<FuenteSbom[]>(1);
  private detalle?: DialogRef<ComponenteSbom, DetalleComponenteSbomComponent>;
  protected readonly actualizar = new Subject<void>();
  protected readonly vista$ = combineLatest([
    this.fuentes, this.ruta.queryParamMap, this.actualizar.pipe(startWith(undefined)),
  ]).pipe(switchMap(([fuentes, parametros]) => {
    const fuente = fuentes.find(f => f.origen === parametros.get('origen')) ?? fuentes[0];
    if (fuente?.enlace !== this.fuenteFiltrada) {
      this.seleccion = {};
      this.filtros = [];
      this.busqueda = '';
      this.enfoque = undefined;
      this.fuenteFiltrada = fuente?.enlace;
    }
    if (!fuente) return of<VistaSbom>({ fuentes });
    return this.http.get<unknown>(fuente.enlace).pipe(
      map((datos): VistaSbom => {
        const inventario = leerSbom(datos);
        return { fuentes, fuente, inventario, opciones: opcionesPara(inventario) };
      }),
      catchError(() => of<VistaSbom>({ fuentes, fuente, error: 'No se pudo leer el SBOM almacenado para esta revisión.' })),
      startWith<VistaSbom>({ fuentes, fuente, cargando: true }),
    );
  }));

  constructor(private http: HttpClient, private ruta: ActivatedRoute, private dialog: Dialog, private overlay: Overlay,
              destroy: DestroyRef) {
    destroy.onDestroy(() => this.detalle?.close());
  }

  ngOnChanges(): void {
    const fuentes = fuentesSbom.map(fuente => {
      const archivo = archivosSbom[fuente.origen];
      return { ...fuente, archivo, sha256: this.evidencias?.[archivo] ?? '',
        enlace: '/verificador-artefactos/api/verificaciones/' + encodeURIComponent(this.id) + '/evidencias/' + archivo };
    }).filter(fuente => !!fuente.sha256);
    this.fuentes.next(fuentes);
  }

  protected abrirFila(bom: InventarioSbom, fila: UiTableRow): void {
    const componente = bom.componentes.find(item => item === fila);
    if (componente) this.abrirComponente(bom, componente);
  }

  protected mostrarGrafo(): void {
    if (this.modo === 'grafo') return;
    this.enfoque = undefined;
    this.modo = 'grafo';
  }

  protected abrirComponente(bom: InventarioSbom, componente: ComponenteSbom): void {
    if (this.detalle) return;
    const detalle = this.dialog.open<ComponenteSbom, DatosDetalleSbom, DetalleComponenteSbomComponent>(DetalleComponenteSbomComponent, {
      data: { inventario: bom, componente },
      ariaLabelledBy: 'sbom-titulo-componente',
      backdropClass: 'ui-dialog-backdrop',
      panelClass: ['ui-dialog-window', 'ui-sheet'],
      width: 'min(28rem, 100vw)',
      maxWidth: '100vw',
      height: '100dvh',
      positionStrategy: this.overlay.position().global().right('0').top('0'),
      autoFocus: 'first-tabbable',
      restoreFocus: true,
    });
    this.detalle = detalle;
    detalle.closed.subscribe(elegido => {
      this.detalle = undefined;
      if (!elegido) return;
      this.enfoque = { componente: elegido };
      if (this.modo !== 'grafo') this.controlGrafo?.nativeElement.focus({ preventScroll: true });
      this.modo = 'grafo';
    });
  }

  protected filtrar(campo: CampoFiltroSbom, valores: readonly string[] | null): void {
    if (valores?.length) this.seleccion[campo] = valores;
    else delete this.seleccion[campo];
    this.filtros = Object.entries(this.seleccion).map(([key, opciones]) => ({
      key,
      value: opciones.map(opcion => opcion || null),
    }));
  }
}
