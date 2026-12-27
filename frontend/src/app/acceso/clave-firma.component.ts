import { CommonModule } from '@angular/common';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Component, OnInit } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Download, Fingerprint, KeyRound, LucideAngularModule, RefreshCw, ShieldOff, Upload } from 'lucide-angular';
import { firstValueFrom } from 'rxjs';
import { almacenamientoClave, cambiarFrase, claveLocal, crearClave, firmar, importarClave, Respaldo, RespaldoPem } from '../github/clave-autorizacion';
import { autorizarGithub, errorProyecto, githubApi } from '../github/proyectos.api';
import { UiBadge, UiButton, UiInput } from '../ui/primitives';

type Accion = 'REGISTRAR' | 'RENOVAR' | 'REVOCAR' | 'PERDIDA';
type Modo = Accion | 'IMPORTAR' | 'FRASE';
interface EventoClave { version: number; fecha: string; registrada: string; accion: Accion; previa: string; nueva: string; motivo: string; usuario: string; }
interface EstadoClave { cuenta: number; operador: boolean; conectado: boolean; reciente: boolean; pin: string; anterior: string; version: number; historial: EventoClave[]; }

@Component({
  selector:'app-clave-firma', standalone:true,
  imports:[CommonModule,FormsModule,UiBadge,UiButton,UiInput,LucideAngularModule],
  templateUrl:'./clave-firma.component.html',
})
export class ClaveFirmaComponent implements OnInit {
  private readonly url=githubApi+'/clave-firma';
  private readonly opciones={headers:{'X-Verificador-Operacion':'1'}};
  protected readonly autorizar=autorizarGithub('/perfil');
  protected readonly seguro=!!globalThis.crypto?.subtle;
  protected readonly iconoClave=KeyRound;
  protected readonly huella=Fingerprint;
  protected readonly descargarIcono=Download;
  protected readonly importarIcono=Upload;
  protected readonly renovarIcono=RefreshCw;
  protected readonly revocarIcono=ShieldOff;
  protected readonly etiquetas: Record<Accion,string>={REGISTRAR:'Registro',RENOVAR:'Renovación',REVOCAR:'Revocación',PERDIDA:'Revocación por pérdida'};
  protected estado?: EstadoClave;
  protected clave?: Respaldo;
  protected modo?: Modo;
  protected frase='';
  protected nueva='';
  protected repetida='';
  protected motivo='';
  protected archivo?: File;
  protected ocupado=false;
  protected aviso='';
  protected error='';

  constructor(private http: HttpClient) {}
  ngOnInit() { void this.cargar(); }

  private async actualizar() {
    this.estado=await firstValueFrom(this.http.get<EstadoClave>(this.url));
    this.clave=this.seguro ? await claveLocal(this.estado.cuenta,this.estado.pin) : undefined;
  }

  private async ejecutar(accion: () => Promise<void>,defecto: string) {
    if (this.ocupado) return;
    this.ocupado=true; this.error=this.aviso='';
    try { await accion(); }
    catch (e) { this.error=e instanceof HttpErrorResponse ? errorProyecto(e,defecto) : defecto; }
    finally { this.ocupado=false; this.frase=this.nueva=this.repetida=''; }
  }

  protected cargar() { return this.ejecutar(()=>this.actualizar(),'No se pudo consultar la clave de firma.'); }
  protected abrir(modo: Modo) {
    this.modo=modo; this.frase=this.nueva=this.repetida=this.motivo=this.error=this.aviso=''; this.archivo=undefined;
  }
  protected cancelar() { this.modo=undefined; this.frase=this.nueva=this.repetida=this.motivo=''; this.archivo=undefined; }
  protected seleccionarArchivo(evento: Event) { this.archivo=(evento.target as HTMLInputElement).files?.[0]; }

  protected get requiereActual() {
    return this.modo==='RENOVAR' || this.modo==='REVOCAR' || this.modo==='FRASE' || this.modo==='IMPORTAR';
  }
  protected get requiereNueva() { return this.modo==='REGISTRAR' || this.modo==='RENOVAR' || this.modo==='FRASE'; }
  protected get puedeConfirmar() {
    const importacionValida=this.modo!=='IMPORTAR' || !!this.archivo &&
      (this.nueva ? this.nueva.trim().length>=12 && this.nueva===this.repetida : this.frase.trim().length>=12);
    return !this.ocupado && (!this.requiereActual || !!this.frase) && (!this.requiereNueva || this.nueva.trim().length>=12 && this.nueva===this.repetida)
      && importacionValida && (this.modo==='IMPORTAR' || this.modo==='FRASE' || this.motivo.trim().length>=3)
      && (this.modo!=='PERDIDA' || !!this.estado?.reciente);
  }

