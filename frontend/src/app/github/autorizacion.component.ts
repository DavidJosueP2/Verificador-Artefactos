import { CommonModule } from '@angular/common';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { timer, filter, exhaustMap, catchError, EMPTY } from 'rxjs';
import { Component, OnInit, DestroyRef, inject } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { UiButton, UiInput } from '../ui/primitives';
import { Proyecto, autorizarGithub, errorProyecto, githubApi, proyectoActivo } from './proyectos.api';
import { Respaldo, comprobarClave, crearClave, firmar } from './clave-autorizacion';

type Accion = 'APROBAR' | 'REVOCAR';
type Perfil = 'npm' | 'spring-angular' | 'componentes';
interface Evento {
  accion: Accion;
  usuario: string;
  motivo: string;
  fecha: string;
  vence?: string;
  huella: string;
  version: number;
  referencias?: string[];
  perfil?: Perfil;
  huellas?: string[];
  componentes?: Proyecto['componentes'];
  nombre: string;
  comando?: string;
  salidas?: string[];
  imagen?: string;
}
interface Estado {
  cuenta: number;
  operador: boolean;
  conectado: boolean;
  estado: string;
  pin: string;
  imagenes: Record<Perfil, string | null>;
  claveConstructor: string;
  historial: Evento[];
}
interface Solicitud {
  accion: Accion;
  version: number;
  perfil: Perfil;
  publica: string;
  ramas: string;
  dias: number;
  motivo: string;
}
interface Revision {
  documento: string;
  huella: string;
  datos: Evento;
  solicitud: Solicitud;
}

@Component({
  standalone: true,
  imports: [CommonModule, RouterLink, FormsModule, UiInput, UiButton],
  templateUrl: './autorizacion.component.html',
})
export class AutorizacionComponent implements OnInit {
  private readonly http = inject(HttpClient);
  protected readonly autorizar = autorizarGithub(inject(Router).url);
  protected readonly proyecto = proyectoActivo(inject(ActivatedRoute).snapshot).proyecto!;
  protected readonly url = githubApi + '/proyectos/' + this.proyecto.id + '/autorizacion';
  private readonly opciones = { headers: { 'X-Verificador-Operacion': '1' } };
  protected readonly estados: Record<string,string> = {
    PENDIENTE: 'Pendiente', VIGENTE: 'Vigente', VENCIDA: 'Vencida', REVOCADA: 'Revocada',
    CAMBIOS: 'Configuración modificada', IMAGEN_CAMBIADA: 'Imagen modificada',
  };
  protected estado?: Estado;
  protected revision?: Revision;
  protected clave?: Respaldo;
  protected perfil: Perfil = /\b(mvnw?|gradlew?)\b/.test(this.proyecto.comando || '') ? 'spring-angular' : 'npm';
  protected ramas = 'main';
  protected dias = 90;
  protected motivo = '';
  protected frase = '';
  protected repetida = '';
  protected aviso = '';
  protected error = '';
  protected ocupado = false;
  protected readonly seguro = !!globalThis.crypto?.subtle;

  protected get mixto(): boolean {
    const partes = this.proyecto.componentes;
    return !!partes && partes.some(c => c.entorno.startsWith('node')) && partes.some(c => !c.entorno.startsWith('node'));
  }

  private readonly fin = inject(DestroyRef);

  ngOnInit(): void {
    void this.cargar();
    if (this.proyecto.entorno || this.proyecto.componentes) {
      const partes = this.proyecto.componentes;
      this.perfil = partes ? (partes.some(c => c.entorno.startsWith('node')) && partes.some(c => !c.entorno.startsWith('node')) ? 'spring-angular' : 'componentes')
        : this.proyecto.entorno?.startsWith('node') ? 'npm' : 'spring-angular';
      timer(4000,4000).pipe(
        filter(() => !!this.estado && !this.estado.imagenes[this.perfil] && !this.ocupado && !this.revision),
        exhaustMap(() => this.http.get<Estado>(this.url).pipe(catchError(() => EMPTY))),
        takeUntilDestroyed(this.fin)
      ).subscribe(e => {
        if (this.estado && !this.revision && !this.ocupado) {
          this.estado.imagenes = e.imagenes;
          this.estado.estado = e.estado;
        }
      });
    }
  }

  private get almacenamiento(): string { return 'consta.autorizacion.v1.' + this.estado?.cuenta; }

  private async ejecutar(accion: () => Promise<void>, defecto: string): Promise<void> {
    if (this.ocupado) return;
    this.ocupado = true;
    this.error = this.aviso = '';
    try { await accion(); }
    catch (e) { this.error = e instanceof HttpErrorResponse ? errorProyecto(e, defecto) : defecto; }
    finally { this.ocupado = false; this.frase = this.repetida = ''; }
  }

