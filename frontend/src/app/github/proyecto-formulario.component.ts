import { Entorno, Requisitos, estadosEntorno, nombreEntorno, recomendar } from './entornos';
import { CommonModule } from '@angular/common';
import { Component, DestroyRef, OnInit } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { LucideAngularModule, Plus } from 'lucide-angular';
import { finalize, of, Subscription, switchMap } from 'rxjs';
import { UiButton, UiInput } from '../ui/primitives';
import { VolverComponent } from '../ui/volver.component';
import { UiOption, UiSelect } from '../ui/select.component';
import { ConexionGithub, Proyecto, ProyectosApi, RepositorioGithub, autorizarGithub, avisoConexion, errorProyecto, proyectoActivo } from './proyectos.api';

@Component({
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink, LucideAngularModule, UiButton, UiInput, UiSelect, VolverComponent],
  templateUrl: './proyecto-formulario.component.html',
})
export class ProyectoFormularioComponent implements OnInit {
  protected readonly agregar = Plus;
  protected conexion?: ConexionGithub;
  protected proyecto?: Proyecto;
  protected get instalacion(): string | null {
    return this.proyecto ? this.api.administrarInstalacion(this.proyecto.id) : this.conexion?.instalar ?? null;
  }
  protected repositorio?: RepositorioGithub;
  protected opcionesRepositorio: UiOption<number>[] = [];
  protected opcionesWorkflow: UiOption<number>[] = [];
  protected workflow?: number;
  protected nombre = '';
  protected rutaIcono = '';
  protected comando = '';
  protected salidas = '';
  protected patronArtefacto = 'eeasa-entrega-{intento}';
  protected modo: 'servidor' | 'actions' = 'servidor';
  protected aviso = '';
  protected error = '';
  protected cargando = false;
  protected guardando = false;
  protected entornos: Entorno[] = [];
  protected entorno = '';
  protected requisitos: Requisitos = { archivos: [] };
  protected recomendacion = recomendar([],this.requisitos,'');
  protected detectando = false;
  protected readonly nombreEntorno = nombreEntorno;
  protected readonly estadosEntorno = estadosEntorno;
  private deteccion?: Subscription;
  private manual = false;

  protected elegirEntorno(id: string): void {
    this.manual = !!id;
    this.entorno = id || this.recomendacion.id;
  }

  protected recomendar(comando = this.comando): void {
    this.recomendacion = recomendar(this.entornos, this.requisitos, comando);
    if (!this.manual) this.entorno = this.recomendacion.id;
  }

  private detectar(): void {
    this.deteccion?.unsubscribe();
    this.detectando = false;
    const repo = this.repositorio;
    if (!repo || this.modo !== 'servidor') return;
    this.detectando = true;
    this.requisitos = {archivos: []};
    this.deteccion = this.api.requisitos(repo).pipe(
      takeUntilDestroyed(this.destroy), finalize(() => this.detectando = false),
    ).subscribe({
      next: datos => { this.requisitos = datos; this.recomendar(); },
      error: () => { this.requisitos = {archivos: [], parcial:true}; this.recomendar(); },
    });
  }
  protected cargandoWorkflows = false;
  private repositorios: RepositorioGithub[] = [];
  private consultaWorkflows?: Subscription;

  constructor(private api: ProyectosApi, private ruta: ActivatedRoute,
              private router: Router, private destroy: DestroyRef) {}

  ngOnInit(): void {
    this.proyecto = proyectoActivo(this.ruta.snapshot).proyecto;
    this.aviso = avisoConexion(this.ruta.snapshot.queryParamMap.get('conexion'));
    if (this.proyecto) {
      const p = this.proyecto;
      this.entorno = p.entorno ?? '';
      this.manual = !!p.entorno;
      this.nombre = p.nombre;
      this.rutaIcono = p.rutaIcono ?? '';
      this.comando = p.comando ?? '';
      this.salidas = p.salidas ?? '';
      this.patronArtefacto = p.patronArtefacto;
      this.modo = p.comando ? 'servidor' : 'actions';
      this.workflow = p.workflow || undefined;
    }
    this.cargar();
  }

  protected get autorizar(): string { return autorizarGithub(this.router.url); }
  protected get volver(): string { return this.proyecto ? '/proyectos/' + this.proyecto.id : '/proyectos'; }

