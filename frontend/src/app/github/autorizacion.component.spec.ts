import { HttpClientTestingModule, HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute } from '@angular/router';
import { RouterTestingModule } from '@angular/router/testing';
import { AutorizacionComponent } from './autorizacion.component';
import { cambiarFrase, comprobarClave, crearClave, firmar, importarClave } from './clave-autorizacion';
import { githubApi } from './proyectos.api';

describe('Autorización de firma', () => {
  const frase = 'Frase de prueba 541';
  const almacenamiento = 'consta.autorizacion.v1.991122';
  const url = githubApi + '/proyectos/prueba/autorizacion';
  const proyecto = { id: 'prueba', nombreRepositorio: 'org/piloto', comando: 'mvn -o package', salidas: 'api.jar', activo: true };
  const imagen = 'sha256:' + '1'.repeat(64);
  const estado = { estado:'PENDIENTE', cuenta:991122, operador:true, conectado:true, pin:'',
    imagenes:{ 'spring-angular':imagen }, claveConstructor:'b'.repeat(64), historial:[] };
  const decodificar = (dato: string) => Uint8Array.from(atob(dato), c => c.charCodeAt(0));

  afterEach(() => localStorage.removeItem(almacenamiento));

  it('recupera la copia cifrada únicamente con su frase y comprueba el pin y los bytes exactos', async () => {
    const copia = await crearClave(frase);
    const huella = await comprobarClave(copia, '');
    expect(huella.length).toBe(64);
    const respaldo = JSON.parse(JSON.stringify(copia));
    await expectAsync(comprobarClave(respaldo, 'a'.repeat(64))).toBeRejected();
    await expectAsync(firmar(respaldo, 'clave incorrecta', 'prueba')).toBeRejected();
    const firma = decodificar(await firmar(respaldo, frase, 'aprobación'));
    expect(firma.length).toBe(64);
    const spki = await crypto.subtle.importKey('spki', decodificar(copia.publica),
      { name: 'ECDSA', namedCurve: 'P-256' }, false, ['verify']);
    const verificar = (dato: string) => crypto.subtle.verify({name:'ECDSA',hash:'SHA-256'}, spki, firma, new TextEncoder().encode(dato));
    expect(await verificar('aprobación')).toBeTrue();
    expect(await verificar('revocación')).toBeFalse();
    expect(copia.pem).toContain('-----BEGIN ENCRYPTED PRIVATE KEY-----');
    const importada=await importarClave(copia.pem,frase,huella);
    const actualizada=await cambiarFrase(importada,frase,'Otra frase de prueba');
    expect(await comprobarClave(actualizada,huella)).toBe(huella);
    await expectAsync(firmar(actualizada,frase,'prueba')).toBeRejected();
    expect(await firmar(actualizada,'Otra frase de prueba','prueba')).toBeTruthy();
  });

  it('convierte un respaldo anterior AES-GCM en PEM sin cambiar su clave pública', async () => {
    const par=await crypto.subtle.generateKey({name:'ECDSA',namedCurve:'P-256'},true,['sign','verify']);
    const sal=crypto.getRandomValues(new Uint8Array(16)), iv=crypto.getRandomValues(new Uint8Array(12));
    const spki=await crypto.subtle.exportKey('spki',par.publicKey);
    const material=await crypto.subtle.importKey('raw',new TextEncoder().encode(frase),'PBKDF2',false,['deriveKey']);
    const proteccion=await crypto.subtle.deriveKey({name:'PBKDF2',hash:'SHA-256',iterations:600000,salt:sal},material,
      {name:'AES-GCM',length:256},false,['wrapKey']);
    const cifrada=await crypto.subtle.wrapKey('pkcs8',par.privateKey,proteccion,{name:'AES-GCM',iv,additionalData:spki});
    const base64=(b: ArrayBuffer | Uint8Array)=>btoa(String.fromCharCode(...new Uint8Array(b)));
    const antigua={version:1,publica:base64(spki),sal:base64(sal),iv:base64(iv),cifrada:base64(cifrada)};
    const copia=await importarClave(JSON.stringify(antigua),frase,'');
    const pem=await cambiarFrase(copia,frase,frase);
    expect(pem.publica).toBe(antigua.publica);
    expect(await firmar(pem,frase,'Prueba de migración')).toBeTruthy();
  });

  it('requiere revisión y firma explícitas para aprobar y revocar sin enviar secretos', async () => {
    await TestBed.configureTestingModule({
      imports: [AutorizacionComponent, HttpClientTestingModule, RouterTestingModule],
      providers: [
        {provide: ActivatedRoute, useValue:{snapshot:{data:{proyecto:{proyecto}}}}},
      ],
    }).compileComponents();
    const http = TestBed.inject(HttpTestingController);
    const vista = TestBed.createComponent(AutorizacionComponent);
    const elemento = vista.nativeElement as HTMLElement;
    const escribir = (campo: HTMLInputElement, texto: string) => {
      campo.value = texto;
      campo.dispatchEvent(new Event('input'));
      vista.detectChanges();
    };
    const boton = (titulo:string) => Array.from(elemento.querySelectorAll('button')).find(b => b.textContent?.trim() === titulo)!;
    const ciclo = () => new Promise<void>(resolve => setTimeout(resolve, 10));
    const esperar = async () => {
      for (let i=0; i<200 && vista.componentInstance['ocupado']; i++) await ciclo();
      vista.detectChanges();
      await vista.whenStable();
      vista.detectChanges();
    };
    const copia = await crearClave(frase);
    localStorage.setItem(almacenamiento,JSON.stringify(copia));
    const pin = await comprobarClave(copia, '');
    vista.detectChanges();
    http.expectOne(url).flush({...estado,pin});
    await esperar();
    let version = 0;
    for (const aprobar of [true,false]) {
      escribir(elemento.querySelector('input[maxlength="300"]')!,'Prueba del flujo');
      boton(aprobar ? 'Revisar autorización' : 'Revisar revocación').click();
      const pedido = http.expectOne(url + '/preparar');
      expect(pedido.request.headers.get('X-Verificador-Operacion')).toBe('1');
      expect(pedido.request.body.version).toBe(version);
      const datos = { version:++version, accion:aprobar?'APROBAR':'REVOCAR', nombre:proyecto.nombreRepositorio,
        perfil:'spring-angular', imagen, comando:proyecto.comando, salidas:['api.jar'], referencias:['refs/heads/main'] };
      const documento = JSON.stringify(datos);
      pedido.flush({ documento, huella:'abc' });
      await esperar();
      http.expectNone(url + '/confirmar');
      escribir(elemento.querySelector('input[type=password]')!,frase);
      boton(aprobar ? 'Firmar y aprobar' : 'Firmar y revocar').click();
      let envio = http.match(url + '/confirmar')[0];
      for (let i=0; i<200 && !envio; i++) {
        await ciclo();
        envio = http.match(url + '/confirmar')[0];
      }
      expect(envio.request.body.documento).toEqual(documento);
      expect(envio.request.body.firma).toBeTruthy();
      expect(JSON.stringify(envio.request.body)).not.toContain(frase);
      expect(JSON.stringify(envio.request.body)).not.toContain(copia.pem);
      envio.flush({});
      await ciclo();
      http.expectOne(url).flush({...estado, pin, estado:aprobar?'VIGENTE':'REVOCADA',historial:[datos]});
      await esperar();
      expect(elemento.textContent).toContain(aprobar?'Vigente':'Revocada');
    }
    http.verify();
  });
});