  protected cargar(): Promise<void> {
    return this.ejecutar(() => this.actualizar(), 'No se pudo verificar el historial de autorizaciones.');
  }

  private async actualizar(): Promise<void> {
    this.estado = undefined;
    this.clave = this.revision = undefined;
    const estado = await firstValueFrom(this.http.get<Estado>(this.url));
    this.estado = estado;
    const anterior = estado.historial.find(e => e.accion === 'APROBAR');
    if (anterior?.perfil && anterior.referencias) {
      if (!this.proyecto.entorno && (!this.proyecto.componentes || anterior.perfil === 'componentes')) this.perfil = anterior.perfil;
      this.ramas = anterior.referencias.map(r => r.replace(/^refs\/heads\//, '')).join('\n');
    }
    if (!estado.operador || !this.seguro) return;
    try {
      const local = localStorage.getItem(this.almacenamiento);
      if (local) {
        const copia: Respaldo = JSON.parse(local);
        await comprobarClave(copia, estado.pin);
        this.clave = copia;
      }
    } catch { this.error = 'No se pudo verificar la clave local. Importa tu copia cifrada.'; }
  }

  protected crear(): Promise<void> {
    return this.ejecutar(async () => {
      if (!this.estado || this.estado.pin || this.clave || this.frase !== this.repetida) throw new Error();
      const copia = await crearClave(this.frase);
      localStorage.setItem(this.almacenamiento, JSON.stringify(copia));
      this.clave = copia;
      this.aviso = 'Clave creada en este navegador. Descarga la copia cifrada y guárdala junto a tus respaldos.';
    }, 'Comprueba que las dos frases coincidan y tengan al menos 12 caracteres. El navegador debe permitir almacenamiento local.');
  }

  protected descargar(): void {
    const enlace = document.createElement('a');
    enlace.href = URL.createObjectURL(new Blob([JSON.stringify(this.clave)], {type:'application/octet-stream'}));
    enlace.download = 'consta-' + this.estado?.cuenta + '.clave';
    enlace.click();
    setTimeout(() => URL.revokeObjectURL(enlace.href), 1000);
  }

  protected importar(input: HTMLInputElement): Promise<void> {
    return this.ejecutar(async () => {
      const archivo = input.files?.[0];
      if (!archivo || archivo.size > 4096 || !this.estado) throw new Error();
      const copia: Respaldo = JSON.parse(await archivo.text());
      await comprobarClave(copia, this.estado.pin);
      await firmar(copia, this.frase, 'Validar respaldo local de Consta Origen');
      localStorage.setItem(this.almacenamiento, JSON.stringify(copia));
      this.clave = copia;
      this.aviso = 'Copia verificada y guardada en este navegador.';
    }, 'Comprueba la frase y que la copia corresponda a tu cuenta.');
  }

  protected preparar(accion: Accion): Promise<void> {
    return this.ejecutar(async () => {
      if (!this.estado || !this.clave) throw new Error();
      const solicitud: Solicitud = {
        accion, perfil: this.perfil, version: this.estado.historial[0]?.version || 0,
        ramas: this.ramas, motivo: this.motivo.trim(), dias: this.dias, publica: this.clave.publica,
      };
      const resultado = await firstValueFrom(this.http.post<{ documento:string; huella:string }>(
        this.url + '/preparar', solicitud, this.opciones));
      const datos: Evento = JSON.parse(resultado.documento);
      if (datos.accion !== accion || datos.nombre !== this.proyecto.nombreRepositorio ||
          (accion === 'APROBAR' && (datos.comando !== this.proyecto.comando ||
            datos.salidas?.join('\n') !== this.proyecto.salidas || datos.imagen !== this.estado.imagenes[this.perfil]))) {
        this.error = 'Cambió la configuración del proyecto. Vuelve a abrirlo para revisar los datos actuales.';
        return;
      }
      this.revision = { ...resultado, solicitud, datos };
    }, 'No se pudo preparar la autorización. Actualiza los datos y revisa los permisos de GitHub.');
  }

  protected cancelar(): void { this.revision = undefined; this.frase = this.error = ''; }

  protected confirmar(): Promise<void> {
    return this.ejecutar(async () => {
      if (!this.revision || !this.clave) throw new Error();
      const { documento, solicitud } = this.revision;
      const firma = await firmar(this.clave, this.frase, documento);
      await firstValueFrom(this.http.post(this.url + '/confirmar', { ...solicitud, documento, firma }, this.opciones));
      this.motivo = '';
      this.aviso = solicitud.accion === 'REVOCAR' ? 'Autorización revocada.' : 'Autorización firmada y registrada.';
      try { await this.actualizar(); }
      catch { this.error = 'La firma se guardó. Actualiza la página para volver a consultar el historial.'; }
    }, 'No se pudo completar la firma. Revisa la frase y la vigencia de la solicitud.');
  }
}
