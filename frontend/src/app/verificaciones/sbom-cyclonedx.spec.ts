import { detallarDependencia, leerSbom } from './sbom-cyclonedx';

describe('leerSbom', () => {
  it('lee el formato y la herramienta aunque el archivo no tenga componentes', () => {
    const sbom = leerSbom({ bomFormat: 'CycloneDX', specVersion: '1.6', metadata: {
      tools: { components: [{ name: 'syft', version: '1.38.2' }] },
      component: { type: 'file', name: 'directorio de análisis' },
    } });

    expect(sbom.componentes).toEqual([]);
    expect(sbom.herramientas).toEqual(['syft 1.38.2']);
    expect(sbom.version).toBe('1.6');
  });

  it('muestra componentes agrupados, versiones y licencias registradas', () => {
    const sbom = leerSbom({ bomFormat: 'CycloneDX', specVersion: '1.4', metadata: { tools: [{ name: 'syft' }] },
      components: [{ name: 'servidor', components: [{ group: 'org.example', name: 'biblioteca', version: '1.0',
        purl: 'pkg:maven/org.example/biblioteca@1.0', licenses: [{ license: { id: 'Apache-2.0' } }, { expression: 'MIT OR ISC' }],
      }] }], dependencies: [{ ref: 'servidor', dependsOn: ['biblioteca'] }],
    });

    expect(sbom.componentes.length).toBe(2);
    expect(sbom.componentes[1]).toEqual(jasmine.objectContaining({ nombre: 'org.example/biblioteca', version: '1.0', ecosistema: 'maven',
      licencias: 'Apache-2.0, MIT OR ISC' }));
    expect(sbom.componentes[1].licenciasRegistradas).toEqual(['Apache-2.0', 'MIT OR ISC']);
    expect(sbom.herramientas).toEqual(['syft']);
    expect(sbom.relaciones).toBe(1);
  });

  it('rechaza una lista de componentes ilegible', () => {
    expect(() => leerSbom({ bomFormat: 'CycloneDX', specVersion: '1.6', components: {} })).toThrow();
  });

  it('conserva cada valor de licencia para filtrar sin partir las expresiones ni los nombres que llevan comas', () => {
    const sbom = leerSbom({ bomFormat: 'CycloneDX', specVersion: '1.6', components: [
      { name: 'ejemplo', licenses: [{ license: { name: 'Licencia local, revisión 2' } }, { expression: '(MIT OR ISC)' },
        { expression: '(MIT OR ISC)' }] }, { name: 'sin licencia' },
    ] });

    expect(sbom.componentes[0].licenciasRegistradas).toEqual(['Licencia local, revisión 2', '(MIT OR ISC)']);
    expect(sbom.componentes[1].licenciasRegistradas).toEqual([]);
  });

  it('conserva las rutas directas e indirectas al mismo paquete desde la raíz declarada', () => {
    const bom = leerSbom({ bomFormat: 'CycloneDX', specVersion: '1.6', metadata: { component: { 'bom-ref': 'proyecto', name: 'Proyecto' } },
      components: [{ 'bom-ref': 'api', name: 'api' }, { 'bom-ref': 'util-1', name: 'util', version: '1' },
        { 'bom-ref': 'util-2', name: 'util', version: '2' }],
      dependencies: [{ ref: 'proyecto', dependsOn: ['api', 'util-1'] }, { ref: 'api', dependsOn: ['util-1'] },
        { ref: 'util-1', dependsOn: ['api'] }],
    });
    const detalle = detallarDependencia(bom, bom.componentes[1]);
    expect(detalle.rutas.map(ruta => [ruta.tipo, ...ruta.pasos.map(paso => paso.nombre)])).toEqual([
      ['Directa', 'Proyecto', 'util'], ['Transitiva', 'Proyecto', 'api', 'util'],
    ]);
    expect(detalle.requeridoPor.map(paquete => paquete.nombre)).toEqual(['Proyecto', 'api']);
    expect(detalle.componente.relacion).toBe('Directa y transitiva');
    expect(bom.componentes[2].relacion).toBe('No determinada');
    expect(detallarDependencia(bom, bom.componentes[2]).rutas).toEqual([]);
  });

  it('muestra rutas desde los orígenes observados y conserva padres de ciclos sin atribuirles una raíz', () => {
    const bom = leerSbom({ bomFormat: 'CycloneDX', specVersion: '1.6',
      components: ['web', 'router', 'negociador', 'a', 'b'].map(ref => ({ name: ref, 'bom-ref': ref })),
      dependencies: [{ ref: 'web', dependsOn: ['router'] }, { ref: 'router', dependsOn: ['negociador'] },
        { ref: 'a', dependsOn: ['b'] }, { ref: 'b', dependsOn: ['a'] }],
    });
    expect(detallarDependencia(bom, bom.componentes[1]).rutas[0].tipo).toBe('Directa');
    const detalle = detallarDependencia(bom, bom.componentes[2]);
    expect(detalle.raizDeclarada).toBeFalse();
    expect(bom.componentes.map(componente => componente.relacion)).toEqual([
      'Origen del grafo', 'Directa', 'Transitiva', 'No determinada', 'No determinada',
    ]);
    expect(detalle.rutas[0].pasos.map(paso => paso.nombre)).toEqual(['web', 'router', 'negociador']);
    const ciclo = detallarDependencia(bom, bom.componentes[3]);
    expect(ciclo.rutas).toEqual([]);
    expect(ciclo.requeridoPor.map(padre => padre.nombre)).toEqual(['b']);
  });

  it('permite abrir la versión exacta del padre y conserva las referencias sin ficha', () => {
    const bom = leerSbom({ bomFormat: 'CycloneDX', specVersion: '1.6',
      metadata: { component: { 'bom-ref': 'proyecto', name: 'Proyecto', version: '1' } },
      components: [{ 'bom-ref': 'padre-1', name: 'padre', version: '1' }, { 'bom-ref': 'padre-2', name: 'padre', version: '2' },
        { 'bom-ref': 'hijo', name: 'hijo' }],
      dependencies: [{ ref: 'proyecto', dependsOn: ['padre-2'] }, { ref: 'padre-2', dependsOn: ['hijo'] },
        { ref: 'sin-ficha', dependsOn: ['hijo'] }],
    });
    const [padre, sinFicha] = detallarDependencia(bom, bom.componentes[2]).requeridoPor;
    expect(padre.componente).toBe(bom.componentes[1]);
    expect(sinFicha.componente).toBeUndefined();
    const raiz = detallarDependencia(bom, bom.componentes[1]).requeridoPor[0].componente;
    expect(raiz?.nombre).toBe('Proyecto');
    expect(raiz?.referencia).toBe('proyecto');
  });

  it('no cuenta un ciclo que vuelve a la dependencia directa como otra ruta hacia ella', () => {
    const bom = leerSbom({ bomFormat: 'CycloneDX', specVersion: '1.6',
      metadata: { component: { 'bom-ref': 'proyecto', name: 'Proyecto' } },
      components: [{ 'bom-ref': 'a', name: 'a' }, { 'bom-ref': 'b', name: 'b' }],
      dependencies: [{ ref: 'proyecto', dependsOn: ['a'] }, { ref: 'a', dependsOn: ['b'] },
        { ref: 'b', dependsOn: ['a'] }],
    });
    expect(bom.componentes.map(componente => componente.relacion)).toEqual(['Directa', 'Transitiva']);
    expect(detallarDependencia(bom, bom.componentes[0]).rutas.map(ruta => ruta.tipo)).toEqual(['Directa']);
  });
});
