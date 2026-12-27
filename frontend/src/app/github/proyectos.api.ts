import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import type { Catalogo, Requisitos } from './entornos';
import { Injectable, inject } from '@angular/core';
import { ActivatedRouteSnapshot, ResolveFn } from '@angular/router';
import { catchError, forkJoin, map, of } from 'rxjs';
import { DecisionRevision, decisionesRevision, EstadoVisual } from '../verificaciones/estado-revision';

export const githubApi = '/verificador-artefactos/api/github';

export interface ConexionGithub {
  habilitado: boolean;
  usuario: string | null;
  vinculada: boolean;
  instalar: string | null;
}

export interface RepositorioGithub {
  id: number;
  instalacion: number;
  nombre: string;
  privado: boolean;
  administra: boolean;
}

export interface Componente {
  nombre: string;
  directorio: string;
  entorno: string;
  comando: string;
  salidas: string;
}

export interface Proyecto {
  id: string;
  repositorio: number;
  instalacion: number;
  nombreRepositorio: string;
  nombre: string;
  workflow: number;
  patronArtefacto: string;
  activo: boolean;
  comando: string | null;
  salidas: string | null;
  entorno?: string | null;
  componentes?: Componente[];
  rutaIcono?: string | null;
  ultimaRevision?: Actividad | null;
}

interface EjecucionGithub {
  id: string;
  run: number;
  intento: number;
  estado: string;
  entrega?: string;
  commit?: string;
  conclusion?: string;
  resumen?: string;
  creadaEn?: string;
  ramaFuente?: string;
  revisionFuente?: string;
  pr?: number | null;
}

export interface PullRequestGithub {
  numero: number;
  titulo: string;
  autor: string | null;
  avatar: string | null;
  perfil: string | null;
  repositorio: string;
}

export interface ProgresoConstruccion {
  etapa?: string;
  desde?: string;
  inicio?: string;
  fin?: string;
  contacto?: string;
  delante: number;
}

interface ConstruccionServidor {
  progreso?: ProgresoConstruccion;
  id: string;
  revision: string;
  referencia: string;
  pr: number | null;
  estado: string;
  entrega?: string;
  bitacoraDisponible?: boolean;
  decision?: DecisionRevision;
  mensaje?: string;
  creadaEn: string;
}

export type Actividad = {
  progreso?: ProgresoConstruccion;
  id: string;
  tipo: 'servidor' | 'actions';
  commit?: string;
  estado: string;
  entrega?: string;
  pr?: number;
  run?: number;
  intento?: number;
  fecha?: string;
  rama?: string;
  bitacoraDisponible?: boolean;
  decision?: DecisionRevision;
  aviso?: string;
  conclusion?: string;
  commitDeCheck?: boolean;
};

export interface PaginaHistorial {
  pagina: number;
  tamano: number;
  total: number;
  registros: (Actividad & { ramaDestino: string | null })[];
}

export interface ProyectoCargado {
  proyecto?: Proyecto;
  error?: string;
  sinSesion?: boolean;
}

export interface Vinculo {
  instalacion: number;
  repositorio: number;
  workflow?: number;
  nombre: string;
  patronArtefacto: string;
  comando: string | null;
  salidas: string | null;
  entorno?: string | null;
  componentes?: Componente[];
  rutaIcono: string | null;
}

@Injectable({ providedIn: 'root' })
export class ProyectosApi {
  private readonly operacion = { headers: { 'X-Verificador-Operacion': '1' } };

  constructor(private readonly http: HttpClient) {}

  conexion() { return this.http.get<ConexionGithub>(githubApi + '/estado'); }
  listar() { return this.http.get<Proyecto[]>(githubApi + '/proyectos'); }
  obtener(id: string) { return this.http.get<Proyecto>(this.ruta(id)); }
  administrarInstalacion(id: string) { return this.ruta(id) + '/instalacion'; }
  estadoAutorizacion(id: string) { return this.http.get<{ estado: string }>(this.ruta(id) + '/autorizacion'); }
  entornos() { return this.http.get<Catalogo>(githubApi + '/entornos'); }

