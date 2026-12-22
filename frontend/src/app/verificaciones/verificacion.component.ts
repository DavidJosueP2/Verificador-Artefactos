import { CommonModule } from '@angular/common';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, OnInit } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { distinctUntilChanged, exhaustMap, finalize, map, Subscription, takeWhile, timer } from 'rxjs';
import { UiBadge, UiButton } from '../ui/primitives';

type EstadoControl = 'ACREDITADO' | 'REFUTADO' | 'INDETERMINADO' | 'NO_APLICA' | 'ERROR';

interface Control {
  id: string;
  disposiciones: string[];
  estado: EstadoControl;
  detalle: string;
}

interface Revision {
  id: string;
  archivo: string;
  estado: 'EN_COLA' | 'EN_EJECUCION' | 'COMPLETADA' | 'FALLIDA';
  error?: string;
  informe?: {
    perfil: string;
    sha256: string;
    decision: 'SATISFACE_PERFIL' | 'NO_SATISFACE_PERFIL' | 'NO_DETERMINADA';
    controles: Control[];
    evidencias: Record<string, string>;
  };
}

interface ItemCatalogo {
  id: string;
  nombre: string;
  disponible: boolean;
}

interface Catalogo {
  version: string;
  unidades: Array<{ id: string; nombre: string; controles: ItemCatalogo[] }>;
  referencias: Record<string, string>;
}

@Component({
  standalone: true,
  imports: [CommonModule, UiButton, UiBadge],
  templateUrl: './verificacion.component.html',
})
export class VerificacionComponent implements OnInit {
  protected readonly api = '/verificador-artefactos/api/verificaciones';
  protected readonly estados = {
    EN_COLA: 'En cola',
    EN_EJECUCION: 'Verificando',
    COMPLETADA: 'Completada',
    FALLIDA: 'Fallida',
    ACREDITADO: 'Acreditado',
    REFUTADO: 'Refutado',
    INDETERMINADO: 'Indeterminado',
    NO_APLICA: 'No aplica',
    ERROR: 'Error',
    SATISFACE_PERFIL: 'Satisface el perfil',
    NO_SATISFACE_PERFIL: 'No satisface el perfil',
    NO_DETERMINADA: 'Decisión indeterminada',
  };
  protected archivos: Partial<Record<'archivo' | 'procedencia' | 'firma', File>> = {};
  protected revision?: Revision;
  protected id = '';
  protected catalogo?: Catalogo;
  protected error = '';
  protected errorCatalogo = '';
  protected cargando = false;
  private seguimiento?: Subscription;
  private nombres = new Map<string, string>([
    ['LOCAL-01', 'Contenedor e inventario de archivos'],
    ['LOCAL-02', 'Generación del SBOM'],
  ]);

  constructor(
    private http: HttpClient, private route: ActivatedRoute,
    private router: Router, private destroy: DestroyRef,
  ) {}

  ngOnInit(): void {
    this.http.get<Catalogo>(this.api + '/catalogo').pipe(takeUntilDestroyed(this.destroy)).subscribe({
      next: (catalogo) => {
        this.catalogo = catalogo;
        for (const unidad of catalogo.unidades) {
          for (const control of unidad.controles) this.nombres.set(control.id, control.nombre);
        }
      },
      error: () => { this.errorCatalogo = 'No se pudo cargar el catálogo.'; },
    });
    this.route.queryParamMap.pipe(
      map((params) => params.get('id') || ''),
      distinctUntilChanged(),
      takeUntilDestroyed(this.destroy),
    ).subscribe((id) => {
      this.id = id;
      this.error = '';
      this.revision = undefined;
      this.seguimiento?.unsubscribe();
      if (id) this.consultar();
    });
  }

  protected elegir(campo: 'archivo' | 'procedencia' | 'firma', evento: Event): void {
    const input = evento.target as HTMLInputElement;
    this.archivos[campo] = input.files?.[0];
  }

  protected enviar(evento: Event): void {
    evento.preventDefault();
    if (!this.archivos.archivo || this.cargando) return;
    this.cargando = true;
    this.error = '';
    const datos = new FormData();
    for (const [nombre, archivo] of Object.entries(this.archivos)) if (archivo) datos.append(nombre, archivo);
    this.http.post<{ id: string }>(this.api, datos, { headers: { 'X-Verificador-Operacion': '1' } }).pipe(
      finalize(() => { this.cargando = false; }),
      takeUntilDestroyed(this.destroy),
    ).subscribe({
      next: ({ id }) => {
        this.archivos = {};
        void this.router.navigate([], { relativeTo: this.route, queryParams: { id } });
      },
      error: (error: HttpErrorResponse) => this.error = error.error?.message || 'No se pudo iniciar la verificación.',
    });
  }

  protected consultar(): void {
    this.error = '';
    this.seguimiento?.unsubscribe();
    if (!/^[0-9a-f-]{36}$/i.test(this.id)) {
      this.error = 'Identificador de revisión inválido.';
      return;
    }
    this.seguimiento = timer(0, 1000).pipe(
      exhaustMap(() => this.http.get<Revision>(this.api + '/' + encodeURIComponent(this.id))),
      takeWhile((r) => r.estado === 'EN_COLA' || r.estado === 'EN_EJECUCION', true),
      takeUntilDestroyed(this.destroy),
    ).subscribe({
      next: (r) => { this.revision = r; },
      error: () => { this.error = 'No se pudo consultar la revisión.'; },
    });
  }

  protected nueva(): void {
    void this.router.navigate([], { relativeTo: this.route, queryParams: {} });
  }

  protected nombre(id: string): string {
    return this.nombres.get(id) || id;
  }
}