  protected confirmar() {
    return this.ejecutar(async () => {
      const e=this.estado, modo=this.modo;
      if (!e || !modo || !this.seguro) throw new Error();
      if (modo==='IMPORTAR') {
        if (!this.archivo || this.archivo.size>4096) throw new Error();
        const importada=await importarClave(await this.archivo.text(),this.frase,e.pin);
        const fraseLocal=this.nueva || this.frase;
        const copia=await cambiarFrase(importada,this.frase,fraseLocal);
        if (e.pin) {
          localStorage.setItem(almacenamientoClave(e.cuenta),JSON.stringify(copia));
          this.clave=copia;
        } else await this.registrar('REGISTRAR',copia,fraseLocal,'','Importación de clave personal');
        this.aviso='Clave importada. Puedes descargarla en formato PEM.';
      } else if (modo==='FRASE') {
        if (!this.clave) throw new Error();
        const copia=await cambiarFrase(this.clave,this.frase,this.nueva);
        localStorage.setItem(almacenamientoClave(e.cuenta),JSON.stringify(copia));
        this.clave=copia;
        this.aviso='Protección actualizada. Descarga el nuevo PEM con la frase actual.';
      } else {
        const nueva=this.requiereNueva ? await crearClave(this.nueva) : undefined;
        await this.registrar(modo,nueva,this.nueva,this.frase,this.motivo.trim());
        this.aviso=nueva ? 'Clave registrada. Descarga su respaldo PEM.' : 'Clave revocada. Se suspendieron las autorizaciones vinculadas.';
      }
      this.cancelar();
    },'No se pudo completar la operación. Comprueba la frase, el archivo y el estado de la clave.');
  }

  private async registrar(accion: Accion,nueva: RespaldoPem | undefined,fraseNueva: string,fraseAnterior: string,motivo: string) {
    const e=this.estado!;
    const anterior=accion==='RENOVAR'||accion==='REVOCAR' ? this.clave : undefined;
    const solicitud={accion,version:e.version,motivo,publicaAnterior:anterior?.publica||'',publicaNueva:nueva?.publica||''};
    const {documento}=await firstValueFrom(this.http.post<{documento:string}>(this.url+'/preparar',solicitud,this.opciones));
    const datos=JSON.parse(documento);
    if (datos.accion!==accion || datos.cuenta!==e.cuenta || datos.version!==e.version+1 || datos.previa!==e.pin ||
        datos.publicaAnterior!==solicitud.publicaAnterior || datos.publicaNueva!==solicitud.publicaNueva || datos.motivo!==motivo) throw new Error();
    const firmaAnterior=anterior ? await firmar(anterior,fraseAnterior,documento) : '';
    const firmaNueva=nueva ? await firmar(nueva,fraseNueva,documento) : '';
    // Una respuesta perdida no debe perder la nueva clave que acaba de inscribirse.
    const nombre=almacenamientoClave(e.cuenta);
    if (nueva) localStorage.setItem(nombre+'.pendiente',JSON.stringify(nueva));
    await firstValueFrom(this.http.post(this.url+'/confirmar',{...solicitud,documento,firmaAnterior,firmaNueva},this.opciones));
    if (nueva) localStorage.setItem(nombre,JSON.stringify(nueva));
    else localStorage.removeItem(nombre);
    localStorage.removeItem(nombre+'.pendiente');
    await this.actualizar();
  }

  protected descargar() {
    if (this.clave?.version!==2 || !this.estado) return;
    const url=URL.createObjectURL(new Blob([this.clave.pem],{type:'application/x-pem-file'}));
    const enlace=document.createElement('a');
    enlace.href=url; enlace.download=`consta-${this.estado.cuenta}-${this.estado.pin.slice(0,12)}.pem`; enlace.click();
    setTimeout(()=>URL.revokeObjectURL(url),1000);
  }
}