  gestionarEntorno(id: string, accion: 'preparar' | 'pausar') {
    return this.http.post<void>(githubApi + '/entornos/' + id + '/' + accion, null, this.operacion);
  }

  requisitos(repo: RepositorioGithub) {
    return this.http.get<Requisitos>(githubApi + '/repositorios/' + repo.id + '/requisitos',
      {params: { instalacion: repo.instalacion }});
  }

  repositorios() { return this.http.get<RepositorioGithub[]>(githubApi + '/repositorios'); }

  workflows(repo: RepositorioGithub) {
    return this.http.get<Array<{ id: number; nombre: string }>>(
      githubApi + '/repositorios/' + repo.instalacion + '/' + repo.id + '/workflows',
    );
  }

  guardar(vinculo: Vinculo) {
    return this.http.post<Proyecto>(githubApi + '/proyectos', vinculo, this.operacion);
  }

  compilar(id: string) { return this.http.post<void>(this.ruta(id) + '/construcciones', null, this.operacion); }
  pausar(id: string) { return this.http.post<void>(this.ruta(id) + '/pausar', null, this.operacion); }

  historial(id: string) {
    const ruta = this.ruta(id);
    return forkJoin([
      this.http.get<ConstruccionServidor[]>(ruta + '/construcciones'),
      this.http.get<EjecucionGithub[]>(ruta + '/ejecuciones'),
    ]).pipe(map(([construcciones, ejecuciones]) => [...construcciones, ...ejecuciones]
      .map(actividad)
      .sort((a, b) => (b.fecha ? Date.parse(b.fecha) : 0) - (a.fecha ? Date.parse(a.fecha) : 0))));
  }

  paginaHistorial(id: string, pagina: number, commit: string, rama: string, desde?: string, antesDe?: string) {
    return this.http.get<PaginaHistorial>(this.ruta(id) + '/historial', {
      params: { pagina, commit, rama, ...(desde ? { desde } : {}), ...(antesDe ? { antesDe } : {}) },
    });
  }

  revision(id: string, revision: string) {
    return this.http.get<ConstruccionServidor | EjecucionGithub>(
      this.ruta(id) + '/revisiones/' + encodeURIComponent(revision),
    ).pipe(map(actividad));
  }

  pullRequest(id: string, revision: string) {
    return this.http.get<PullRequestGithub | null>(
      this.ruta(id) + '/revisiones/' + encodeURIComponent(revision) + '/pull-request');
  }

  datosPulls(id: string, numeros: number[]) {
    return this.http.get<PullRequestGithub[]>(this.ruta(id) + '/pull-requests/datos', {
      params: { numeros: numeros.join(',') },
    });
  }

  rutaBitacora(id: string, revision: string) {
    return this.ruta(id) + '/revisiones/' + encodeURIComponent(revision) + '/bitacora';
  }

  bitacora(id: string, revision: string) {
    return this.http.get(this.rutaBitacora(id, revision), { responseType: 'text' });
  }

  private ruta(id: string) { return githubApi + '/proyectos/' + encodeURIComponent(id); }
}

