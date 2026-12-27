import { ArchivoRequisito, Requisitos } from './entornos';
import type { Componente } from './proyectos.api';

export interface PropuestaCompilacion extends Omit<Componente, 'entorno'> {
  manifiesto: string;
  raiz: string;
  certezaSalida?: 'declarada' | 'convencion';
}

const npmCi = 'npm ci --offline --no-audit --no-fund';
const maven = 'mvn -B -o -DskipTests';
const directorio = (ruta: string) => ruta.split('/').slice(0, -1).join('/');
const unir = (raiz: string, ruta: string) => raiz ? raiz + '/' + ruta : ruta;
const dentro = (ruta: string, raiz: string) => raiz ? ruta.startsWith(raiz + '/') : !!ruta;

export function rutaRelativaValida(ruta: string): boolean {
  return /^[a-zA-Z0-9_.-]+(?:\/[a-zA-Z0-9_.-]+)*$/.test(ruta) && ruta.length <= 220
    && !ruta.split('/').some(segmento => segmento === '.' || segmento === '..');
}

function coincide(patron: string, ruta: string): boolean {
  const partes = patron.replace(/^\.\//, '').replace(/\/$/, '').split('/');
  const segmentos = ruta.split('/');
  const recursivo = partes.indexOf('**');
  if (partes.lastIndexOf('**') !== recursivo) return false;
  const literal = (p: string, s: string) => {
    if ((p.match(/\*/g) ?? []).length > 1) return false;
    const expresion = p.split(/(\*|\?)/).map(t => t === '*' ? '.*' : t === '?' ? '.' : t.replace(/[.*+?^${}()|[\]\\]/g, '\\$&'));
    return new RegExp('^' + expresion.join('') + '$').test(s);
  };
  if (recursivo < 0) return partes.length === segmentos.length && partes.every((p,i) => literal(p,segmentos[i]));
  if (segmentos.length < partes.length - 1) return false;
  const prefijo = partes.slice(0,recursivo), sufijo = partes.slice(recursivo + 1);
  return prefijo.every((p,i) => literal(p,segmentos[i])) &&
    sufijo.every((p,i) => literal(p,segmentos[segmentos.length - sufijo.length + i]));
}

function salidaNpm(a: ArchivoRequisito, archivos: readonly ArchivoRequisito[]): { salida?: string; certezaSalida?: 'declarada' | 'convencion' } {
  if (a.salida) return a;
  const raiz = directorio(a.ruta);
  const buscar = (nombre: string) => archivos.find(f => f.ruta === unir(raiz, nombre));
  if (a.tipoBuild === 'angular') {
    const proyectos = buscar('angular.json')?.proyectosAngular ?? [];
    const p = a.proyectoAngular ? proyectos.find(i => i.nombre === a.proyectoAngular) : proyectos.length === 1 ? proyectos[0] : undefined;
    const salida = a.configuracionAngular ? p?.configuraciones?.[a.configuracionAngular] : p?.salida;
    return salida ? { salida, certezaSalida: 'declarada' } : {};
  }
  if (a.tipoBuild === 'vite') {
    const config = archivos.find(f => directorio(f.ruta) === raiz && /^vite\.config\.[cm]?[jt]s$/.test(f.ruta.split('/').pop()!));
    return config ?? { salida: 'dist', certezaSalida: 'convencion' };
  }
  if (a.tipoBuild === 'nest' || a.tipoBuild === 'typescript') {
    const configNest = buscar('nest-cli.json')?.config;
    let config = buscar(a.config || configNest || (a.tipoBuild === 'nest' ? 'tsconfig.build.json' : 'tsconfig.json'));
    const visitados = new Set<string>();
    while (config && !visitados.has(config.ruta)) {
      if (config.salida) {
        const carpeta = directorio(config.ruta).slice(raiz.length + (raiz && directorio(config.ruta) !== raiz ? 1 : 0));
        return { salida: unir(carpeta,config.salida), certezaSalida: config.certezaSalida };
      }
      visitados.add(config.ruta);
      const rutaBase = config.config ? unir(directorio(config.ruta), config.config) : '';
      config = rutaBase ? archivos.find(f => f.ruta === rutaBase) : undefined;
    }
    if (!a.config && !configNest && a.tipoBuild === 'nest') {
      return buscar('tsconfig.json')?.salida ? buscar('tsconfig.json')! : { salida: 'dist', certezaSalida: 'convencion' };
    }
  }
  return {};
}

export function detectarCompilacion(requisitos: Requisitos): PropuestaCompilacion[] {
  const archivos = requisitos.archivos;
  const presentes = new Set(requisitos.presentes ?? []);
  const paquetes = archivos.filter(a => a.ruta.split('/').pop() === 'package.json');
  const poms = archivos.filter(a => a.ruta.split('/').pop() === 'pom.xml');
  const gradles = archivos.filter(a => /(?:^|\/)build\.gradle(?:\.kts)?$/.test(a.ruta));
  const propuestas: PropuestaCompilacion[] = [];
  const nombre = (raiz: string, herramienta: string) => (raiz.split('/').pop() || herramienta).slice(0, 60);

  for (const a of paquetes) {
    const raiz = directorio(a.ruta);
    const padres = paquetes.filter(p => p !== a && dentro(raiz, directorio(p.ruta)) &&
      p.workspaces?.some(patron => coincide(patron, raiz.slice(directorio(p.ruta).length + (directorio(p.ruta) ? 1 : 0)))));
    const padre = padres.sort((a, b) => b.ruta.length - a.ruta.length)[0];
    const trabajo = padre ? directorio(padre.ruta) : raiz;
    const workspace = padre ? raiz.slice(trabajo.length + (trabajo ? 1 : 0)) : '';
    const tieneHijos = a.workspaces?.some(patron => paquetes.some(p => p !== a && p.script && dentro(directorio(p.ruta), raiz) &&
      coincide(patron, directorio(p.ruta).slice(raiz.length + (raiz ? 1 : 0)))));
    const tieneSubproyectos = paquetes.some(p => p !== a && p.script && dentro(directorio(p.ruta), raiz));
    if ((tieneHijos && !a.tipoBuild && !a.salida) || (!a.script && (padre || tieneSubproyectos))) continue;
    const gestor = padre?.gestor || a.gestor;
    const lockNpm = presentes.has(unir(trabajo,'package-lock.json')) || presentes.has(unir(trabajo,'npm-shrinkwrap.json'));
    const otroLock = presentes.has(unir(trabajo,'pnpm-lock.yaml')) || presentes.has(unir(trabajo,'yarn.lock'));
    const npm = (!gestor || gestor === 'npm') && (lockNpm || !otroLock);
    const salida = salidaNpm(a, archivos);
    propuestas.push({ nombre: nombre(raiz,'Aplicación'), directorio: trabajo, raiz, manifiesto: a.ruta,
      comando: a.script && npm && (!workspace || rutaRelativaValida(workspace)) ? `${npmCi} && npm run ${a.script}${workspace ? ' --workspace ' + workspace : ''}` : '',
      salidas: salida.salida && rutaRelativaValida(salida.salida) ? unir(workspace, salida.salida) : '', certezaSalida: salida.certezaSalida });
  }
  for (const a of poms) {
    const raiz = directorio(a.ruta);
    if (a.tipoBuild === 'pom' && poms.some(p => p !== a && dentro(directorio(p.ruta), raiz))) continue;
    const padre = poms.filter(p => p.tipoBuild === 'pom' && p !== a && p.modulos?.some(modulo => {
      const ruta = unir(directorio(p.ruta), modulo);
      return raiz === ruta || dentro(raiz, ruta);
    }))
      .sort((a,b) => b.ruta.length - a.ruta.length)[0];
    const trabajo = padre ? directorio(padre.ruta) : raiz;
    const modulo = padre ? raiz.slice(trabajo.length + (trabajo ? 1 : 0)) : '';
    propuestas.push({ nombre: nombre(raiz, 'Backend'), directorio: trabajo, raiz, manifiesto: a.ruta,
      comando: `${maven}${modulo && rutaRelativaValida(modulo) ? ' -pl ' + modulo + ' -am' : ''} package`,
      salidas: a.salida && rutaRelativaValida(a.salida) ? unir(modulo,a.salida) : '', certezaSalida: a.certezaSalida });
  }
  for (const a of gradles) {
    const raiz = directorio(a.ruta);
    if (poms.some(p => directorio(p.ruta) === raiz)) continue;
    const padre = gradles.find(p => p !== a && dentro(raiz, directorio(p.ruta)) &&
      (presentes.has(unir(directorio(p.ruta),'settings.gradle')) || presentes.has(unir(directorio(p.ruta),'settings.gradle.kts'))));
    if (padre) continue;
    const agregador = presentes.has(unir(raiz,'settings.gradle')) || presentes.has(unir(raiz,'settings.gradle.kts'));
    const hijos = agregador ? gradles.filter(p => p !== a && dentro(directorio(p.ruta), raiz)) : [];
    const salidas = hijos.length ? hijos.flatMap(p => p.salida && rutaRelativaValida(p.salida)
      ? [unir(directorio(p.ruta).slice(raiz.length + (raiz ? 1 : 0)),p.salida)] : [])
      : a.salida && rutaRelativaValida(a.salida) ? [a.salida] : [];
    propuestas.push({ nombre: nombre(raiz,'Backend'), directorio: raiz, raiz, manifiesto: a.ruta,
      comando: 'gradle --offline build', salidas: salidas.join('\n'), certezaSalida: hijos.length ? 'convencion' : a.certezaSalida });
  }
  propuestas.sort((a, b) => a.raiz.localeCompare(b.raiz) || a.manifiesto.localeCompare(b.manifiesto));
  // Los nombres identifican componentes incluso cuando varios módulos comparten el nombre de carpeta.
  const nombres = new Set<string>();
  for (const p of propuestas) {
    const original = p.nombre;
    let sufijo = 2;
    while (nombres.has(p.nombre.toLowerCase())) p.nombre = original.slice(0, 55) + '-' + sufijo++;
    nombres.add(p.nombre.toLowerCase());
  }
  return propuestas;
}

export function validarRutasComponentes(partes: readonly Componente[]): string | undefined {
  const rutas: string[] = [];
  if (!partes.length || partes.length > 12) return 'Define de 1 a 12 componentes.';
  for (const c of partes) {
    const nombre = c.nombre.trim() || 'el componente';
    const dir = c.directorio.trim();
    if (dir && !rutaRelativaValida(dir)) return `Directorio inválido en ${nombre}.`;
    if (!c.salidas.trim() || c.salidas.length > 1600) return `Indica las salidas de ${nombre}.`;
    for (const s of c.salidas.trim().split(/\r?\n/)) {
      const salida = s.trim();
      if (!rutaRelativaValida(salida)) return `Ruta de salida inválida en ${nombre}.`;
      const completa = unir(dir,salida);
      if (!rutaRelativaValida(completa)) return `Ruta de salida demasiado larga en ${nombre}.`;
      const ruta = completa.toLowerCase() + '/';
      if (rutas.some(anterior => anterior.startsWith(ruta) || ruta.startsWith(anterior))) return 'Las rutas de salida se superponen.';
      rutas.push(ruta);
    }
  }
  if (rutas.length > 12) return 'Indica hasta doce rutas de salida en total.';
  if (rutas.join('').length > 1601) return 'Las rutas de salida conjuntas superan el límite permitido.';
  return undefined;
}

export function nombresValidos(partes: readonly Componente[]): boolean {
  const nombres = partes.map(c => c.nombre.trim().toLowerCase());
  return !!nombres.length && nombres.every(n => /^[\p{L}0-9 _.-]{1,60}$/u.test(n)) && new Set(nombres).size === nombres.length;
}
