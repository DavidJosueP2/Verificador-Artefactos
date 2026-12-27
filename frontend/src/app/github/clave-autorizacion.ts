import { abrirPem, cifrarPem, leerPem } from './pkcs8';

// El servidor recibe únicamente la SPKI pública y la firma de los bytes revisados.
interface RespaldoAnterior {
  version: 1;
  publica: string;
  sal: string;
  iv: string;
  cifrada: string;
}

export interface RespaldoPem { version: 2; publica: string; pem: string; }
export type Respaldo = RespaldoAnterior | RespaldoPem;
export const almacenamientoClave = (cuenta: number) => 'consta.autorizacion.v1.' + cuenta;

const texto = new TextEncoder();
const curva = { name: 'ECDSA', namedCurve: 'P-256' };
const algoritmo = { name: 'ECDSA', hash: 'SHA-256' };
const base64 = (datos: ArrayBuffer) => btoa(String.fromCharCode(...new Uint8Array(datos)));
const bytes = (valor: string) => Uint8Array.from(atob(valor), c => c.charCodeAt(0));

async function proteccion(frase: string, sal: Uint8Array): Promise<CryptoKey> {
  const material = await crypto.subtle.importKey('raw', texto.encode(frase), 'PBKDF2', false, ['deriveKey']);
  return crypto.subtle.deriveKey(
    { name: 'PBKDF2', salt: sal, iterations: 600000, hash: 'SHA-256' }, material,
    { name: 'AES-GCM', length: 256 }, false, ['wrapKey', 'unwrapKey']);
}

export async function crearClave(frase: string): Promise<RespaldoPem> {
  if (frase.trim().length < 12) throw new Error('Usa al menos 12 caracteres.');
  const par = await crypto.subtle.generateKey(curva, true, ['sign', 'verify']);
  const spki = await crypto.subtle.exportKey('spki', par.publicKey);
  return { version: 2, publica: base64(spki), pem: await cifrarPem(par.privateKey,frase) };
}

export async function comprobarClave(copia: Respaldo, pin: string): Promise<string> {
  if (copia.version===1) {
    if (bytes(copia.sal).length!==16 || bytes(copia.iv).length!==12 || bytes(copia.cifrada).length>512) throw new Error('Copia inválida.');
  } else if (copia.version===2) leerPem(copia.pem);
  else throw new Error('Copia inválida.');
  const spki = bytes(copia.publica);
  await crypto.subtle.importKey('spki', spki, curva, false, ['verify']);
  const digest = new Uint8Array(await crypto.subtle.digest('SHA-256', spki));
  const huella = Array.from(digest, b => b.toString(16).padStart(2, '0')).join('');
  if (pin && huella !== pin) throw new Error('La clave no coincide con la registrada.');
  return huella;
}

export async function firmar(copia: Respaldo, frase: string, documento: string): Promise<string> {
  const spki = bytes(copia.publica);
  const privada = await abrir(copia,frase,false);
  const datos = texto.encode(documento);
  const firma = await crypto.subtle.sign(algoritmo, privada, datos);
  const publica = await crypto.subtle.importKey('spki', spki, curva, false, ['verify']);
  if (!await crypto.subtle.verify(algoritmo, publica, firma, datos)) throw new Error('Firma inválida.');
  return base64(firma);
}

async function abrir(copia: Respaldo,frase: string,extraible: boolean) {
  if (copia.version===2) return abrirPem(copia.pem,frase,extraible);
  return crypto.subtle.unwrapKey('pkcs8',bytes(copia.cifrada),await proteccion(frase,bytes(copia.sal)),
    {name:'AES-GCM',iv:bytes(copia.iv),additionalData:bytes(copia.publica)},curva,extraible,['sign']);
}

async function publicar(privada: CryptoKey): Promise<string> {
  const {x,y}=await crypto.subtle.exportKey('jwk',privada);
  const publica=await crypto.subtle.importKey('jwk',{kty:'EC',crv:'P-256',x,y,ext:true},curva,true,['verify']);
  return base64(await crypto.subtle.exportKey('spki',publica));
}

export async function importarClave(texto: string,frase: string,pin: string): Promise<Respaldo> {
  let copia: Respaldo;
  if (texto.trim().startsWith('-----BEGIN')) {
    const privada=await abrirPem(texto,frase,true);
    copia={version:2,publica:await publicar(privada),pem:texto};
  } else {
    copia=JSON.parse(texto) as Respaldo;
    if (copia.version!==1) throw new Error('Selecciona una clave PEM o un respaldo anterior.');
  }
  await comprobarClave(copia,pin);
  await firmar(copia,frase,'Validar respaldo local de Consta Origen');
  return copia;
}

export async function cambiarFrase(copia: Respaldo,anterior: string,nueva: string): Promise<RespaldoPem> {
  const privada=await abrir(copia,anterior,true);
  if (await publicar(privada)!==copia.publica) throw new Error('La clave no coincide con la cuenta.');
  return {version:2,publica:copia.publica,pem:await cifrarPem(privada,nueva)};
}

export async function claveLocal(cuenta: number,pin: string): Promise<Respaldo | undefined> {
  if (!pin) return undefined;
  const nombre=almacenamientoClave(cuenta);
  for (const ruta of [nombre,nombre+'.pendiente']) {
    const local=localStorage.getItem(ruta);
    if (!local) continue;
    try {
      const copia=JSON.parse(local) as Respaldo;
      await comprobarClave(copia,pin);
      if (ruta!==nombre) { localStorage.setItem(nombre,local); localStorage.removeItem(ruta); }
      return copia;
    } catch { /* Una copia de una clave retirada no se puede usar para firmar. */ }
  }
  return undefined;
}
