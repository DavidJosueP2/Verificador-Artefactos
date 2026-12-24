import type { UiTableRow } from '../ui/collections';

export const archivosSbom = {
  repositorio: 'sbom.workspace.cdx.json',
  entrega: 'sbom.cdx.json',
} as const;

export type OrigenSbom = keyof typeof archivosSbom;

export const relacionesSbom = ['Directa', 'Transitiva', 'Directa y transitiva', 'Origen del grafo', 'No determinada'] as const;
export type RelacionSbom = typeof relacionesSbom[number];

export interface ComponenteSbom extends UiTableRow {
  nombre: string;
  version: string | null;
  ecosistema: string | null;
  licencias: string | null;
  licenciasRegistradas: readonly string[];
  purl: string | null;
  tipo: string | null;
  referencia: string | null;
  relacion: RelacionSbom;
}

interface NodoSbom {
  nombre: string;
  version: string | null;
  componente?: ComponenteSbom;
}

interface GrafoSbom {
  nodos: ReadonlyMap<string, ComponenteSbom>;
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

function licencias(valor: unknown): string[] {
  const identificadores = lista(valor).map(elemento => {
    const entrada = objeto(elemento);
    const licencia = objeto(entrada['license']);
    return texto(entrada['expression']) || texto(licencia['id']) || texto(licencia['name']);
  }).filter(Boolean);
  return [...new Set(identificadores)];
}

function leerComponente(datos: Record<string, unknown>, nombre: string): ComponenteSbom {
  const grupo = texto(datos['group']);
  const purl = texto(datos['purl']);
  const licenciasRegistradas = licencias(datos['licenses']);
  return {
    nombre: grupo ? grupo + '/' + nombre : nombre,
    version: texto(datos['version']) || null,
    ecosistema: /^pkg:([a-z0-9.+-]+)\//i.exec(purl)?.[1] || null,
    licencias: licenciasRegistradas.join(', ') || null,
    licenciasRegistradas,
    purl: purl || null,
    tipo: texto(datos['type']) || null,
    referencia: referencia(datos['bom-ref']) || null,
    relacion: 'No determinada',
  };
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
    if (nombre) componentes.push(leerComponente(componente, nombre));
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
  clasificarComponentes(grafo);
  const relaciones = [...grafo.salientes.values()].reduce((total, hijos) => total + hijos.size, 0);
  return { version, fecha: Number.isNaN(Date.parse(fecha)) ? '' : fecha, herramientas, componentes, relaciones, grafo };
}

function leerGrafo(componentes: ComponenteSbom[], principal: Record<string, unknown>, dependencias: unknown[]): GrafoSbom {
  const nodos = new Map<string, ComponenteSbom>();
  for (const componente of componentes) {
    if (componente.referencia) nodos.set(componente.referencia, componente);
  }
  const raiz = referencia(principal['bom-ref']);
  if (raiz && !nodos.has(raiz)) {
    const nombre = principal['type'] === 'file' ? '' : texto(principal['name']);
    nodos.set(raiz, leerComponente(principal, nombre || 'Componente principal del SBOM'));
  }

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

function clasificarComponentes(grafo: GrafoSbom): void {
  const origenes = new Set(grafo.origenes);
  const primeros = new Map<string, Set<string>>();
  const pendientes: { ref: string; primero: string }[] = [];

  function encolar(ref: string, primero: string): void {
    if (origenes.has(ref)) return;
    const saltos = primeros.get(ref) ?? new Set<string>();
    // Dos primeros saltos bastan para distinguir una ruta propia de otra que pasa por un paquete intermedio.
    if (saltos.size === 2 || saltos.has(primero)) return;
    saltos.add(primero);
    primeros.set(ref, saltos);
    pendientes.push({ ref, primero });
  }

  for (const origen of origenes) {
    for (const hijo of grafo.salientes.get(origen) ?? []) encolar(hijo, hijo);
  }
  for (let i = 0; i < pendientes.length; i++) {
    const { ref, primero } = pendientes[i];
    for (const hijo of grafo.salientes.get(ref) ?? []) encolar(hijo, primero);
  }

  for (const [ref, componente] of grafo.nodos) {
    const saltos = primeros.get(ref);
    const directa = saltos?.has(ref) ?? false;
    const transitiva = !!saltos && saltos.size > Number(directa);
    if (directa && transitiva) componente.relacion = 'Directa y transitiva';
    else if (directa) componente.relacion = 'Directa';
    else if (transitiva) componente.relacion = 'Transitiva';
    else if (origenes.has(ref)) componente.relacion = 'Origen del grafo';
  }
}

export function detallarDependencia(bom: InventarioSbom, componente: ComponenteSbom): DetalleDependenciaSbom {
  const { grafo } = bom;
  const ref = componente.referencia;
  const nodo = (clave: string): NodoSbom => {
    const paquete = grafo.nodos.get(clave);
    return paquete ? { nombre: paquete.nombre, version: paquete.version, componente: paquete } : { nombre: clave, version: null };
  };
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
