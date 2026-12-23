import { ComponenteSbom, InventarioSbom } from './sbom-cyclonedx';

export const anchoNodo = 192;
export const altoNodo = 56;
const anchoColumna = 270;
const altoFila = 76;
const margen = 40;

export interface NodoGrafoSbom {
  referencia: string;
  nombre: string;
  componente?: ComponenteSbom;
  x: number;
  y: number;
}

interface AristaGrafoSbom {
  origen: NodoGrafoSbom;
  destino: NodoGrafoSbom;
  trazado: string;
  trazadoCompacto: string;
}

export interface VistaGrafoSbom {
  centro?: NodoGrafoSbom;
  nodos: NodoGrafoSbom[];
  aristas: AristaGrafoSbom[];
  ancho: number;
  alto: number;
}

function distancias(adyacencias: ReadonlyMap<string, ReadonlySet<string>>, ref: string, saltos: number): Map<string, number> {
  const niveles = new Map([[ref, 0]]);
  for (const [actual, nivel] of niveles) {
    if (nivel >= saltos) continue;
    for (const vecino of adyacencias.get(actual) ?? []) {
      if (!niveles.has(vecino)) niveles.set(vecino, nivel + 1);
    }
  }
  return niveles;
}

function trazarArista(origen: NodoGrafoSbom, destino: NodoGrafoSbom): string {
  const derecha = origen.x <= destino.x;
  const x1 = origen.x + (derecha ? anchoNodo : 0);
  const y1 = origen.y + altoNodo / 2;
  const x2 = destino.x + (origen.x >= destino.x ? anchoNodo : 0);
  const y2 = destino.y + altoNodo / 2;
  const curva = origen.x === destino.x ? x1 + 30 : (x1 + x2) / 2;
  return `M ${x1} ${y1} C ${curva} ${y1}, ${curva} ${y2}, ${x2} ${y2}`;
}

function aristasRegistradas(bom: InventarioSbom, nodos: ReadonlyMap<string, NodoGrafoSbom>): AristaGrafoSbom[] {
  const aristas: AristaGrafoSbom[] = [];
  for (const [clave, origen] of nodos) {
    for (const hijo of bom.grafo.salientes.get(clave) ?? []) {
      const destino = nodos.get(hijo);
      if (!destino) continue;
      aristas.push({
        origen, destino, trazado: trazarArista(origen, destino),
        trazadoCompacto: `M ${origen.x + anchoNodo / 2} ${origen.y + altoNodo / 2} L ${destino.x + anchoNodo / 2} ${destino.y + altoNodo / 2}`,
      });
    }
  }
  return aristas;
}

export function dibujarGrafoGeneral(bom: InventarioSbom): VistaGrafoSbom {
  const { entrantes, salientes, nodos: componentes, origenes } = bom.grafo;
  const conSalidas = [...salientes].filter(([, hijos]) => hijos.size).map(([ref]) => ref);
  const vistos = new Set<string>();
  const grupos: string[][] = [];
  for (const ref of [...origenes, ...conSalidas]) {
    if (vistos.has(ref)) continue;
    const grupo = [ref];
    vistos.add(ref);
    for (const actual of grupo) {
      for (const vecinos of [salientes.get(actual), entrantes.get(actual)]) {
        for (const vecino of vecinos ?? []) {
          if (vistos.has(vecino)) continue;
          vistos.add(vecino);
          grupo.push(vecino);
        }
      }
    }
    grupos.push(grupo);
  }

  const agrupadas = grupos.sort((a, b) => b.length - a.length).flat();
  const ubicados = new Set(agrupadas.map(ref => componentes.get(ref)));
  const aislados = bom.componentes.filter(paquete => !ubicados.has(paquete))
    .sort((a, b) => a.nombre.localeCompare(b.nombre, 'es'));
  const total = agrupadas.length + aislados.length;
  const filas = Math.max(1, Math.ceil(Math.sqrt(total * 2)));
  const posicion = (indice: number) => ({
    x: margen + Math.floor(indice / filas) * anchoColumna,
    y: margen + (indice % filas) * altoFila,
  });
  const nodos = new Map(agrupadas.map((ref, i) => {
    const componente = componentes.get(ref);
    return [ref, { referencia: ref, nombre: componente?.nombre ?? ref, componente, ...posicion(i) }];
  }));
  return {
    nodos: [...nodos.values(), ...aislados.map((componente, i) => ({
      referencia: componente.referencia ?? '', nombre: componente.nombre, componente, ...posicion(agrupadas.length + i),
    }))],
    aristas: aristasRegistradas(bom, nodos),
    ancho: margen * 2 + anchoNodo + Math.max(0, Math.ceil(total / filas) - 1) * anchoColumna,
    alto: margen * 2 + altoNodo + Math.max(0, Math.min(total, filas) - 1) * altoFila,
  };
}

export function dibujarGrafoSbom(bom: InventarioSbom, componente: ComponenteSbom, saltos: number): VistaGrafoSbom & { centro: NodoGrafoSbom } {
  const { entrantes, salientes, nodos: componentes } = bom.grafo;
  const ref = componente.referencia ?? '';
  const dependen = distancias(entrantes, ref, saltos);
  const dependencias = distancias(salientes, ref, saltos);
  const columnas = new Map<number, string[]>([[0, [ref]]]);
  for (const vecino of new Set([...dependen.keys(), ...dependencias.keys()])) {
    if (vecino === ref) continue;
    const izquierda = dependen.get(vecino) ?? Infinity;
    const derecha = dependencias.get(vecino) ?? Infinity;
    const columna = izquierda < derecha ? -izquierda : derecha;
    const refs = columnas.get(columna) ?? [];
    refs.push(vecino);
    columnas.set(columna, refs);
  }

  const indices = [...columnas.keys()].sort((a, b) => a - b);
  const filas = Math.max(...Array.from(columnas.values(), columna => columna.length));
  const nodos = new Map<string, NodoGrafoSbom>();
  const nombre = (clave: string) => componentes.get(clave)?.nombre ?? clave;
  indices.forEach((nivel, columna) => {
    const refs = columnas.get(nivel)!.sort((a, b) => nombre(a).localeCompare(nombre(b), 'es'));
    refs.forEach((clave, fila) => {
      const paquete = clave === ref ? componente : componentes.get(clave);
      nodos.set(clave, {
        referencia: clave, nombre: paquete?.nombre ?? clave, componente: paquete,
        x: margen + columna * anchoColumna,
        y: margen + (fila + (filas - refs.length) / 2) * altoFila,
      });
    });
  });

  return {
    centro: nodos.get(ref)!, nodos: [...nodos.values()], aristas: aristasRegistradas(bom, nodos),
    ancho: margen * 2 + anchoNodo + (indices.length - 1) * anchoColumna,
    alto: margen * 2 + altoNodo + (filas - 1) * altoFila,
  };
}
