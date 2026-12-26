import { Entorno, Requisitos, estadosEntorno, iconoEntorno, nombreEntorno, recomendar } from './entornos';
import { CommonModule } from '@angular/common';
import { Component, DestroyRef, OnInit } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { ExternalLink, LucideAngularModule, Plus, RefreshCw, Trash2 } from 'lucide-angular';
import { finalize, of, Subscription, switchMap } from 'rxjs';
import { UiButton, UiInput } from '../ui/primitives';
import { VolverComponent } from '../ui/volver.component';
import { UiOption, UiSelect } from '../ui/select.component';
import { Componente, ConexionGithub, Proyecto, ProyectosApi, RepositorioGithub, autorizarGithub, avisoConexion, errorProyecto, proyectoActivo } from './proyectos.api';

@Component({
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink, LucideAngularModule, UiButton, UiInput, UiSelect, VolverComponent],
  templateUrl: './proyecto-formulario.component.html',
})
export class ProyectoFormularioComponent implements OnInit {
  protected readonly agregar = Plus;
  protected readonly externo = ExternalLink;
  protected readonly recargar = RefreshCw;
  protected readonly quitar = Trash2;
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
  protected errorRepositorios = '';
  protected errorEntornos = '';
  protected cargando = false;
  protected cargandoEntornos = false;
  protected guardando = false;
  protected entornos: Entorno[] = [];
  protected requisitos: Requisitos = { archivos: [] };
  protected detectando = false;
  private opcionesEntornoCache?: { entornos: Entorno[]; recomendado: string; opciones: UiOption[] };
  private deteccion?: Subscription;
  protected partes: Componente[] = [];
  private parteSeleccionada?: Componente;
  private manual = new Set<Componente>();

  private agregarParte(nombre = '', directorio = '', comando = '', salidas = ''): Componente {
    const parte = {nombre, directorio, comando, salidas, entorno:''};
    this.partes.push(parte);
    this.recomendar(parte);
    return parte;
  }

  protected get parteActiva(): Componente | undefined {
    return this.parteSeleccionada && this.partes.includes(this.parteSeleccionada)
      ? this.parteSeleccionada : this.partes[0];
  }

  protected seleccionarParte(parte: Componente): void {
    this.parteSeleccionada = parte;
  }

  protected nuevaParte(): void {
    if (this.partes.length >= 12) return;
    this.parteSeleccionada = this.agregarParte();
  }

  protected quitarParte(parte: Componente): void {
    const indice = this.partes.indexOf(parte);
    if (indice < 0 || this.partes.length <= 1) return;
    this.partes.splice(indice, 1);
    this.manual.delete(parte);
    this.parteSeleccionada = this.partes[Math.min(indice, this.partes.length - 1)];
  }

  protected parteCompleta(parte: Componente): boolean {
    return Boolean(parte.nombre.trim() && parte.entorno && parte.comando.trim() && parte.salidas.trim());
  }

  protected sugerencia(c: Componente) {
    const raiz = c.directorio.trim();
    const workspace = c.comando.match(/--workspace[= ]+([\w/-]+)/)?.[1];
    const archivos = this.requisitos.archivos.filter(a => {
      const dir = a.ruta.split('/').slice(0,-1).join('/');
      return dir === raiz || dir === workspace || (!dir && (/^(?:\.nvmrc|\.node-version)$/.test(a.ruta) ||
        (a.ruta==='.java-version' && /\b(mvnw?|gradlew?)\b/.test(c.comando))));
    });
    return recomendar(this.entornos,{...this.requisitos,archivos},c.comando);
  }

  protected opcionesEntorno(sugerido: string): UiOption[] {
    const recomendado = this.repositorio && !this.cargando && !this.detectando ? sugerido : '';
    if (this.opcionesEntornoCache?.entornos !== this.entornos || this.opcionesEntornoCache.recomendado !== recomendado) {
      this.opcionesEntornoCache = {
        entornos: this.entornos,
        recomendado,
        opciones: this.entornos.map(e => ({
          value: e.id,
          label: nombreEntorno(e) + (e.id === recomendado ? ' · Recomendado' : '') + (e.activo ? ' · ' + estadosEntorno[e.estado] : ''),
          icono: iconoEntorno(e),
        })),
      };
    }
    return this.opcionesEntornoCache.opciones;
  }

  protected elegir(c: Componente, id: string): void {
    if (id) this.manual.add(c);
    else this.manual.delete(c);
    c.entorno = id || this.sugerencia(c).id;
  }

  protected recomendar(parte?: Componente): void {
    for (const c of parte ? [parte] : this.partes)
      if (!this.manual.has(c)) c.entorno = this.sugerencia(c).id;
  }

  protected propuesta = false;

  private separarAnterior(): void {
    if (!this.proyecto || this.proyecto.componentes || this.partes.length!==1 ||
        this.partes[0].comando!==this.comando || this.partes[0].salidas!==this.salidas || this.partes[0].directorio) return;
    const npm = 'npm ci --offline --no-audit --no-fund && npm run build';
    const rutas = this.salidas.split('\n');
    if (this.comando===npm && rutas.length===2 && ['apps/api/dist','apps/web/dist'].every(r => rutas.includes(r))) {
      this.partes=[];
      for (const ruta of rutas) this.agregarParte(ruta.split('/')[1],'', npm+' --workspace '+ruta.slice(0,-5),ruta);
    } else {
      const pasos = this.comando.split(/\)\s*&&\s*\(/).map(s => s.replace(/^\(|\)$/g,'').match(/^cd ([\w/-]+) && ([^()]+)$/));
      if (pasos.length<2 || pasos.some(p => !p || !rutas.some(r => r.startsWith(p[1]+'/'))) ||
          rutas.some(r => pasos.filter(p => p && r.startsWith(p[1]+'/')).length!==1)) return;
      this.partes=[];
      for (const p of pasos) if (p) this.agregarParte(p[1].split('/').pop(),p[1],p[2],
        rutas.filter(r => r.startsWith(p[1]+'/')).map(r => r.slice(p[1].length+1)).join('\n'));
    }
    this.propuesta=true;
  }

