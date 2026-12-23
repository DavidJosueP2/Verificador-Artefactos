import { CommonModule } from '@angular/common';
import { HttpClient } from '@angular/common/http';
import { Component, Input, OnChanges } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { Download, LucideAngularModule } from 'lucide-angular';
import { catchError, combineLatest, map, of, ReplaySubject, startWith, Subject, switchMap } from 'rxjs';
import { UiColumn, UiDataTable } from '../ui/collections';
import { UiButton } from '../ui/primitives';
import { archivosSbom, InventarioSbom, leerSbom, OrigenSbom } from './sbom-cyclonedx';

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
  cargando?: boolean;
  error?: string;
}

const fuentesSbom = [
  { origen: 'repositorio', nombre: 'Repositorio', descripcion: 'Componentes registrados en los manifiestos y archivos de bloqueo de esta compilación.' },
  { origen: 'entrega', nombre: 'Entrega', descripcion: 'Componentes que el analizador pudo identificar en los archivos del artefacto evaluado.' },
] as const;

@Component({
  selector: 'app-sbom-revision',
  standalone: true,
  imports: [CommonModule, RouterLink, LucideAngularModule, UiButton, UiDataTable],
  templateUrl: './sbom-revision.component.html',
})
export class SbomRevisionComponent implements OnChanges {
  @Input({ required: true }) id!: string;
  @Input({ required: true }) evidencias!: Record<string, string>;
  protected readonly descarga = Download;
  protected readonly columnas: readonly UiColumn[] = [
    { key: 'nombre', label: 'Componente', sortable: true },
    { key: 'version', label: 'Versión', sortable: true },
    { key: 'ecosistema', label: 'Ecosistema', sortable: true },
    { key: 'licencias', label: 'Licencias', sortable: true },
  ];
  private readonly fuentes = new ReplaySubject<FuenteSbom[]>(1);
  protected readonly actualizar = new Subject<void>();
  protected readonly vista$ = combineLatest([
    this.fuentes, this.ruta.queryParamMap, this.actualizar.pipe(startWith(undefined)),
  ]).pipe(switchMap(([fuentes, parametros]) => {
    const fuente = fuentes.find(f => f.origen === parametros.get('origen')) ?? fuentes[0];
    if (!fuente) return of<VistaSbom>({ fuentes });
    return this.http.get<unknown>(fuente.enlace).pipe(
      map((datos): VistaSbom => ({ fuentes, fuente, inventario: leerSbom(datos) })),
      catchError(() => of<VistaSbom>({ fuentes, fuente, error: 'No se pudo leer el SBOM almacenado para esta revisión.' })),
      startWith<VistaSbom>({ fuentes, fuente, cargando: true }),
    );
  }));

  constructor(private http: HttpClient, private ruta: ActivatedRoute) {}

  ngOnChanges(): void {
    const fuentes = fuentesSbom.map(fuente => {
      const archivo = archivosSbom[fuente.origen];
      return { ...fuente, archivo, sha256: this.evidencias?.[archivo] ?? '',
        enlace: '/verificador-artefactos/api/verificaciones/' + encodeURIComponent(this.id) + '/evidencias/' + archivo };
    }).filter(fuente => !!fuente.sha256);
    this.fuentes.next(fuentes);
  }
}
