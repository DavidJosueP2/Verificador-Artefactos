import { CommonModule } from '@angular/common';
import { Component } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { catchError, map, Observable, of, switchMap } from 'rxjs';
import { UiPagination } from '../ui/collections';
import { UiButton } from '../ui/primitives';
import { UiClearFilters } from '../ui/clear-filters.component';
import { UiOption, UiSelect } from '../ui/select.component';
import { api, Aparicion, AvisosComponent, Base, estadoComponente, estados, niveles } from './sca';

interface Fila {
  familia: string; variante: string; ecosistema: string; nombre: string; version: string;
  licencias?: string; proyectos: number; cantidad?: number; nivel: number | null;
  primera: string; ultima: string; estados: string[];
}
interface Inventario {
  familias: number; versiones: number; proyectos: number; avisos: number; afectadas: number;
  evaluadas: number; proyectosAfectados: number; apariciones: number; fecha: string; niveles: Record<number, number> | null; filas: Fila[];
  opciones: UiOption[] | null; ecosistemas: string[] | null; licencias: string[] | null; base: Base; errores: number;
}
interface Uso extends Aparicion {
  entrega: string; archivo: string; proyecto: string; proyecto_nombre: string; repositorio: string;
  revision: string; commit_sha: string; pr: number; rama: string; fecha: string; artefacto: string;
  actual: boolean; relacion: string; analizado?: string; construida?: string; estado: string; total: number;
  datos: { name: string; group?: string; version?: string; purl?: string; type?: string; cpe?: string;
    hashes?: {alg: string; content: string}[]; externalReferences?: {type: string; url: string}[] };
}

const opciones = (valores: string[] | null) => (valores ?? []).map(value => ({ value, label: value }));
const lista = (mapa: Record<string, string>) => Object.entries(mapa).map(([value, label]) => ({ value, label }));

@Component({
  standalone: true,
  selector: 'app-inventario',
  imports: [CommonModule, FormsModule, RouterLink, UiButton, UiPagination, UiSelect, UiClearFilters, AvisosComponent],
  templateUrl: './inventario.component.html',
})
export class InventarioComponent {
  protected readonly niveles = niveles;
  protected readonly estado = estadoComponente;
  protected readonly ambitos = lista({ actual: 'Actual', pr: 'Pull requests', historico: 'Histórico' });
  protected readonly ordenes = lista({ nombre: 'Componente', version: 'Versión', nivel: 'Mayor severidad', fecha: 'Más reciente', proyectos: 'Más proyectos' });
  protected readonly paginas = (n: number) => Math.ceil(n / 25);
  protected readonly api = api;
  protected filtros: Record<string, string> = {};
  protected pagina = 1;
  protected ambito = 'actual';
  protected readonly vista = this.ruta.queryParams.pipe(switchMap(params => {
    this.filtros = { ...params };
    this.ambito = params['ambito'] || 'actual';
    this.pagina = Number(params['pagina']) || 1;
    const variante = params['variante'];
    const solicitud: Observable<{ usos?: Uso[]; datos?: Inventario }> = variante
      ? this.http.get<Uso[]>(api + '/versiones/' + encodeURIComponent(variante), { params }).pipe(map(usos => ({ usos })))
      : this.http.get<Inventario>(api, { params }).pipe(map(datos => ({ datos })));
    return solicitud.pipe(map((v: { usos?: Uso[]; datos?: Inventario }) => ({
      ...v, chips: this.chips(v.datos), error: false,
    })), catchError(() => of({ datos: undefined, usos: undefined, chips: [], error: true })));
  }));

  constructor(private ruta: ActivatedRoute, private router: Router, private http: HttpClient) {}

  private chips(d?: Inventario) {
    return [
      { clave: 'proyecto', label: 'Proyecto', opciones: d?.opciones ?? [] },
      { clave: 'ecosistema', label: 'Ecosistema', opciones: opciones(d?.ecosistemas ?? null) },
      { clave: 'licencia', label: 'Licencia', opciones: opciones(d?.licencias ?? null) },
      { clave: 'nivel', label: 'Severidad', opciones: niveles.map((label, i) => ({ label, value: String(i) })) },
      { clave: 'presencia', label: 'Hallazgos', opciones: lista({ con: 'Con hallazgos', sin: 'Sin hallazgos conocidos' }) },
      { clave: 'estado', label: 'Análisis', opciones: lista(estados) },
    ];
  }

  protected resumen(f: Fila): string {
    if (f.cantidad) return f.cantidad + ' · ' + niveles[f.nivel!];
    if (f.estados.every(e => ['CON_HALLAZGOS','SIN_HALLAZGOS'].includes(e))) return 'Sin hallazgos conocidos';
    return f.estados.map(e => estados[e]).join(' · ');
  }

  protected buscar(q: string, version: string): void {
    void this.router.navigate([], { relativeTo: this.ruta, queryParamsHandling: 'merge',
      queryParams: { pagina: null, q: q.trim() || null, version: version.trim() || null } });
  }

  protected cambiar(clave: string, valor: string | null): void {
    void this.router.navigate([], { relativeTo: this.ruta, queryParamsHandling: 'merge',
      queryParams: { pagina: null, [clave]: valor || null }, replaceUrl: true });
  }

  protected get filtrosActivos(): boolean {
    return Object.entries(this.filtros).some(([clave, valor]) =>
      clave !== 'ambito' && clave !== 'pagina' && !!valor && !(clave === 'orden' && valor === 'nombre'));
  }

  protected limpiarFiltros(termino: HTMLInputElement, version: HTMLInputElement): void {
    termino.value = '';
    version.value = '';
    void this.router.navigate([], { relativeTo: this.ruta, queryParams: { ambito: this.ambito }, replaceUrl: true });
  }
}