  protected detectarPartes(): void {
    this.partes = [];
    this.parteSeleccionada = undefined;
    this.manual.clear();
    const rutas = this.requisitos.archivos.map(a => a.ruta);
    const raizNpm = rutas.includes('package.json');
    const carpetas = new Set(rutas.filter(r => /\/(pom\.xml|build\.gradle(\.kts)?|package\.json)$/.test(r))
      .map(r => r.split('/').slice(0,-1).join('/')).filter(d => /(^|\/)(backend|frontend|api|web|client|server)$/i.test(d)));
    for (const d of carpetas) {
      const java = rutas.some(r => r.startsWith(d+'/') && /pom.xml|build.gradle/.test(r));
      const workspace = raizNpm && !java && d.startsWith('apps/');
      const salidas = this.salidas.split('\n').filter(r => r.startsWith(d+'/')).map(r => workspace ? r : r.slice(d.length+1)).join('\n');
      const nombre = d.split('/').pop()!;
      this.agregarParte(nombre,workspace ? '' : d, workspace ?
        'npm ci --offline --no-audit --no-fund && npm run build --workspace '+d :
        java ? (rutas.includes(d+'/pom.xml') ? 'mvn -B -o -DskipTests package' : 'gradle --offline build') :
        'npm ci --offline --no-audit --no-fund && npm run build',salidas);
    }
    if (!this.partes.length) this.agregarParte('Aplicación','',this.comando,this.salidas);
  }

  protected get valido(): boolean {
    return !!this.partes.length && this.partes.every(c => this.parteCompleta(c));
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
      next: datos => { this.requisitos = datos;
        if (!this.proyecto && this.partes.length===1 && this.partes[0].nombre==='Aplicación' && !this.partes[0].comando && !this.partes[0].directorio && !this.partes[0].salidas && !this.manual.size) this.detectarPartes();
        this.recomendar(); },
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
      if (p.componentes?.length) {
        this.partes = p.componentes.map(c => ({...c}));
        this.manual = new Set(this.partes);
      } else if (p.comando) {
        this.agregarParte('Aplicación','',p.comando,p.salidas ?? '');
        if (p.entorno?.startsWith('node')) this.elegir(this.partes[0],p.entorno);
      }
      this.nombre = p.nombre;
      this.rutaIcono = p.rutaIcono ?? '';
      this.comando = p.comando ?? '';
      this.salidas = p.salidas ?? '';
      this.patronArtefacto = p.patronArtefacto;
      this.modo = p.comando ? 'servidor' : 'actions';
      this.workflow = p.workflow || undefined;
    }
    if (!this.partes.length) this.agregarParte("Aplicación");
    this.separarAnterior();
    this.cargarEntornos();
    this.cargar();
  }

  protected get autorizar(): string { return autorizarGithub(this.router.url); }
  protected get volver(): string { return this.proyecto ? '/proyectos/' + this.proyecto.id : '/proyectos'; }

  protected cargarEntornos(): void {
    if (this.cargandoEntornos) return;
    this.errorEntornos = '';
    this.cargandoEntornos = true;
    this.api.entornos().pipe(
      takeUntilDestroyed(this.destroy), finalize(() => this.cargandoEntornos = false),
    ).subscribe({
      next: catalogo => { this.entornos = catalogo.entornos.filter(e => !e.jdk || !e.nodo); this.recomendar(); },
      error: () => this.errorEntornos = 'No se pudo cargar el catálogo de entornos.',
    });
  }

  protected cargar(): void {
    if (this.cargando) return;
    this.errorRepositorios = '';
    this.cargando = true;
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
      error: e => this.errorRepositorios = errorProyecto(e, 'No se pudieron cargar los repositorios.'),
    });
  }

  protected elegirRepositorio(id: number | null): void {
    if (this.proyecto) return;
    const repo = this.repositorios.find(r => r.id === id && r.administra);
    if (repo?.id === this.repositorio?.id) return;
    const anterior = this.repositorio;
    this.repositorio = repo;
    if (!this.nombre.trim() || anterior && this.nombre === anterior.nombre.split('/').pop()) {
      this.nombre = repo?.nombre.split('/').pop() ?? '';
    }
    if (anterior) {
      this.manual.clear();
      this.partes = [];
      this.parteSeleccionada = undefined;
      this.agregarParte('Aplicación');
      this.rutaIcono = '';
    }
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
      (this.modo === 'servidor' ? this.valido && !this.detectando : this.workflow && !this.cargandoWorkflows));
  }

  protected guardar(): void {
    const repo = this.repositorio;
    if (!repo || !this.puedeGuardar) return;
    this.guardando = true;
    this.error = '';
    this.api.guardar({
      repositorio: repo.id, instalacion: repo.instalacion, nombre: this.nombre,
      workflow: this.workflow, patronArtefacto: this.patronArtefacto,
      comando: null, salidas: null,
      componentes: this.modo === 'servidor' ? this.partes : undefined,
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
