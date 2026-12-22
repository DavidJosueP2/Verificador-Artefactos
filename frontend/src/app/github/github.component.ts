import { CommonModule } from '@angular/common';
import { HttpClient, HttpErrorResponse, HttpHeaders } from '@angular/common/http';
import { Component, DestroyRef, OnInit } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { catchError, EMPTY, exhaustMap, finalize, Subscription, timer } from 'rxjs';
import { UiBadge, UiButton } from '../ui/primitives';

interface Conexion {
  habilitado: boolean;
  usuario: string | null;
  instalar: string | null;
}

interface Repositorio {
  id: number;
  instalacion: number;
  nombre: string;
  privado: boolean;
  administra: boolean;
}

interface Workflow {
  id: number;
  nombre: string;
  ruta: string;
}

interface Proyecto {
  id: string;
  nombre: string;
  nombreRepositorio: string;
  workflow: number;
  patronArtefacto: string;
  activo: boolean;
  comando: string | null;
  salidas: string | null;
}

interface Ejecucion {
  id: string;
  run: number;
  intento: number;
  estado: string;
  entrega?: string;
  conclusion?: string;
}

interface Construccion {
  id: string;
  revision: string;
  referencia: string;
  pr: number | null;
  estado: string;
  entrega?: string;
  bitacora?: string;
  mensaje?: string;
  creadaEn: string;
}

@Component({
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink, UiButton, UiBadge],
  templateUrl: './github.component.html',
  styleUrls: ['./github.component.scss'],
})
export class GithubComponent implements OnInit {
  protected readonly api = '/verificador-artefactos/api/github';
  protected readonly estados: Record<string, string> = {
    PENDIENTE: 'Pendiente', ESPERA_REVISION: 'Verificando', PUBLICAR: 'Publicando',
    TERMINADA: 'Publicada', FALLIDA: 'Fallida', neutral: 'Preliminar', failure: 'Refutado',
    success: 'Satisface el perfil', cancelled: 'Cancelada', action_required: 'Requiere atención',
    EN_COLA: 'En cola', COMPILANDO: 'Compilando', RECIBIENDO: 'Recibiendo entrega',
    VERIFICANDO: 'Verificando', COMPLETADA: 'Completada',
  };

  protected conexion?: Conexion;
  protected repositorios: Repositorio[] = [];
  protected workflows: Workflow[] = [];
  protected proyectos: Proyecto[] = [];
  protected ejecuciones: Ejecucion[] = [];
  protected construcciones: Construccion[] = [];
  protected repositorio?: Repositorio;
  protected workflow?: number;
  protected proyecto?: Proyecto;
  protected nombre = '';
  protected patronArtefacto = 'eeasa-entrega-{intento}';
  protected modo: 'servidor' | 'actions' = 'servidor';
  protected comando = '';
  protected salidas = '';
  protected lanzando = false;
  protected error = '';
  protected aviso = '';
  protected cargando = false;
  protected cargandoWorkflows = false;
  private seguimiento?: Subscription;
  private consultaWorkflows?: Subscription;
  private headers = new HttpHeaders({ 'X-Verificador-Operacion': '1' });

  constructor(private http: HttpClient, private ruta: ActivatedRoute, private destroy: DestroyRef) {}

  ngOnInit(): void {
    const estado = this.ruta.snapshot.queryParamMap.get('conexion');
    if (estado) this.aviso = estado === 'cancelada' ? 'La autorización caducó o fue cancelada.' : 'GitHub no pudo autorizar la cuenta.';
    this.http.get<Conexion>(this.api + '/estado').pipe(takeUntilDestroyed(this.destroy)).subscribe({
      next: (estado) => {
        this.conexion = estado;
        if (estado.usuario) this.actualizar();
      },
      error: () => this.error = 'No se pudo consultar la integración.',
    });
  }

  protected actualizar(): void {
    this.error = '';
    this.cargando = true;
    this.http.get<Repositorio[]>(this.api + '/repositorios').pipe(
      takeUntilDestroyed(this.destroy), finalize(() => this.cargando = false),
    ).subscribe({
      next: (repositorios) => this.repositorios = repositorios,
      error: (error: HttpErrorResponse) => this.mostrarError(error),
    });
    this.actualizarProyectos();
  }

  protected elegir(repo?: Repositorio): void {
    this.consultaWorkflows?.unsubscribe();
    this.workflows = [];
    this.workflow = undefined;
    if (repo?.id !== this.repositorio?.id) {
      this.comando = '';
      this.salidas = '';
      this.patronArtefacto = 'eeasa-entrega-{intento}';
    }
    this.repositorio = repo;
    if (!repo) return;
    this.nombre = repo.nombre.split('/').pop() ?? repo.nombre;
    if (this.modo === 'actions') this.cargarWorkflows(repo);
  }

  protected cambiarModo(modo: 'servidor' | 'actions'): void {
    this.modo = modo;
    this.consultaWorkflows?.unsubscribe();
    if (modo === 'actions' && this.repositorio) this.cargarWorkflows(this.repositorio);
  }

  private cargarWorkflows(repo: Repositorio): void {
    this.cargandoWorkflows = true;
    this.consultaWorkflows = this.http.get<Workflow[]>(this.api + '/repositorios/' + repo.instalacion + '/' + repo.id + '/workflows')
      .pipe(takeUntilDestroyed(this.destroy), finalize(() => this.cargandoWorkflows = false))
      .subscribe({
        next: (workflows) => this.workflows = workflows,
        error: (error: HttpErrorResponse) => this.mostrarError(error),
      });
  }