function actividad(registro: ConstruccionServidor | EjecucionGithub): Actividad {
  if ('run' in registro) {
    return {
      id: registro.id, tipo: 'actions', run: registro.run, intento: registro.intento,
      commit: registro.revisionFuente ?? registro.commit, rama: registro.ramaFuente,
      commitDeCheck: !registro.revisionFuente && !!registro.commit, estado: registro.estado, entrega: registro.entrega,
      aviso: registro.entrega ? undefined : registro.resumen, conclusion: registro.conclusion, fecha: registro.creadaEn,
      pr: registro.pr ?? undefined,
    };
  }

  return {
    id: registro.id, tipo: 'servidor', progreso: registro.progreso, commit: registro.revision, estado: registro.estado,
    entrega: registro.entrega, pr: registro.pr ?? undefined, fecha: registro.creadaEn,
    rama: registro.referencia.replace(/^refs\/heads\//, ''), bitacoraDisponible: registro.bitacoraDisponible,
    decision: registro.decision, aviso: registro.mensaje,
  };
}

export function autorizarGithub(volver: string, modo?: 'acceso'): string {
  const destino = githubApi + '/autorizar?volver=' + encodeURIComponent(volver.split('?')[0]);
  return modo ? destino + '&modo=' + modo : destino;
}

export function errorProyecto(error: HttpErrorResponse, alternativo: string): string {
  if (error.status === 401) return 'Tu sesión expiró o esta operación necesita autorización de GitHub.';
  if (error.status === 404) return 'Este proyecto o revisión no está disponible para esta cuenta.';
  if (error.status === 503) return 'La integración con GitHub no está configurada.';
  return error.error?.mensaje || alternativo;
}

export function proyectoActivo(ruta: ActivatedRouteSnapshot): ProyectoCargado {
  return ruta.data['proyecto'] ?? ruta.parent?.data['proyecto'] ?? {};
}

export function avisoConexion(estado: string | null): string {
  if (estado === 'ocupada') return 'La cuenta de GitHub ya está vinculada o esta sesión usa otro GitHub.';
  if (estado === 'cancelada') return 'La autorización caducó o fue cancelada.';
  return estado ? 'GitHub no pudo autorizar la cuenta.' : '';
}

export const cargarProyecto: ResolveFn<ProyectoCargado> = route => inject(ProyectosApi)
  .obtener(route.paramMap.get('proyectoId') ?? '')
  .pipe(map(proyecto => ({ proyecto })), catchError(error => of({
    error: error.status === 401 ? 'Inicia sesión para consultar este proyecto.'
      : errorProyecto(error, 'No se pudo cargar el proyecto.'),
    sinSesion: error.status === 401,
  })));

const estadosActividad: Record<string, EstadoVisual> = {
  PENDIENTE: { etiqueta: 'En cola', variante: 'secondary' },
  EN_COLA: { etiqueta: 'En cola', variante: 'secondary' },
  COMPILANDO: { etiqueta: 'Compilando', variante: 'info' },
  RECIBIENDO: { etiqueta: 'Recibiendo entrega', variante: 'info' },
  ESPERA_REVISION: { etiqueta: 'Verificando', variante: 'info' },
  VERIFICANDO: { etiqueta: 'Verificando', variante: 'info' },
  PUBLICAR: { etiqueta: 'Publicando', variante: 'info' },
  FALLIDA: { etiqueta: 'Ejecución fallida', variante: 'destructive' },
};

const conclusiones: Record<string, EstadoVisual> = {
  success: decisionesRevision.SATISFACE_PERFIL,
  failure: decisionesRevision.NO_SATISFACE_PERFIL,
  neutral: decisionesRevision.NO_DETERMINADA,
  cancelled: { etiqueta: 'Cancelada', variante: 'secondary' },
  action_required: { etiqueta: 'Requiere atención', variante: 'warning' },
};

const sinDecision: EstadoVisual = { etiqueta: 'Sin veredicto', variante: 'secondary' };

export function estadoActividad(registro: Actividad): EstadoVisual {
  if (registro.decision && decisionesRevision[registro.decision]) return decisionesRevision[registro.decision];
  if (registro.conclusion && (registro.estado === 'TERMINADA' || registro.estado === 'PUBLICAR')) {
    return conclusiones[registro.conclusion] || sinDecision;
  }
  return estadosActividad[registro.estado] || sinDecision;
}

export function origenActividad(registro: Actividad): string {
  if (registro.pr) return 'Pull request #' + registro.pr;
  if (registro.tipo === 'actions') return 'Workflow #' + registro.run;
  return 'Compilación manual';
}

export function urlRepositorio(nombre: string): string {
  return 'https://github.com/' + nombre.split('/').map(encodeURIComponent).join('/');
}
