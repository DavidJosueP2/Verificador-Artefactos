import { Entorno, Requisitos, estadosEntorno, iconoEntorno, nombreEntorno, recomendar } from './entornos';
import { CommonModule } from '@angular/common';
import { Component, DestroyRef, OnInit } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { ExternalLink, LucideAngularModule, Plus, RefreshCw, Trash2 } from 'lucide-angular';
import { finalize, of, Subscription, switchMap } from 'rxjs';
import { BadgeVariant, UiBadge, UiButton, UiInput } from '../ui/primitives';
import { VolverComponent } from '../ui/volver.component';
import { UiOption, UiSelect } from '../ui/select.component';
import { Componente, ConexionGithub, Proyecto, ProyectosApi, RepositorioGithub, autorizarGithub, avisoConexion, errorProyecto, proyectoActivo } from './proyectos.api';
import { detectarCompilacion, nombresValidos, PropuestaCompilacion, validarRutasComponentes } from './deteccion-compilacion';

interface ComprobacionPrevia {
  nombre: string;
  estado: string;
  variante: BadgeVariant;
  detalle: string;
}

@Component({
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink, LucideAngularModule, UiBadge, UiButton, UiInput, UiSelect, VolverComponent],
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
  protected sugerencias: PropuestaCompilacion[] = [];
  protected detectando = false;
  protected deteccionCompleta = false;
  protected errorDeteccion = '';
  protected estadoFirma?: string;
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
    return Boolean(parte.nombre.trim() && parte.entorno && parte.comando.trim() && parte.comando.length <= 2000 &&
      !parte.comando.includes('\0') && parte.salidas.trim());
  }

  protected sugerencia(c: Componente) {
    const raiz = c.directorio.trim();
    const propuesta = this.propuestaParte(c);
    const ruta = propuesta?.raiz ?? c.comando.match(/--workspace[= ]+([\w/.-]+)/)?.[1];
    const workspace = ruta && raiz && !ruta.startsWith(raiz + '/') && ruta !== raiz ? raiz + '/' + ruta : ruta;
    const archivos = this.requisitos.archivos.filter(a => {
      if (propuesta?.manifiesto.endsWith('package.json') && a.herramienta) return false;
      if (propuesta?.manifiesto.endsWith('pom.xml') && a.herramienta === 'Gradle') return false;
      if (propuesta?.manifiesto.includes('build.gradle') && a.herramienta === 'Maven') return false;
      const dir = a.ruta.split('/').slice(0,-1).join('/');
      return dir === raiz || dir === workspace || (!dir && (/^(?:\.nvmrc|\.node-version)$/.test(a.ruta) ||
        (a.ruta==='.java-version' && /\b(mvnw?|gradlew?)\b/.test(c.comando))));
    });
    return recomendar(this.entornos,{...this.requisitos,archivos},c.comando);
  }

  protected propuestaParte(c: Componente): PropuestaCompilacion | undefined {
    const compatibles = this.sugerencias.filter(p => p.directorio === c.directorio.trim());
    return compatibles.find(p => p.nombre === c.nombre.trim()) ??
      compatibles.find(p => p.comando && p.comando === c.comando.trim()) ??
      (compatibles.length === 1 ? compatibles[0] : undefined);
  }

  protected aplicarComando(c: Componente): void {
    const p = this.propuestaParte(c);
    if (p?.comando) { c.comando = p.comando; this.recomendar(c); }
  }

  protected aplicarSalidas(c: Componente): void {
    const p = this.propuestaParte(c);
    if (p?.salidas) c.salidas = p.salidas;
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
    for (const p of this.sugerencias.slice(0, 12)) {
      const anteriores = this.proyecto && (p.raiz || this.sugerencias.length === 1) ? this.salidas.split('\n')
        .filter(r => r.trim() && (!p.raiz || r.startsWith(p.raiz + '/')))
        .map(r => p.directorio && r.startsWith(p.directorio + '/') ? r.slice(p.directorio.length + 1) : r).join('\n') : '';
      this.agregarParte(p.nombre, p.directorio, p.comando, anteriores || p.salidas);
    }
    if (!this.partes.length) this.agregarParte('Aplicación','',this.comando,this.salidas);
  }

  protected get valido(): boolean {
    return nombresValidos(this.partes) && this.partes.every(c => this.parteCompleta(c)) && !validarRutasComponentes(this.partes);
  }

  protected detectar(): void {
    this.deteccion?.unsubscribe();
    this.detectando = false;
    this.deteccionCompleta = false;
    this.errorDeteccion = '';
    this.requisitos = {archivos: []};
    this.sugerencias = [];
    const repo = this.repositorio;
    if (!repo || this.modo !== 'servidor') return;
    this.detectando = true;
    this.deteccion = this.api.requisitos(repo).pipe(
      takeUntilDestroyed(this.destroy), finalize(() => this.detectando = false),
    ).subscribe({
      next: datos => { this.requisitos = datos; this.deteccionCompleta = true;
        this.sugerencias = detectarCompilacion(datos);
        if (!this.proyecto && this.partes.length===1 && this.partes[0].nombre==='Aplicación' && !this.partes[0].comando && !this.partes[0].directorio && !this.partes[0].salidas && !this.manual.size) this.detectarPartes();
        this.recomendar(); },
      error: () => { this.requisitos = {archivos: [], parcial:true}; this.errorDeteccion = 'No se pudieron consultar los manifiestos del repositorio.'; this.recomendar(); },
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
      if (p.comando) this.api.estadoAutorizacion(p.id).pipe(takeUntilDestroyed(this.destroy)).subscribe({
        next: estado => this.estadoFirma = estado.estado, error: () => {},
      });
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
      (this.modo === 'servidor' ? this.valido && !this.detectando : !this.cargandoWorkflows &&
        this.opcionesWorkflow.some(w => w.value === this.workflow) && /^[a-zA-Z0-9._-]{1,80}\{intento\}$/.test(this.patronArtefacto)));
  }

  protected identificarPaso(_: number, paso: ComprobacionPrevia): string { return paso.nombre; }

  protected get validacionPrevia(): ComprobacionPrevia[] {
    const paso = (nombre: string, estado: string, variante: BadgeVariant, detalle: string): ComprobacionPrevia => ({ nombre, estado, variante, detalle });
    const filas = [paso('Repositorio', !this.repositorio ? 'Pendiente' : this.detectando ? 'Consultando' : this.errorDeteccion && this.modo === 'servidor' ? 'Revisar' : 'Accesible',
      !this.repositorio ? 'secondary' : this.detectando ? 'info' : this.errorDeteccion && this.modo === 'servidor' ? 'warning' : 'success',
      this.repositorio ? this.repositorio.nombre : 'Selecciona un repositorio con permisos de administración.')];
    if (this.modo === 'actions') {
      const workflow = this.opcionesWorkflow.find(w => w.value === this.workflow);
      filas.push(paso('Workflow', workflow ? 'Configurado' : 'Pendiente', workflow ? 'success' : 'secondary', workflow?.label ?? 'Selecciona un workflow activo.'));
      const patronValido = /^[a-zA-Z0-9._-]{1,80}\{intento\}$/.test(this.patronArtefacto);
      filas.push(paso('Artefacto', patronValido ? 'Configurado' : 'Revisar', patronValido ? 'success' : 'warning',
        patronValido ? 'El nombre se comprobará cuando GitHub publique la entrega.' : 'El patrón debe terminar en {intento}.'));
      return filas;
    }
    filas.push(paso('Manifiestos', this.detectando ? 'Consultando' : this.errorDeteccion ? 'Revisar' : this.deteccionCompleta ? this.requisitos.parcial ? 'Parcial' : this.requisitos.archivos.length ? 'Consultados' : 'Sin manifiestos' : 'Pendiente',
      this.detectando ? 'info' : this.deteccionCompleta && !this.requisitos.parcial && this.requisitos.archivos.length ? 'success' : 'warning',
      this.errorDeteccion || (this.deteccionCompleta ? `${this.requisitos.archivos.length} archivos consultados.` : 'Se leen al seleccionar el repositorio.')));
    const desconocidos = this.partes.filter(c => c.directorio.trim() && this.requisitos.directorios && !this.requisitos.arbolParcial &&
      !this.requisitos.directorios.includes(c.directorio.trim()));
    const nombresCorrectos = nombresValidos(this.partes);
    filas.push(paso('Componentes', desconocidos.length || !nombresCorrectos || this.sugerencias.length > 12 ? 'Revisar' : 'Configurados', desconocidos.length || !nombresCorrectos || this.sugerencias.length > 12 ? 'warning' : 'success',
      !nombresCorrectos ? 'Define nombres válidos y únicos.' : desconocidos.length ? `Directorio no encontrado: ${desconocidos.map(c => c.nombre).join(', ')}.` : this.sugerencias.length > 12 ? `Se detectaron ${this.sugerencias.length} candidatos; selecciona hasta doce componentes.` : `${this.partes.length} ${this.partes.length === 1 ? 'componente' : 'componentes'}.`));
    const incompatibles = this.partes.filter(c => !c.entorno ||
      (this.deteccionCompleta && !this.sugerencia(c).compatibles.includes(c.entorno)));
    const pendientesImagen = this.partes.filter(c => {
      const e = this.entornos.find(e => e.id === c.entorno);
      return !e?.activo || !['LISTO','SIN_RESPALDO'].includes(e.estado);
    });
    const problemasImagen = this.partes.filter(c => this.entornos.some(e => e.id === c.entorno && ['ERROR','DISTINTA'].includes(e.estado)));
    filas.push(paso('Entornos', this.cargandoEntornos ? 'Consultando' : incompatibles.length || problemasImagen.length || this.errorEntornos ? 'Revisar' : pendientesImagen.length ? 'Por preparar' : 'Disponibles',
      this.cargandoEntornos ? 'info' : incompatibles.length || problemasImagen.length || this.errorEntornos ? 'warning' : pendientesImagen.length ? 'info' : 'success',
      this.errorEntornos || (incompatibles.length ? `Comprueba las versiones de ${incompatibles.map(c => c.nombre).join(', ')}.` : problemasImagen.length ? `Revisa el estado de las imágenes de ${problemasImagen.map(c => c.nombre).join(', ')} en Entornos.` : pendientesImagen.length ? 'Las imágenes seleccionadas se preparan automáticamente al guardar.' : 'Entornos disponibles en el catálogo.')));
    const dependencias = this.partes.flatMap(c => {
      const p = this.propuestaParte(c);
      const manifiesto = p && this.requisitos.archivos.find(a => a.ruta === p.manifiesto);
      const rutas = this.requisitos.presentes;
      if (!rutas) return [];
      const prefijo = c.directorio.trim() ? c.directorio.trim() + '/' : '';
      if (/\b(?:npm|npx)\b/.test(c.comando) || manifiesto?.ruta.endsWith('package.json')) {
        if (!rutas.includes(prefijo + 'package-lock.json') && !rutas.includes(prefijo + 'npm-shrinkwrap.json')) return [`${c.nombre}: ${this.requisitos.arbolParcial ? 'lockfile npm no localizado en el árbol parcial' : 'falta lockfile npm en el directorio de trabajo'}`];
      }
      if (/\b(?:yarn|pnpm|bun)\b/.test(c.comando)) return [`${c.nombre}: gestor fuera de la preparación npm`];
      if (/\b(?:mvnw|gradlew)\b/.test(c.comando)) return [`${c.nombre}: wrapper requiere distribución verificada`];
      if (/\bmvn\b/.test(c.comando) && !rutas.includes(prefijo + 'pom.xml')) return [`${c.nombre}: POM no detectado en el directorio de trabajo`];
      if (/\bgradle\b/.test(c.comando) && !rutas.some(r => [prefijo + 'build.gradle', prefijo + 'build.gradle.kts', prefijo + 'settings.gradle', prefijo + 'settings.gradle.kts'].includes(r)))
        return [`${c.nombre}: manifiesto Gradle no detectado`];
      return [];
    });
    const manifiestosIdentificados = this.deteccionCompleta && this.requisitos.presentes && this.sugerencias.length > 0;
    filas.push(paso('Dependencias', dependencias.length ? 'Revisar' : manifiestosIdentificados ? 'Identificadas' : 'Pendiente',
      dependencias.length ? 'warning' : manifiestosIdentificados ? 'success' : 'secondary',
      dependencias.length ? dependencias.join(' · ') : 'El constructor comprobará y preparará los paquetes de la revisión durante el primer trabajo.'));
    const comandos = this.partes.filter(c => !c.comando.trim() || c.comando.length > 2000 || c.comando.includes('\0'));
    filas.push(paso('Comandos de compilación', comandos.length ? 'Pendiente' : 'Por verificar', comandos.length ? 'warning' : 'info',
      comandos.length ? `Introduce el comando de ${comandos.map(c => c.nombre).join(', ')}.` : 'Comandos definidos. Su ejecución se comprobará en el entorno aislado.'));
    const errorRutas = validarRutasComponentes(this.partes);
    filas.push(paso('Rutas de salida', errorRutas ? 'Revisar' : 'Por verificar', errorRutas ? 'warning' : 'info',
      errorRutas || 'Rutas relativas sin solapamientos. Se comprobarán los archivos realmente generados durante la compilación.'));
    const sinCambios = this.proyecto && this.proyecto.activo && JSON.stringify(this.partes) === JSON.stringify(this.proyecto.componentes);
    const estadosFirma: Record<string, string> = { VIGENTE: 'Vigente', PENDIENTE: 'Pendiente', VENCIDA: 'Vencida', REVOCADA: 'Revocada', CAMBIOS: 'Configuración modificada', IMAGEN_CAMBIADA: 'Imagen modificada', CLAVE_RETIRADA: 'Clave retirada' };
    const estadoFirma = sinCambios ? estadosFirma[this.estadoFirma ?? ''] ?? 'Revisar' : 'Pendiente';
    filas.push(paso('Autorización de firma', estadoFirma, estadoFirma === 'Vigente' ? 'success' : estadoFirma === 'Pendiente' ? 'secondary' : 'warning',
      estadoFirma === 'Vigente' ? 'Autorización registrada para la configuración actual.' : 'Revisa y firma la autorización después de guardar el proyecto.'));
    return filas;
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
