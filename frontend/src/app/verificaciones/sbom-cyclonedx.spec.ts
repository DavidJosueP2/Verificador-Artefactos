import { leerSbom } from './sbom-cyclonedx';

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
    expect(sbom.componentes[1]).toEqual({ nombre: 'org.example/biblioteca', version: '1.0', ecosistema: 'maven',
      licencias: 'Apache-2.0, MIT OR ISC' });
    expect(sbom.herramientas).toEqual(['syft']);
    expect(sbom.relaciones).toBe(1);
  });

  it('rechaza una lista de componentes ilegible', () => {
    expect(() => leerSbom({ bomFormat: 'CycloneDX', specVersion: '1.6', components: {} })).toThrow();
  });
});
