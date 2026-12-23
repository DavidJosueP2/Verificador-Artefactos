import { leerSbom } from './sbom-cyclonedx';
import { dibujarGrafoGeneral, dibujarGrafoSbom } from './sbom-grafo';

describe('dibujarGrafoSbom', () => {
  const bom = leerSbom({
    bomFormat: 'CycloneDX', specVersion: '1.6',
    components: ['app', 'api', 'router', 'http', 'aislado'].map(ref => ({ name: ref, 'bom-ref': ref }))
      .concat({ name: 'sin referencia', 'bom-ref': '' }),
    dependencies: [
      { ref: 'app', dependsOn: ['api'] },
      { ref: 'api', dependsOn: ['router', 'externo'] },
      { ref: 'router', dependsOn: ['http'] },
      { ref: 'http', dependsOn: ['router'] },
    ],
  });

  it('coloca consumidores a la izquierda y dependencias a la derecha sin inventar aristas', () => {
    const grafo = dibujarGrafoSbom(bom, bom.componentes[1], 1);
    expect(grafo.nodos.map(nodo => nodo.referencia)).toEqual(['app', 'api', 'externo', 'router']);
    expect(grafo.nodos[0].x).toBeLessThan(grafo.centro.x);
    expect(grafo.nodos[3].x).toBeGreaterThan(grafo.centro.x);
    expect(grafo.nodos[2].componente).toBeUndefined();
    expect(grafo.aristas.map(({ origen, destino }) => [origen.referencia, destino.referencia])).toEqual([
      ['app', 'api'], ['api', 'router'], ['api', 'externo'],
    ]);
  });

  it('amplía el alcance y conserva las dos direcciones de un ciclo sin duplicar sus nodos', () => {
    const grafo = dibujarGrafoSbom(bom, bom.componentes[1], 3);
    expect(grafo.nodos.map(nodo => nodo.referencia)).toEqual(['app', 'api', 'externo', 'router', 'http']);
    const conexiones = grafo.aristas.map(({ origen, destino }) => [origen.referencia, destino.referencia]);
    expect(conexiones).toContain(['router', 'http']);
    expect(conexiones).toContain(['http', 'router']);
  });

  it('permite abrir la ficha de un componente sin dependencias o sin referencia', () => {
    for (const componente of bom.componentes.slice(4)) {
      const grafo = dibujarGrafoSbom(bom, componente, 2);
      expect(grafo.nodos).toEqual([grafo.centro]);
      expect(grafo.centro.componente).toBe(componente);
      expect(grafo.aristas).toEqual([]);
    }
  });

  it('muestra en la vista general los componentes aislados y todas las referencias de las conexiones registradas', () => {
    const general = dibujarGrafoGeneral(bom);
    expect(general.centro).toBeUndefined();
    expect(general.nodos.map(nodo => nodo.nombre).sort()).toEqual([
      'aislado', 'api', 'app', 'externo', 'http', 'router', 'sin referencia',
    ]);
    expect(general.aristas.length).toBe(bom.relaciones);
    expect(new Set(general.nodos.map(nodo => `${nodo.x},${nodo.y}`)).size).toBe(general.nodos.length);
  });

  it('explora cadenas de más de diez saltos cuando se elige el alcance sin límite', () => {
    const refs = Array.from({ length: 14 }, (_, indice) => `paquete-${indice}`);
    const cadena = leerSbom({
      bomFormat: 'CycloneDX', specVersion: '1.6',
      components: refs.map(ref => ({ name: ref, 'bom-ref': ref })),
      dependencies: refs.slice(0, -1).map((ref, indice) => ({ ref, dependsOn: [refs[indice + 1]] })),
    });
    const cinco = dibujarGrafoSbom(cadena, cadena.componentes[0], 5);
    const completo = dibujarGrafoSbom(cadena, cadena.componentes[0], Infinity);
    expect(cinco.nodos.length).toBe(6);
    expect(completo.nodos.length).toBe(refs.length);
    expect(completo.aristas.length).toBe(refs.length - 1);
  });
});