  protected vincular(): void {
    const repo = this.repositorio;
    if (!repo || !this.nombre.trim() || this.cargando || (this.modo === 'actions' && !this.workflow)
      || (this.modo === 'servidor' && (!this.comando.trim() || !this.salidas.trim()))) return;
    this.error = '';
    this.cargando = true;
    this.http.post<Proyecto>(this.api + '/proyectos', {
      instalacion: repo.instalacion, repositorio: repo.id, workflow: this.workflow,
      nombre: this.nombre, patronArtefacto: this.patronArtefacto,
      comando: this.modo === 'servidor' ? this.comando : null,
      salidas: this.modo === 'servidor' ? this.salidas : null,
    }, { headers: this.headers }).pipe(takeUntilDestroyed(this.destroy), finalize(() => this.cargando = false)).subscribe({
      next: (proyecto) => {
        this.aviso = proyecto.comando ? 'Proyecto guardado. Puedes compilar ahora o iniciar desde un pull request.'
          : 'Repositorio vinculado al workflow seleccionado.';
        this.actualizarProyectos();
        this.ver(proyecto);
      },
      error: (error: HttpErrorResponse) => this.mostrarError(error),
    });
  }

  protected pausar(proyecto: Proyecto): void {
    this.http.post(this.api + '/proyectos/' + proyecto.id + '/pausar', null, { headers: this.headers })
      .pipe(takeUntilDestroyed(this.destroy)).subscribe({
        next: () => {
          this.aviso = 'Proyecto pausado.';
          if (this.proyecto?.id === proyecto.id) this.proyecto = { ...proyecto, activo: false };
          this.actualizarProyectos();
        },
        error: (error: HttpErrorResponse) => this.mostrarError(error),
      });
  }

  protected desconectar(): void {
    this.http.post(this.api + '/desconectar', null, { headers: this.headers })
      .pipe(takeUntilDestroyed(this.destroy)).subscribe({
        next: () => {
          this.seguimiento?.unsubscribe();
          this.consultaWorkflows?.unsubscribe();
          if (this.conexion) this.conexion.usuario = null;
          this.repositorios = [];
          this.proyectos = [];
          this.ejecuciones = [];
          this.construcciones = [];
          this.proyecto = undefined;
          this.repositorio = undefined;
          this.workflow = undefined;
          this.aviso = 'Sesión cerrada. Las vinculaciones activas siguen revisando compilaciones.';
        },
        error: (error: HttpErrorResponse) => this.mostrarError(error),
      });
  }

  protected ver(proyecto: Proyecto): void {
    this.proyecto = proyecto;
    this.ejecuciones = [];
    this.construcciones = [];
    this.seguimiento?.unsubscribe();
    if (proyecto.comando) {
      this.seguimiento = timer(0, 4000).pipe(
        exhaustMap(() => this.http.get<Construccion[]>(this.api + '/proyectos/' + proyecto.id + '/construcciones')
          .pipe(catchError(error => { this.mostrarError(error); return EMPTY; }))),
        takeUntilDestroyed(this.destroy),
      ).subscribe((registros) => this.construcciones = registros);
      return;
    }
    this.seguimiento = timer(0, 5000).pipe(
      exhaustMap(() => this.http.get<Ejecucion[]>(this.api + '/proyectos/' + proyecto.id + '/ejecuciones')
        .pipe(catchError(error => { this.mostrarError(error); return EMPTY; }))),
      takeUntilDestroyed(this.destroy),
    ).subscribe((ejecuciones) => this.ejecuciones = ejecuciones);
  }

  protected editar(proyecto: Proyecto): void {
    const repo = this.repositorios.find(r => r.nombre === proyecto.nombreRepositorio);
    if (!repo) return;
    this.modo = proyecto.comando ? 'servidor' : 'actions';
    this.elegir(repo);
    this.nombre = proyecto.nombre;
    this.comando = proyecto.comando || '';
    this.salidas = proyecto.salidas || '';
    this.patronArtefacto = proyecto.patronArtefacto;
    this.workflow = proyecto.workflow || undefined;
    document.getElementById('configurar-proyecto')?.scrollIntoView({ block: 'start' });
  }

  protected compilar(proyecto: Proyecto): void {
    if (this.lanzando) return;
    this.lanzando = true;
    this.error = '';
    this.http.post(this.api + '/proyectos/' + proyecto.id + '/construcciones', null, { headers: this.headers })
      .pipe(takeUntilDestroyed(this.destroy), finalize(() => this.lanzando = false)).subscribe({
        next: () => {
          this.aviso = 'Compilación en cola para el constructor del servidor.';
          if (this.proyecto?.id !== proyecto.id) this.ver(proyecto);
        },
        error: (error: HttpErrorResponse) => this.mostrarError(error),
      });
  }

  protected etiqueta(estado: string): string {
    return this.estados[estado] ?? estado;
  }

  private actualizarProyectos(): void {
    this.http.get<Proyecto[]>(this.api + '/proyectos').pipe(takeUntilDestroyed(this.destroy)).subscribe({
      next: (proyectos) => {
        this.proyectos = proyectos;
        if (this.proyecto) this.proyecto = proyectos.find(p => p.id === this.proyecto?.id);
      },
      error: (error: HttpErrorResponse) => this.mostrarError(error),
    });
  }

  private mostrarError(error: HttpErrorResponse): void {
    this.error = error.status === 401 ? 'Tu sesión caducó. Vuelve a conectar GitHub.'
      : error.error?.mensaje || 'No pudimos completar la operación con GitHub.';
  }
}