  protected cargar(): void {
    if (this.cargando) return;
    this.error = '';
    this.cargando = true;
    this.api.entornos().pipe(takeUntilDestroyed(this.destroy)).subscribe({
      next: catalogo => { this.entornos = catalogo.entornos; this.recomendar(); },
      error: () => this.error = 'No se pudo cargar el catálogo de entornos. Vuelve a actualizar.',
    });
    this.api.conexion().pipe(
      switchMap(conexion => {
        this.conexion = conexion;
        return conexion.usuario ? this.api.repositorios() : of([]);
      }),
      takeUntilDestroyed(this.destroy), finalize(() => this.cargando = false),
    ).subscribe({
      next: repositorios => {
        this.repositorios = repositorios;
        this.opcionesRepositorio = repositorios.map(repo => ({
          value: repo.id,
          label: repo.nombre + (repo.privado ? ' · privado' : '') + (repo.administra ? '' : ' · requiere administración'),
          disabled: !repo.administra,
        }));
        const id = this.proyecto?.repositorio ?? this.repositorio?.id;
        this.repositorio = repositorios.find(repo => repo.id === id && repo.administra);
        this.detectar();
        this.actualizarWorkflows();
      },
      error: e => this.error = errorProyecto(e, 'No se pudieron cargar los repositorios.'),
    });
  }

  protected elegirRepositorio(id: number | null): void {
    if (this.proyecto) return;
    const repo = this.repositorios.find(r => r.id === id && r.administra);
    if (repo?.id === this.repositorio?.id) return;
    this.manual = false;
    this.entorno = '';
    this.repositorio = repo;
    this.nombre = repo?.nombre.split('/').pop() ?? '';
    this.rutaIcono = '';
    this.workflow = undefined;
    this.comando = '';
    this.salidas = '';
    this.patronArtefacto = 'eeasa-entrega-{intento}';
    this.detectar();
    this.actualizarWorkflows();
  }

  protected cambiarModo(modo: 'servidor' | 'actions'): void {
    this.modo = modo;
    this.detectar();
    this.actualizarWorkflows();
  }

  protected get puedeGuardar(): boolean {
    return Boolean(this.repositorio && this.nombre.trim() && !this.guardando && !this.cargando &&
      (this.modo === 'servidor' ? this.entorno && (!this.detectando || this.manual) && this.comando.trim() && this.salidas.trim() : this.workflow && !this.cargandoWorkflows));
  }

  protected guardar(): void {
    const repo = this.repositorio;
    if (!repo || !this.puedeGuardar) return;
    this.guardando = true;
    this.error = '';
    this.api.guardar({
      repositorio: repo.id, instalacion: repo.instalacion, nombre: this.nombre,
      workflow: this.workflow, patronArtefacto: this.patronArtefacto,
      comando: this.modo === 'servidor' ? this.comando : null,
      entorno: this.modo === 'servidor' ? this.entorno : null,
      salidas: this.modo === 'servidor' ? this.salidas : null,
      rutaIcono: this.rutaIcono.trim() || null,
    }).pipe(takeUntilDestroyed(this.destroy), finalize(() => this.guardando = false)).subscribe({
      next: proyecto => void this.router.navigate(proyecto.comando
        ? ['/proyectos', proyecto.id, 'autorizacion'] : ['/proyectos', proyecto.id]),
      error: e => this.error = errorProyecto(e, 'No se pudo guardar el proyecto.'),
    });
  }

  protected pausar(): void {
    if (!this.proyecto || this.guardando) return;
    this.guardando = true;
    this.error = '';
    this.api.pausar(this.proyecto.id).pipe(
      takeUntilDestroyed(this.destroy), finalize(() => this.guardando = false),
    ).subscribe({
      next: () => void this.router.navigateByUrl(this.volver),
      error: e => this.error = errorProyecto(e, 'No se pudo pausar el proyecto.'),
    });
  }

  private actualizarWorkflows(): void {
    this.consultaWorkflows?.unsubscribe();
    this.opcionesWorkflow = [];
    const repo = this.repositorio;
    if (!repo || this.modo !== 'actions') return;
    this.cargandoWorkflows = true;
    this.consultaWorkflows = this.api.workflows(repo).pipe(
      takeUntilDestroyed(this.destroy), finalize(() => this.cargandoWorkflows = false),
    ).subscribe({
      next: workflows => this.opcionesWorkflow = workflows.map(w => ({ value: w.id, label: w.nombre })),
      error: e => this.error = errorProyecto(e, 'No se pudieron consultar los workflows.'),
    });
  }
}
