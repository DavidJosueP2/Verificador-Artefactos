import satisfies from 'semver/functions/satisfies';

export interface Entorno {
  id: string;
  nodo: string;
  jdk: number;
  gradle?: string;
  activo: boolean;
  estado: string;
  imagen?: string;
  respaldo: boolean;
  fecha?: string;
  usos: number;
}

export interface Catalogo {
  entornos: Entorno[];
  conectado: boolean;
  operador: boolean;
}

export interface Requisitos {
  parcial?: boolean;
  arbolParcial?: boolean;
  presentes?: string[];
  directorios?: string[];
  archivos: ArchivoRequisito[];
}

export interface ArchivoRequisito {
  ruta: string;
  herramienta?: string;
  java?: string;
  node?: string;
  angular?: string;
  gestor?: string;
  script?: string;
  workspaces?: string[];
  modulos?: string[];
  tipoBuild?: string;
  config?: string;
  salida?: string;
  certezaSalida?: 'declarada' | 'convencion';
  proyectoAngular?: string;
  configuracionAngular?: string;
  proyectosAngular?: { nombre: string; salida?: string; configuraciones?: Record<string, string> }[];
}

export type EcosistemaEntorno = 'npm' | 'maven' | 'gradle';

export function ecosistemaEntorno(e: Entorno): EcosistemaEntorno {
  if (e.gradle || e.id.startsWith('gradle')) return 'gradle';
  if (e.jdk) return 'maven';
  return 'npm';
}

export function iconoEcosistema(ecosistema: EcosistemaEntorno): string {
  return 'assets/ecosistemas/' + ecosistema + '.svg';
}

export function ecosistemasConfigurados(proyecto: {
  comando: string | null;
  entorno?: string | null;
  componentes?: readonly { entorno: string; comando: string }[] | null;
}): EcosistemaEntorno[] {
  if (!proyecto.comando && !proyecto.componentes?.length) return [];
  const usados = new Set<EcosistemaEntorno>();
  const partes = proyecto.componentes?.length ? proyecto.componentes :
    [{ entorno: proyecto.entorno ?? '', comando: proyecto.comando ?? '' }];
  for (const { entorno, comando } of partes) {
    const npm = /\b(?:npm|npx|node)(?:\.cmd)?\b/.test(comando);
    const maven = /\bmvnw?\b/.test(comando);
    const gradle = /\bgradlew?\b/.test(comando);
    if (!entorno) {
      // Los proyectos anteriores al catálogo conservan el comando y la imagen predeterminada del constructor.
      if (npm || (!maven && !gradle)) usados.add('npm');
      if (maven) usados.add('maven');
      if (gradle) usados.add('gradle');
      continue;
    }
    if (entorno.startsWith('node') || entorno.includes('-node')) usados.add('npm');
    if (entorno.startsWith('gradle') || (entorno.startsWith('java') && gradle)) usados.add('gradle');
    if (entorno.startsWith('maven') || (entorno.startsWith('java') && (maven || !gradle))) usados.add('maven');
  }
  return [...usados];
}

export function iconoEntorno(e: Entorno): string {
  return iconoEcosistema(ecosistemaEntorno(e));
}

export function nombreEntorno(e: Entorno): string {
  return [!e.jdk && e.nodo ? 'npm' : '', e.jdk ? 'Java ' + e.jdk : '', e.nodo ? 'Node ' + e.nodo : '', e.id.startsWith('maven') || (e.jdk && e.nodo) ? 'Maven 3.9.11' : '',
    e.gradle ? 'Gradle ' + e.gradle : ''].filter(Boolean).join(' · ');
}

export const estadosEntorno: Record<string,string> = {
  PENDIENTE: 'En cola', COMPROBANDO: 'Comprobando', RESTAURANDO: 'Restaurando copia',
  DESCARGANDO: 'Descargando', CONSTRUYENDO: 'Construyendo', RESPALDANDO: 'Guardando copia',
  LISTO: 'Disponible', SIN_RESPALDO: 'Sin respaldo', ERROR: 'Error de preparación', DISTINTA: 'Imagen modificada',
};

// https://angular.dev/reference/versions
const angularNode: Record<number,string> = {
  15: '^18.10.0', 16: '^18.10.0', 17: '^18.13.0 || ^20.9.0',
  18: '^18.19.1 || ^20.11.1 || ^22.0.0', 19: '^18.19.1 || ^20.11.1 || ^22.0.0',
  20: '^20.19.0 || ^22.12.0 || ^24.0.0', 21: '^20.19.0 || ^22.12.0 || ^24.0.0',
  22: '^22.22.3 || ^24.15.0 || ^26.0.0',
};

export function recomendar(entornos: Entorno[], requisitos: Requisitos, comando: string) {
  const {archivos} = requisitos;
  const rangos: string[] = [];
  const java = new Set<number>();
  const pistas = new Set<string>();
  let incierto = !!requisitos.parcial;
  const gradle = /\bgradlew?\b/.test(comando) || archivos.some(a => a.herramienta === 'Gradle');
  const usaJava = gradle || /\b(mvnw?|java|javac)\b/.test(comando) || archivos.some(a => a.herramienta || a.java);
  for (const a of archivos) {
    if (a.java) { java.add(Number(a.java)); pistas.add('Java ' + a.java); }
    if (a.node) {
      pistas.add('Node ' + a.node);
      if (/^(lts\/\*|node|stable)$/i.test(a.node)) incierto = true;
      else rangos.push(a.node);
    }
    if (a.angular) {
      const major = Number(a.angular.match(/\d+/)?.[0]);
      pistas.add('Angular ' + (major || a.angular));
      if (angularNode[major]) rangos.push(angularNode[major]);
      else incierto = true;
    }
  }
  if (gradle) pistas.add('Gradle');
  else if (usaJava) pistas.add('Maven');
  const candidatas = entornos.filter(e => Boolean(e.jdk) === usaJava && (!gradle || e.gradle) && (!usaJava || gradle || !e.id.startsWith('gradle'))
    && (!java.size || (java.size === 1 && java.has(e.jdk))) && (!e.nodo || rangos.every(r => satisfies(e.nodo, r))));
  // Una imagen ya preparada solo desempata entre combinaciones compatibles.
  const puntos = (e: Entorno) => (e.jdk === 21 ? 100 : 0) + (e.nodo.startsWith('22.') ? 50 : 0)
    + (!gradle && e.id === 'java21-node22' ? 10 : 0) + (e.activo ? 5 : 0) + (parseInt(e.nodo,10) || 0);
  candidatas.sort((a,b) => puntos(b) - puntos(a));
  const compatibles = candidatas.map(e => e.id);
  const resumen = Array.from(pistas).join(' · ');
  const aviso = !compatibles.length ? 'Ningún entorno cumple todos los requisitos detectados. Revisa las versiones y elige manualmente.'
    : incierto ? 'La detección fue parcial. Comprueba las versiones antes de guardar.'
    : !archivos.length ? 'Sin manifiestos detectados. Se usa el comando y el entorno predeterminado.' : '';
  return { id: candidatas[0]?.id ?? '', compatibles, resumen, aviso };
}
