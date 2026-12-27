// EncryptedPrivateKeyInfo (PKCS#8) con PBES2/PBKDF2-HMAC-SHA256/AES-256-CBC.
// RFC 8018, formato interoperable con OpenSSL. Las operaciones criptográficas son de Web Crypto.
const pbes2 = [0x2a,0x86,0x48,0x86,0xf7,0x0d,0x01,0x05,0x0d];
const pbkdf2 = [0x2a,0x86,0x48,0x86,0xf7,0x0d,0x01,0x05,0x0c];
const sha256 = [0x2a,0x86,0x48,0x86,0xf7,0x0d,0x02,0x09];
const aes256 = [0x60,0x86,0x48,0x01,0x65,0x03,0x04,0x01,0x2a];
const iteraciones = 600000;

const unir = (...partes: ArrayLike<number>[]) => Uint8Array.from(partes.flatMap(p => Array.from(p)));
const tlv = (tag: number, contenido: Uint8Array) => {
  const n = contenido.length;
  const longitud = n < 128 ? [n] : n < 256 ? [0x81,n] : [0x82,n >> 8,n & 255];
  return unir([tag],longitud,contenido);
};
const secuencia = (...partes: Uint8Array[]) => tlv(0x30,unir(...partes));
const octetos = (datos: Uint8Array) => tlv(0x04,datos);
const oid = (datos: number[]) => tlv(0x06,Uint8Array.from(datos));
const entero = (n: number) => {
  const bytes: number[] = [];
  do { bytes.unshift(n & 255); n >>>= 8; } while (n);
  if (bytes[0] & 128) bytes.unshift(0);
  return tlv(0x02,Uint8Array.from(bytes));
};

class Der {
  private pos=0;
  constructor(private readonly datos: Uint8Array) {}
  get fin() { return this.pos===this.datos.length; }
  get siguiente() { return this.datos[this.pos]; }
  leer(tag: number): Uint8Array {
    if (this.siguiente!==tag) throw new Error('Formato PKCS#8 no compatible.');
    this.pos++;
    const primera=this.datos[this.pos++];
    let n=primera;
    if (primera>=128) {
      const cantidad=primera & 127;
      if (cantidad<1 || cantidad>2 || this.pos+cantidad>this.datos.length) throw new Error('Longitud DER inválida.');
      n=0;
      for (let i=0;i<cantidad;i++) n=n*256+this.datos[this.pos++];
      if (n<128 || (cantidad===2 && n<256)) throw new Error('Longitud DER inválida.');
    }
    if (!Number.isFinite(n) || this.pos+n>this.datos.length) throw new Error('Longitud DER inválida.');
    const contenido=this.datos.slice(this.pos,this.pos+n);
    this.pos+=n;
    return contenido;
  }
  secuencia() { return new Der(this.leer(0x30)); }
  oid(esperado: number[]) {
    const actual=this.leer(0x06);
    if (actual.length!==esperado.length || actual.some((b,i) => b!==esperado[i])) throw new Error('Algoritmo PKCS#8 no compatible.');
  }
  entero() {
    const bytes=this.leer(0x02);
    if (!bytes.length || bytes.length>4 || bytes[0]&128) throw new Error('Parámetro PKCS#8 inválido.');
    return bytes.reduce((n,b)=>n*256+b,0);
  }
  terminar() { if (!this.fin) throw new Error('Datos PKCS#8 inesperados.'); }
}

async function proteccion(frase: string,sal: Uint8Array,iter: number) {
  const material=await crypto.subtle.importKey('raw',new TextEncoder().encode(frase),'PBKDF2',false,['deriveKey']);
  return crypto.subtle.deriveKey({name:'PBKDF2',salt:sal,iterations:iter,hash:'SHA-256'},material,
    {name:'AES-CBC',length:256},false,['wrapKey','unwrapKey']);
}

export async function cifrarPem(privada: CryptoKey,frase: string): Promise<string> {
  if (frase.trim().length<12) throw new Error('Usa al menos 12 caracteres.');
  const sal=crypto.getRandomValues(new Uint8Array(16)), iv=crypto.getRandomValues(new Uint8Array(16));
  const cifrada=new Uint8Array(await crypto.subtle.wrapKey('pkcs8',privada,await proteccion(frase,sal,iteraciones),{name:'AES-CBC',iv}));
  const algoritmo=secuencia(oid(pbes2),secuencia(
    secuencia(oid(pbkdf2),secuencia(octetos(sal),entero(iteraciones),secuencia(oid(sha256),tlv(0x05,new Uint8Array())))),
    secuencia(oid(aes256),octetos(iv))));
  const base64=btoa(String.fromCharCode(...secuencia(algoritmo,octetos(cifrada))));
  return '-----BEGIN ENCRYPTED PRIVATE KEY-----\n'+base64.match(/.{1,64}/g)!.join('\n')+'\n-----END ENCRYPTED PRIVATE KEY-----\n';
}

export function leerPem(pem: string) {
  const cuerpo=pem.trim().match(/^-----BEGIN ENCRYPTED PRIVATE KEY-----\s+([A-Za-z0-9+/=\s]+)\s+-----END ENCRYPTED PRIVATE KEY-----$/);
  if (!cuerpo || pem.length>4096) throw new Error('Selecciona una clave privada PKCS#8 cifrada.');
  const der=new Der(Uint8Array.from(atob(cuerpo[1].replace(/\s/g,'')),c=>c.charCodeAt(0)));
  const contenedor=der.secuencia(); der.terminar();
  const alg=contenedor.secuencia(); alg.oid(pbes2);
  const parametros=alg.secuencia(); alg.terminar();
  const kdf=parametros.secuencia(); kdf.oid(pbkdf2);
  const kdfParams=kdf.secuencia(); kdf.terminar();
  const sal=kdfParams.leer(0x04), iter=kdfParams.entero();
  if (sal.length<8 || sal.length>64 || iter<1 || iter>2000000) throw new Error('Parámetros PKCS#8 fuera del rango admitido.');
  if (kdfParams.siguiente===0x02 && kdfParams.entero()!==32) throw new Error('Longitud de clave no compatible.');
  const prf=kdfParams.secuencia(); prf.oid(sha256);
  if (!prf.fin && prf.leer(0x05).length) throw new Error('PRF inválida.');
  prf.terminar(); kdfParams.terminar();
  const cifrado=parametros.secuencia(); cifrado.oid(aes256);
  const iv=cifrado.leer(0x04); cifrado.terminar(); parametros.terminar();
  const datos=contenedor.leer(0x04); contenedor.terminar();
  if (iv.length!==16 || datos.length===0 || datos.length%16!==0) throw new Error('Cifrado PKCS#8 inválido.');
  return {sal,iter,iv,datos};
}

export async function abrirPem(pem: string,frase: string,extraible=false) {
  const {sal,iter,iv,datos}=leerPem(pem);
  return crypto.subtle.unwrapKey('pkcs8',datos,await proteccion(frase,sal,iter),{name:'AES-CBC',iv},
    {name:'ECDSA',namedCurve:'P-256'},extraible,['sign']);
}
