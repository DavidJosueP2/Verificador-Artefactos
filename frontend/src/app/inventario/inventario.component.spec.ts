import { HttpClientTestingModule, HttpTestingController } from '@angular/common/http/testing';
import { fakeAsync, TestBed, tick } from '@angular/core/testing';
import { RouterTestingModule } from '@angular/router/testing';
import { SbomRevisionComponent } from '../verificaciones/sbom-revision.component';
import { InventarioComponent } from './inventario.component';
import { api, estadoComponente } from './sca';

describe('Inventario y análisis informativo', () => {
  beforeEach(() => TestBed.configureTestingModule({
    imports: [HttpClientTestingModule, RouterTestingModule, InventarioComponent, SbomRevisionComponent],
  }));

  it('muestra una página de versiones y distingue la ausencia de análisis', fakeAsync(() => {
    const fixture = TestBed.createComponent(InventarioComponent);
    const http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
    http.expectOne(api).flush({
      versiones: 37, familias: 12, apariciones: 80, proyectos: 2, evaluadas: 0, base: { valida: false },
      filas: [{ nombre: 'paquete-prueba', version: '1', estados: ['PENDIENTE'], variante: 'id', proyectos: 2 }],
    });
    fixture.detectChanges();
    tick();
    fixture.detectChanges();
    const vista = fixture.nativeElement as HTMLElement;
    expect(vista.querySelector('tbody')?.textContent).toContain('Pendiente');
    expect(vista.querySelector('ui-pagination')).toBeTruthy();
    expect(vista.querySelectorAll('ui-select').length).toBeGreaterThan(3);
    http.verify();
    fixture.destroy();
  }));

  it('asocia los avisos a la fuente seleccionada sin duplicar la tabla', fakeAsync(() => {
    const fixture = TestBed.createComponent(SbomRevisionComponent);
    const http = TestBed.inject(HttpTestingController);
    const vista = fixture.nativeElement as HTMLElement;
    fixture.componentRef.setInput('id', 'r1');
    fixture.componentRef.setInput('evidencias', { 'sbom.cdx.json': 'huella' });
    fixture.detectChanges();
    http.expectOne(r => r.url.endsWith('/evidencias/sbom.cdx.json')).flush({
      bomFormat: 'CycloneDX', specVersion: '1.5', components: [{ name: 'ejemplo', version: '1' }],
    });
    tick();
    http.expectOne(api + '/sbom/r1/sbom.cdx.json').flush({
      sha: 'huella', documento: 'doc', estado: 'CON_HALLAZGOS', base: { valida: true }, seleccion: 'a', ultimo: 'a',
      historial: [{ id: 'a', estado: 'CON_HALLAZGOS', sha: 'json' }],
      componentes: [{ ordinal: 0, evaluable: true, hallazgos: [{ aviso: 'CVE-TEST', nivel: 4, corregible: true, datos: [] }] }],
    });
    fixture.detectChanges();
    tick();
    expect(vista.querySelectorAll('ui-data-table').length).toBe(1);
    expect(vista.querySelector('tbody')?.textContent).toContain('1 · Alta');
    expect(vista.querySelector('a[href$="vulnerabilities.json"]')).toBeTruthy();
    expect(estadoComponente({ ordinal: 0, familia: '', variante: '', evaluable: false, hallazgos: [] },
      'SIN_HALLAZGOS')).toBe('Información insuficiente');
    http.verify();
    fixture.destroy();
  }));
});
