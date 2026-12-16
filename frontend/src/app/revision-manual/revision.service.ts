import { HttpClient, HttpEvent } from '@angular/common/http';
import { Injectable } from '@angular/core';
import { Observable } from 'rxjs';

export type EstadoRevision = 'EN_COLA' | 'VALIDANDO_WAR' | 'CALCULANDO_HUELLA' | 'PREPARADA' | 'FALLIDA';

export interface Revision {
  id: string;
  archivo: string;
  bytes: number;
  iniciadaEn: string;
  actualizadaEn: string;
  estado: EstadoRevision;
  etapaFallida?: EstadoRevision;
  sha256?: string;
  mensaje?: string;
}

@Injectable({ providedIn: 'root' })
export class RevisionService {
  private readonly url = '/verificador-artefactos/api/revisiones';

  constructor(private readonly http: HttpClient) {}

  configuracion(): Observable<{ maximoBytes: number }> {
    return this.http.get<{ maximoBytes: number }>(this.url + '/configuracion');
  }

  iniciar(archivo: File): Observable<HttpEvent<Revision>> {
    const datos = new FormData();
    datos.append('archivo', archivo);
    return this.http.post<Revision>(this.url, datos, { observe: 'events', reportProgress: true });
  }

  consultar(id: string): Observable<Revision> {
    return this.http.get<Revision>(this.url + '/' + encodeURIComponent(id));
  }
}
