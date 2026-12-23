import type { UiTableRow } from '../ui/collections';

export const archivosSbom = {
  repositorio: 'sbom.workspace.cdx.json',
  entrega: 'sbom.cdx.json',
} as const;

export type OrigenSbom = keyof typeof archivosSbom;

export interface ComponenteSbom extends UiTableRow {
  nombre: string;
  version: string | null;
  ecosistema: string | null;
  licencias: string | null;
  purl: string | null;
  tipo: string | null;
  referencia: string | null;
}

interface NodoSbom {
  nombre: string;
  version: string | null;
}

interface GrafoSbom {
  nodos: ReadonlyMap<string, NodoSbom>;
  salientes: ReadonlyMap<string, ReadonlySet<string>>;
  entrantes: ReadonlyMap<string, ReadonlySet<string>>;
  origenes: readonly string[];
  raizDeclarada: boolean;
}

export interface InventarioSbom {
  version: string;
  fecha: string;
  herramientas: string[];
  componentes: ComponenteSbom[];
  relaciones: number;
  grafo: GrafoSbom;
}

interface RutaDependencia {
  tipo: 'Directa' | 'Transitiva';
  pasos: NodoSbom[];
}

export interface DetalleDependenciaSbom {
  componente: ComponenteSbom;
  requeridoPor: NodoSbom[];
  rutas: RutaDependencia[];
  origen: boolean;
  raizDeclarada: boolean;
}
function objeto(valor: unknown): Record<string, unknown> {
  return valor && typeof valor === 'object' && !Array.isArray(valor) ? valor as Record<string, unknown> : {};
}

function texto(valor: unknown): string { return typeof valor === 'string' ? valor.trim() : ''; }

function lista(valor: unknown): unknown[] { return Array.isArray(valor) ? valor : []; }

function referencia(valor: unknown): string {
  return typeof valor === 'string' && valor.trim() ? valor : '';
}

function licencias(valor: unknown): string {
  const identificadores = lista(valor).map(elemento => {
    const entrada = objeto(elemento);
    const licencia = objeto(entrada['license']);
    return texto(entrada['expression']) || texto(licencia['id']) || texto(licencia['name']);
  }).filter(Boolean);
  return [...new Set(identificadores)].join(', ');
}

export function leerSbom(datos: unknown): InventarioSbom {
  const documento = objeto(datos);
  const version = texto(documento['specVersion']);
  if (documento['bomFormat'] !== 'CycloneDX' || !version ||
      ('components' in documento && !Array.isArray(documento['components']))) {
    throw new Error('El archivo no es un inventario CycloneDX legible.');
  }

  const componentes: ComponenteSbom[] = [];
  const pendientes = [...lista(documento['components'])].reverse();
  while (pendientes.length) {
    const componente = objeto(pendientes.pop());
    const nombre = texto(componente['name']);
    const grupo = texto(componente['group']);
    const purl = texto(componente['purl']);
    if (nombre) componentes.push({
      nombre: grupo ? grupo + '/' + nombre : nombre,
      version: texto(componente['version']) || null,
      ecosistema: /^pkg:([a-z0-9.+-]+)\//i.exec(purl)?.[1] || null,
      licencias: licencias(componente['licenses']) || null,
      purl: purl || null,
      tipo: texto(componente['type']) || null,
      referencia: referencia(componente['bom-ref']) || null,
    });
    for (const hijo of [...lista(componente['components'])].reverse()) pendientes.push(hijo);
  }

  const metadatos = objeto(documento['metadata']);
  const tools = metadatos['tools'];
  const fecha = texto(metadatos['timestamp']);
  const herramientas = (Array.isArray(tools) ? tools : lista(objeto(tools)['components'])).map(entrada => {
    const herramienta = objeto(entrada);
    return [texto(herramienta['name']), texto(herramienta['version'])].filter(Boolean).join(' ');
  }).filter(Boolean);
  const grafo = leerGrafo(componentes, objeto(metadatos['component']), lista(documento['dependencies']));
  const relaciones = [...grafo.salientes.values()].reduce((total, hijos) => total + hijos.size, 0);
  return { version, fecha: Number.isNaN(Date.parse(fecha)) ? '' : fecha, herramientas, componentes, relaciones, grafo };
}

