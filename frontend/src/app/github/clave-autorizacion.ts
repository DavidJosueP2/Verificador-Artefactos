// El servidor recibe únicamente la SPKI pública y la firma de los bytes revisados.
export interface Respaldo {
  version: 1;
  publica: string;
  sal: string;
  iv: string;
  cifrada: string;
}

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

export async function crearClave(frase: string): Promise<Respaldo> {
  if (frase.trim().length < 12) throw new Error('Usa al menos 12 caracteres.');
  const par = await crypto.subtle.generateKey(curva, true, ['sign', 'verify']);
  const sal = crypto.getRandomValues(new Uint8Array(16));
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const spki = await crypto.subtle.exportKey('spki', par.publicKey);
  const cifrada = await crypto.subtle.wrapKey('pkcs8', par.privateKey, await proteccion(frase, sal),
    { name: 'AES-GCM', iv, additionalData: spki });
  return { version: 1, publica: base64(spki), sal: base64(sal), iv: base64(iv), cifrada: base64(cifrada) };
}

export async function comprobarClave(copia: Respaldo, pin: string): Promise<string> {
  if (copia.version !== 1 || bytes(copia.sal).length !== 16 || bytes(copia.iv).length !== 12
      || bytes(copia.cifrada).length > 512) throw new Error('Copia inválida.');
  const spki = bytes(copia.publica);
  await crypto.subtle.importKey('spki', spki, curva, false, ['verify']);
  const digest = new Uint8Array(await crypto.subtle.digest('SHA-256', spki));
  const huella = Array.from(digest, b => b.toString(16).padStart(2, '0')).join('');
  if (pin && huella !== pin) throw new Error('La clave no coincide con la registrada.');
  return huella;
}

export async function firmar(copia: Respaldo, frase: string, documento: string): Promise<string> {
  const spki = bytes(copia.publica);
  const privada = await crypto.subtle.unwrapKey('pkcs8', bytes(copia.cifrada),
    await proteccion(frase, bytes(copia.sal)),
    { name: 'AES-GCM', iv: bytes(copia.iv), additionalData: spki }, curva, false, ['sign']);
  const datos = texto.encode(documento);
  const firma = await crypto.subtle.sign(algoritmo, privada, datos);
  const publica = await crypto.subtle.importKey('spki', spki, curva, false, ['verify']);
  if (!await crypto.subtle.verify(algoritmo, publica, firma, datos)) throw new Error('Firma inválida.');
  return base64(firma);
}
