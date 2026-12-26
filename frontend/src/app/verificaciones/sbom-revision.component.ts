import { CommonModule } from '@angular/common';
import { Dialog, DialogModule, DialogRef } from '@angular/cdk/dialog';
import { Overlay } from '@angular/cdk/overlay';
import { HttpClient } from '@angular/common/http';
import { Component, DestroyRef, ElementRef, Input, OnChanges, ViewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Download, Layers3, LucideAngularModule, Network, ScrollText, Table2, Workflow } from 'lucide-angular';
import { catchError, combineLatest, map, of, ReplaySubject, startWith, Subject, switchMap, timer, exhaustMap, takeWhile } from 'rxjs';
import { UiColumn, UiColumnFilter, UiDataTable, UiTableRow } from '../ui/collections';
import { UiButton } from '../ui/primitives';
import { UiClearFilters } from '../ui/clear-filters.component';
import { UiOption, UiSelect } from '../ui/select.component';
import { DatosDetalleSbom, DetalleComponenteSbomComponent } from './detalle-componente-sbom.component';
import { archivosSbom, ComponenteSbom, InventarioSbom, leerSbom, OrigenSbom, relacionesSbom } from './sbom-cyclonedx';
import { SbomGrafoComponent } from './sbom-grafo.component';

import { api, niveles, estados, RevisionSca, Analisis, estadoComponente } from '../inventario/sca';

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
  sca?: RevisionSca;
  analisis?: Analisis;
  conteo?: { evaluables: number; afectados: number; avisos: number; porNivel: string };
  cargando?: boolean;
  error?: string;
}

type CampoFiltroSbom = 'relacion' | 'ecosistema' | 'licenciasRegistradas' | 'severidades' | 'estadoSca' | 'correccion';
type OpcionesSbom = Record<CampoFiltroSbom, readonly UiOption[]>;

function opcionesRegistradas(valores: string[], etiquetaSinDato: string): UiOption[] {
  return [...new Set(valores)].sort((a, b) => a.localeCompare(b, 'es'))
    .map(valor => ({ value: valor, label: valor || etiquetaSinDato }));
}