function leerGrafo(componentes: ComponenteSbom[], principal: Record<string, unknown>, dependencias: unknown[]): GrafoSbom {
  const nodos = new Map<string, NodoSbom>();
  for (const componente of componentes) {
    if (componente.referencia) nodos.set(componente.referencia, componente);
  }
  const raiz = referencia(principal['bom-ref']);
  if (raiz && !nodos.has(raiz)) nodos.set(raiz, {
    nombre: principal['type'] === 'file' ? 'Componente principal del SBOM' : texto(principal['name']) || 'Componente principal del SBOM',
    version: texto(principal['version']) || null,
  });

  const salientes = new Map<string, Set<string>>();
  const entrantes = new Map<string, Set<string>>();
  for (const entrada of dependencias) {
    const dependencia = objeto(entrada);
    const ref = referencia(dependencia['ref']);
    if (!ref) continue;
    const hijos = salientes.get(ref) ?? new Set<string>();
    salientes.set(ref, hijos);
    for (const valor of lista(dependencia['dependsOn'])) {
      const hijo = referencia(valor);
      if (!hijo || hijo === ref) continue;
      hijos.add(hijo);
      const padres = entrantes.get(hijo) ?? new Set<string>();
      padres.add(ref);
      entrantes.set(hijo, padres);
    }
  }

  const raizDeclarada = !!(raiz && salientes.get(raiz)?.size);
  const origenes = raizDeclarada ? [raiz]
    : [...salientes].filter(([ref, hijos]) => nodos.has(ref) && hijos.size && !entrantes.has(ref)).map(([ref]) => ref);
  return { nodos, salientes, entrantes, origenes, raizDeclarada };
}

export function detallarDependencia(bom: InventarioSbom, componente: ComponenteSbom): DetalleDependenciaSbom {
  const { grafo } = bom;
  const ref = componente.referencia;
  const nodo = (clave: string): NodoSbom => grafo.nodos.get(clave) ?? { nombre: clave, version: null };
  const requeridoPor = ref ? [...(grafo.entrantes.get(ref) ?? [])].map(nodo) : [];
  const rutas: RutaDependencia[] = [];
  if (ref) {
    for (const origen of grafo.origenes) {
      if (origen === ref) continue;
      if (grafo.salientes.get(origen)?.has(ref)) rutas.push({ tipo: 'Directa', pasos: [nodo(origen), nodo(ref)] });
      const camino = caminoTransitivo(grafo, origen, ref);
      if (camino) rutas.push({ tipo: 'Transitiva', pasos: camino.map(nodo) });
    }
  }
  return { componente, requeridoPor, rutas, origen: !!ref && grafo.origenes.includes(ref), raizDeclarada: grafo.raizDeclarada };
}

function caminoTransitivo(grafo: GrafoSbom, origen: string, destino: string): string[] | undefined {
  const pasos = [origen];
  const anterior = new Map<string, string | null>([[origen, null]]);
  for (let i = 0; i < pasos.length; i++) {
    const padre = pasos[i];
    for (const hijo of grafo.salientes.get(padre) ?? []) {
      if (anterior.has(hijo) || (padre === origen && hijo === destino)) continue;
      anterior.set(hijo, padre);
      if (hijo === destino) {
        const camino = [destino];
        let paso: string | null = padre;
        while (paso !== null) {
          camino.push(paso);
          paso = anterior.get(paso) ?? null;
        }
        return camino.reverse();
      }
      pasos.push(hijo);
    }
  }
  return undefined;
}
