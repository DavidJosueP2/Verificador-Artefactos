import { CommonModule } from '@angular/common';
import { Component, DestroyRef, OnInit } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { DateRange } from '@angular/material/datepicker';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { ArrowRight, CalendarDays, ChevronDown, ChevronRight, GitBranch, GitCommitHorizontal, GitPullRequest,
  LucideAngularModule, Package, Workflow, X } from 'lucide-angular';
import { catchError, combineLatest, debounceTime, distinctUntilChanged, EMPTY, exhaustMap, map, switchMap, timer } from 'rxjs';
import { UiPagination } from '../ui/collections';
import { UiCalendar } from '../ui/forms';
import { UiPopover } from '../ui/overlays';
import { UiBadge, UiInput } from '../ui/primitives';
import { AutorPullRequestComponent } from './autor-pull-request.component';
import { DatosPullRequests } from './datos-pull-requests';
import { Actividad, PaginaHistorial, ProyectosApi, errorProyecto, estadoActividad, origenActividad, proyectoActivo } from './proyectos.api';

interface ConsultaHistorial {
  commit: string;
  rama: string;
  desde: string;
  hasta: string;
  pagina: number;
}

type CampoFiltro = 'commit' | 'rama' | 'fechas';

function mismaConsulta(a: ConsultaHistorial, b: ConsultaHistorial): boolean {
  return a.commit === b.commit && a.rama === b.rama && a.desde === b.desde && a.hasta === b.hasta && a.pagina === b.pagina;
}

function fechaTexto(fecha: Date | null | undefined): string {
  if (!fecha) return '';
  return [fecha.getFullYear().toString().padStart(4, '0'), fecha.getMonth() + 1, fecha.getDate()]
    .map(parte => String(parte).padStart(2, '0')).join('-');
}

function fechaLocal(valor: string | null): Date | null {
  if (!valor || !/^\d{4}-\d{2}-\d{2}$/.test(valor)) return null;
  const fecha = new Date(valor + 'T00:00:00');
  return fechaTexto(fecha) === valor ? fecha : null;
}

@Component({
  standalone: true,
  imports: [CommonModule, ReactiveFormsModule, RouterLink, LucideAngularModule, UiPagination, UiCalendar, UiPopover,
    UiBadge, UiInput, AutorPullRequestComponent],
  providers: [DatosPullRequests],
  templateUrl: './proyecto-historial.component.html',
})
export class ProyectoHistorialComponent implements OnInit {
  protected readonly textos = new FormGroup({
    commit: new FormControl('', { nonNullable: true, validators: Validators.pattern(/^\s*[0-9a-fA-F]{0,40}\s*$/) }),
    rama: new FormControl('', { nonNullable: true, validators: Validators.maxLength(255) }),
  });
  protected readonly filtros = [
    { campo: 'commit', nombre: 'Commit', icono: GitCommitHorizontal, ejemplo: 'SHA o prefijo', maximo: 40 },
    { campo: 'rama', nombre: 'Rama', icono: GitBranch, ejemplo: 'Origen o destino', maximo: 255 },
    { campo: 'fechas', nombre: 'Fechas', icono: CalendarDays },
  ] as const;
  protected readonly estado = estadoActividad;
  protected readonly origen = origenActividad;
  protected readonly iconos = { pr: GitPullRequest, servidor: Package, actions: Workflow };
  protected readonly rama = GitBranch;
  protected readonly hacia = ArrowRight;
  protected readonly flechaIngreso = ChevronRight;
  protected readonly desplegar = ChevronDown;
  protected readonly equis = X;
  protected consulta: ConsultaHistorial = { commit: '', rama: '', desde: '', hasta: '', pagina: 1 };
  protected intervalo: DateRange<Date> | null = null;
  private pendiente?: ConsultaHistorial;
  protected resultado?: PaginaHistorial;
  protected cargando = true;
  protected error = '';

  constructor(private api: ProyectosApi, private ruta: ActivatedRoute, private router: Router,
              private destroy: DestroyRef, protected datosPulls: DatosPullRequests) {}

  protected get proyecto() { return proyectoActivo(this.ruta.snapshot).proyecto; }

  protected get paginas(): number {
    return this.resultado ? Math.ceil(this.resultado.total / this.resultado.tamano) : 0;
  }

  protected get filtrado(): boolean {
    return !!(this.consulta.commit || this.consulta.rama || this.consulta.desde || this.consulta.hasta);
  }

