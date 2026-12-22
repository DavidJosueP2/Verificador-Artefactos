import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { ActivatedRouteSnapshot, ResolveFn } from '@angular/router';
import { catchError, forkJoin, map, of } from 'rxjs';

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
  rutaIcono?: string | null;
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
}

interface ConstruccionServidor {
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

export type Actividad = {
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
  bitacora?: string;
  aviso?: string;
  conclusion?: string;
  commitDeCheck?: boolean;
};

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
  rutaIcono: string | null;
}

@Injectable({ providedIn: 'root' })
export class ProyectosApi {
  private readonly operacion = { headers: { 'X-Verificador-Operacion': '1' } };

  constructor(private readonly http: HttpClient) {}

  conexion() { return this.http.get<ConexionGithub>(githubApi + '/estado'); }
  listar() { return this.http.get<Proyecto[]>(githubApi + '/proyectos'); }
  obtener(id: string) { return this.http.get<Proyecto>(this.ruta(id)); }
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

  revision(id: string, revision: string) {
    return this.http.get<ConstruccionServidor | EjecucionGithub>(
      this.ruta(id) + '/revisiones/' + encodeURIComponent(revision),
    ).pipe(map(actividad));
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
    };
  }

  return {
    id: registro.id, tipo: 'servidor', commit: registro.revision, estado: registro.estado,
    entrega: registro.entrega, pr: registro.pr ?? undefined, fecha: registro.creadaEn,
    rama: registro.referencia.replace(/^refs\/heads\//, ''), bitacora: registro.bitacora, aviso: registro.mensaje,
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

export const estadosActividad: Record<string, string> = {
  PENDIENTE: 'Pendiente', ESPERA_REVISION: 'Verificando', PUBLICAR: 'Publicando',
  TERMINADA: 'Publicada', FALLIDA: 'Fallida', neutral: 'Preliminar', failure: 'Refutado',
  success: 'Satisface el perfil', cancelled: 'Cancelada', action_required: 'Requiere atención',
  EN_COLA: 'En cola', COMPILANDO: 'Compilando', RECIBIENDO: 'Recibiendo entrega',
  VERIFICANDO: 'Verificando', COMPLETADA: 'Completada',
};

export function origenActividad(registro: Actividad): string {
  if (registro.pr) return 'Pull request #' + registro.pr;
  if (registro.tipo === 'actions') return 'Workflow #' + registro.run;
  return 'Compilación manual';
}