function opcionesPara(bom: InventarioSbom): OpcionesSbom {
  return {
    severidades: opcionesRegistradas(bom.componentes.flatMap(c => c['severidades'] as string[] ?? []), 'Sin severidad'),
    estadoSca: opcionesRegistradas(bom.componentes.map(c => String(c['estadoSca'])), 'Sin análisis'),
    correccion: opcionesRegistradas(bom.componentes.map(c => String(c['correccion'])), 'Sin información'),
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
  imports: [CommonModule, DialogModule, FormsModule, RouterLink, LucideAngularModule, SbomGrafoComponent, UiButton, UiDataTable, UiSelect, UiClearFilters],
  templateUrl: './sbom-revision.component.html',
})
export class SbomRevisionComponent implements OnChanges {
  @Input({ required: true }) id!: string;
  @Input({ required: true }) evidencias!: Record<string, string>;
  @Input() nombresVisibles?: Record<string, string>;
  @Input() nombresDescarga?: Record<string, string>;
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
    { key: 'avisos', label: 'Avisos · máxima', sortable: true },
    { key: 'licencias', label: 'Licencias', sortable: true },
  ];
  protected readonly camposFiltro = [
    { campo: 'relacion', etiqueta: 'Relación', icono: Network },
    { campo: 'ecosistema', etiqueta: 'Ecosistema', icono: Layers3 },
    { campo: 'severidades', etiqueta: 'Severidad', icono: Layers3 },
    { campo: 'estadoSca', etiqueta: 'Análisis', icono: ScrollText },
    { campo: 'correccion', etiqueta: 'Corrección', icono: ScrollText },
    { campo: 'licenciasRegistradas', etiqueta: 'Licencia', icono: ScrollText },
  ] as const;
  protected seleccion: Partial<Record<CampoFiltroSbom, readonly string[]>> = {};
  protected filtros: UiColumnFilter[] = [];
  private fuenteFiltrada?: string;
  private readonly fuentes = new ReplaySubject<FuenteSbom[]>(1);
  private detalle?: DialogRef<ComponenteSbom, DetalleComponenteSbomComponent>;
  protected readonly actualizar = new Subject<void>();
  protected readonly api = api;
  protected readonly estados = estados;
  protected errorSca = '';
  private sca?: RevisionSca;
  protected readonly vista$ = combineLatest([
    this.fuentes, this.ruta.queryParamMap, this.actualizar.pipe(startWith(undefined)),
  ]).pipe(switchMap(([fuentes, parametros]) => {
    const fuente = fuentes.find(f => f.origen === parametros.get('origen')) ?? fuentes[0];
    if (fuente?.enlace !== this.fuenteFiltrada) {
      this.seleccion = {};
      this.filtros = [];
      this.busqueda = parametros.get('componente') || '';
      this.enfoque = undefined;
      this.fuenteFiltrada = fuente?.enlace;
    }
    if (!fuente) return of<VistaSbom>({ fuentes });
    return this.http.get<unknown>(fuente.enlace).pipe(
      switchMap(datos => {
        const inventario = leerSbom(datos);
        const id = parametros.get('analisis');
        const url = api + '/sbom/' + encodeURIComponent(this.id) + '/' + fuente.archivo;
        return timer(0, 6000).pipe(
          exhaustMap(() => this.http.get<RevisionSca>(url, { params: id ? {analisis:id} : {} }).pipe(
            catchError(() => of(undefined)))),
          takeWhile((s, intento) => s ? ['PENDIENTE', 'EN_ANALISIS'].includes(s.estado) : intento < 3, true),
          startWith(undefined),
          map((respuesta): VistaSbom => {
            const sca = respuesta?.sha === fuente.sha256 ? respuesta : undefined;
            this.sca = sca;
            const analisis = sca?.historial.find(a => a.id === sca.seleccion);
            const avisos = new Set<string>();
            const totales = niveles.map(() => 0);
            let afectados = 0, evaluables = 0;
            inventario.componentes.forEach((c, i) => {
              const item = sca?.componentes[i];
              const hallazgos = item?.hallazgos ?? [];
              if (item?.evaluable && analisis?.sha) evaluables++;
              if (hallazgos.length) afectados++;
              for (const h of hallazgos) { avisos.add(h.aviso); totales[h.nivel]++; }
              const estado = item && sca ? estadoComponente(item, sca.estado) : 'Sin análisis disponible';
              Object.assign(c, {
                estadoSca: estado, severidades: hallazgos.map(h => niveles[h.nivel]),
                avisos: hallazgos.length ? hallazgos.length + ' · ' + niveles[hallazgos[0].nivel] : estado,
                correccion: hallazgos.length ? (hallazgos.some(h => h.corregible) ? 'Disponible' : 'Sin versión indicada') : 'No aplica',
              });
            });
            inventario.componentes = [...inventario.componentes];
            const porNivel = totales.map((n,i) => n ? niveles[i] + ' ' + n : '').filter(Boolean).join(' · ');
            return { fuentes, fuente, inventario, sca, analisis, opciones: opcionesPara(inventario),
              conteo: { evaluables, afectados, avisos: avisos.size, porNivel } };
          }),
        );
      }),
      catchError(() => of<VistaSbom>({ fuentes, fuente, error: 'No se pudo leer el SBOM almacenado para esta revisión.' })),
      startWith<VistaSbom>({ fuentes, fuente, cargando: true }),
    );
  }));

  constructor(private http: HttpClient, private ruta: ActivatedRoute, private router: Router, private dialog: Dialog, private overlay: Overlay,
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

  protected reevaluar(documento: string): void {
    this.errorSca = '';
    this.http.post(api + '/' + documento + '/reevaluar', {}, { headers: { 'X-Verificador-Operacion': '1' } })
      .subscribe({ next: () => this.actualizar.next(), error: () => this.errorSca = 'No se pudo solicitar la reevaluación.' });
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
      data: { inventario: bom, componente, sca: this.sca },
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

  protected get filtrosActivos(): boolean {
    return !!this.busqueda.trim() || this.filtros.length > 0;
  }

  protected limpiarFiltros(): void {
    this.busqueda = '';
    this.seleccion = {};
    this.filtros = [];
    if (this.ruta.snapshot.queryParamMap.has('componente')) {
      void this.router.navigate([], { relativeTo: this.ruta, queryParamsHandling: 'merge',
        queryParams: { componente: null }, replaceUrl: true });
    }
  }
}