  ngOnInit(): void {
    const proyecto = this.ruta.parent;
    if (!proyecto) return;
    this.textos.valueChanges.pipe(debounceTime(300), takeUntilDestroyed(this.destroy))
      .subscribe(() => this.aplicarTexto());
    combineLatest([proyecto.data, this.ruta.queryParamMap]).pipe(
      map(([, params]) => ({ id: this.proyecto?.id, params })),
      distinctUntilChanged((anterior, actual) => anterior.id === actual.id && anterior.params === actual.params),
      switchMap(({ id, params }) => {
        if (!id) return EMPTY;
        const commit = params.get('commit') ?? '';
        const rama = params.get('rama') ?? '';
        const start = fechaLocal(params.get('desde'));
        const end = fechaLocal(params.get('hasta'));
        const solicitada = Number(params.get('pagina'));
        const pagina = Number.isInteger(solicitada) && solicitada > 0 && solicitada <= 2147483647 ? solicitada : 1;
        const nueva = { commit, rama, desde: fechaTexto(start), hasta: fechaTexto(end), pagina };
        const propia = this.pendiente && mismaConsulta(this.pendiente, nueva);
        if (!propia) this.textos.reset({ commit, rama }, { emitEvent: false });
        if (!propia || this.consulta.desde !== nueva.desde || this.consulta.hasta !== nueva.hasta) {
          this.intervalo = start || end ? new DateRange(start, end) : null;
        }
        this.consulta = nueva;
        this.pendiente = undefined;
        this.cargando = true;
        this.error = '';

        const antesDe = end ? new Date(end.valueOf()) : null;
        if (antesDe) antesDe.setDate(antesDe.getDate() + 1);
        const desdeIso = start?.toISOString();
        const antesDeIso = antesDe?.toISOString();
        return timer(0, 5000).pipe(exhaustMap(() => this.api.paginaHistorial(id, pagina, commit, rama, desdeIso, antesDeIso).pipe(
          catchError(e => {
            this.error = errorProyecto(e, 'No se pudo consultar el historial de revisiones.');
            this.cargando = false;
            return EMPTY;
          }),
        )));
      }),
      takeUntilDestroyed(this.destroy),
    ).subscribe(resultado => {
      this.resultado = resultado;
      this.cargando = false;
      this.error = '';
      if (this.proyecto) this.datosPulls.actualizar(this.proyecto.id, resultado.registros);
    });
  }

  protected activo(campo: CampoFiltro): boolean {
    return campo === 'fechas' ? !!(this.consulta.desde || this.consulta.hasta) : !!this.consulta[campo];
  }

  protected aplicarTexto(): void {
    const base = this.pendiente ?? this.consulta;
    const { commit, rama } = this.textos.controls;
    const siguienteCommit = commit.valid ? commit.value.trim() : base.commit;
    const siguienteRama = rama.valid ? rama.value.trim() : base.rama;
    if (siguienteCommit !== base.commit || siguienteRama !== base.rama) {
      this.ir({ ...base, commit: siguienteCommit, rama: siguienteRama, pagina: 1 }, true);
    }
  }

  protected elegirFechas(intervalo: DateRange<Date>, editor: UiPopover): void {
    this.intervalo = intervalo;
    if (!intervalo.end) return;
    this.ir({ ...(this.pendiente ?? this.consulta), desde: fechaTexto(intervalo.start), hasta: fechaTexto(intervalo.end), pagina: 1 });
    editor.close(true);
  }

  protected quitar(campo: CampoFiltro, boton: HTMLButtonElement): void {
    const base = this.pendiente ?? this.consulta;
    if (campo === 'fechas') {
      this.intervalo = null;
      this.ir({ ...base, desde: '', hasta: '', pagina: 1 });
    } else {
      this.textos.controls[campo].reset('', { emitEvent: false });
      this.ir({ ...base, [campo]: '', pagina: 1 });
    }
    boton.focus();
  }

  protected cambiarPagina(pagina: number): void {
    if (pagina !== this.resultado?.pagina) this.ir({ ...(this.pendiente ?? this.consulta), pagina });
  }

  protected identificar(_: number, revision: Actividad): string { return revision.tipo + ':' + revision.id; }

  private ir(nueva: ConsultaHistorial, replaceUrl = false): void {
    if (mismaConsulta(this.pendiente ?? this.consulta, nueva)) return;
    this.pendiente = nueva;
    const { commit, rama, desde, hasta, pagina } = nueva;
    void this.router.navigate([], { relativeTo: this.ruta, replaceUrl, queryParams: {
      commit: commit || null, rama: rama || null, desde: desde || null, hasta: hasta || null, pagina: pagina > 1 ? pagina : null,
    } }).then(navego => {
      if (!navego && this.pendiente === nueva) this.pendiente = undefined;
    });
  }
}
