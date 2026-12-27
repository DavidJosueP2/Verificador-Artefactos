import { HttpClientTestingModule, HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { RouterTestingModule } from '@angular/router/testing';
import { DetalleControlComponent } from './detalle-control.component';

describe('DetalleControlComponent', () => {
  const api = '/verificador-artefactos/api/verificaciones/entrega-1/controles/';

  beforeEach(() => TestBed.configureTestingModule({
    imports: [HttpClientTestingModule, RouterTestingModule, DetalleControlComponent],
  }));

  afterEach(() => TestBed.inject(HttpTestingController).verify());

  it('conserva el detalle al actualizar el enlace de regreso y consulta al cambiar de control', () => {
    const fixture = TestBed.createComponent(DetalleControlComponent);
    const http = TestBed.inject(HttpTestingController);
    const vista = fixture.nativeElement as HTMLElement;

    fixture.componentRef.setInput('entrega', 'entrega-1');
    fixture.componentRef.setInput('control', 'LOCAL-01');
    fixture.componentRef.setInput('volver', ['/proyectos', 'proyecto-1', 'revisiones', 'revision-1']);
    fixture.detectChanges();
    const consulta = http.expectOne(api + 'LOCAL-01');

    fixture.componentRef.setInput('volver', ['/proyectos', 'proyecto-1', 'revisiones', 'revision-1']);
    fixture.detectChanges();

    expect(consulta.cancelled).toBeFalse();
    http.expectNone(api + 'LOCAL-01');
    consulta.flush({ especificacion: { id: 'LOCAL-01', nombre: 'Inventario' } });
    fixture.detectChanges();
    expect(vista.querySelector('#control-titulo')?.textContent).toContain('LOCAL-01 · Inventario');

    fixture.componentRef.setInput('control', 'LOCAL-02');
    fixture.detectChanges();
    http.expectOne(api + 'LOCAL-02').flush({ especificacion: { id: 'LOCAL-02', nombre: 'Integridad' } });
    fixture.detectChanges();
    expect(vista.querySelector('#control-titulo')?.textContent).toContain('LOCAL-02 · Integridad');
  });

  it('presenta el paso persistido, su fuente y la descarga de la revisión seleccionada', async () => {
    const fixture = TestBed.createComponent(DetalleControlComponent);
    const router = TestBed.inject(Router);
    const abrir = (seccion: string) => fixture.ngZone!.run(() => router.navigateByUrl('/?seccion=' + seccion));
    const http = TestBed.inject(HttpTestingController);
    const id = '00000000-0000-4000-8000-000000000001';
    const base = '/verificador-artefactos/api/verificaciones/' + id;
    fixture.componentRef.setInput('entrega', id);
    fixture.componentRef.setInput('control', 'CV-B21.1');
    fixture.componentRef.setInput('volver', ['/proyectos', 'prueba', 'revisiones', id]);
    fixture.detectChanges();
    http.expectOne(base + '/controles/CV-B21.1').flush({
      idRevision: id, archivo: 'entrega.zip', perfil: 'eeasa-build-v1/constructor-clave-interna/2',
      resultado: { estado: 'ACREDITADO', disposiciones: ['FR.03', 'FR.04', 'FR.05'] },
      especificacion: {
        id: 'CV-B21.1', nombre: 'Correlación de los metadatos de ejecución', version: '1.0.0',
        verificaciones: [{
          id: 'CV-B21.1.02', nombre: 'Identificador local', esperado: 'UUID del trabajo',
          metodo: 'Prueba', disposiciones: ['FR.03', 'FR.04'],
        }],
      },
      evaluacion: {
        version: '1.0.0', estado: 'ACREDITADO', detalle: 'Prueba sintética',
        verificaciones: [{
          id: 'CV-B21.1.02', estado: 'ACREDITADA', observado: 'urn:uuid:' + id, evidencia: 'construccion.json',
        }],
      },
      evidencias: { 'construccion.json': 'a'.repeat(64) },
      nombresVisibles: { 'construccion.json': 'FORIS-495cc26b-construccion.json' },
      nombresDescarga: { 'construccion.json': 'FORIS-495cc26b-00000000-construccion.json' },
    });
    fixture.detectChanges();
    const vista = fixture.nativeElement as HTMLElement;
    expect(vista.textContent).toContain('urn:uuid:' + id);
    expect(vista.textContent).toContain('Prueba · FR.03 · FR.04');
    expect(vista.querySelector('a[download]')?.getAttribute('href')).toBe(base + '/evidencias/construccion.json');
    await abrir('evidencias');
    fixture.detectChanges();
    expect(vista.querySelector('a[download]')?.getAttribute('href')).toBe(base + '/evidencias/construccion.json');
    expect(vista.textContent).toContain('FORIS-495cc26b-construccion.json');
    expect(vista.querySelector('a[download]')?.getAttribute('download')).toBe('FORIS-495cc26b-00000000-construccion.json');
    await abrir('trazabilidad');
    fixture.detectChanges();
    expect(vista.textContent).toContain('FR.03 · FR.04 · FR.05');
    expect(vista.textContent).toContain('eeasa-build-v1/constructor-clave-interna/2');
    await abrir('ficha');
    fixture.detectChanges();
    expect(vista.textContent).toContain('Versión 1.0.0');
  });
});
