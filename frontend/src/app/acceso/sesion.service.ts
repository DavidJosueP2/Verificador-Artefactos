import { HttpClient } from '@angular/common/http';
import { Injectable, signal } from '@angular/core';
import { finalize, Observable, shareReplay, switchMap, tap } from 'rxjs';

interface EstadoSesion {
  usuario: string | null;
  githubDisponible: boolean;
}

@Injectable({ providedIn: 'root' })
export class SesionService {
  private readonly api = '/verificador-artefactos/api/acceso';
  private readonly opciones = { headers: { 'X-Verificador-Operacion': '1' } };
  private readonly sesion = signal<EstadoSesion | undefined>(undefined);
  readonly estado = this.sesion.asReadonly();
  private consulta?: Observable<EstadoSesion>;

  constructor(private http: HttpClient) {}

  actualizar() {
    this.consulta ??= this.http.get<EstadoSesion>(this.api).pipe(
      tap(estado => this.sesion.set(estado)),
      finalize(() => this.consulta = undefined),
      shareReplay(1),
    );
    return this.consulta;
  }

  ingresar(datos: { nombre?: string; correo: string; clave: string }, registro: boolean) {
    return this.http.post<void>(this.api + (registro ? '/registro' : '/sesion'), datos, this.opciones)
      .pipe(switchMap(() => this.actualizar()));
  }

  salir() {
    return this.http.delete<void>(this.api + '/sesion', this.opciones).pipe(
      tap(() => this.sesion.update(sesion => sesion && { ...sesion, usuario: null })),
    );
  }
}
