import { HttpClientTestingModule, HttpTestingController } from '@angular/common/http/testing';
import { fakeAsync, TestBed, tick } from '@angular/core/testing';
import { RouterTestingModule } from '@angular/router/testing';
import { ReporteRevisionComponent, verificacionesApi } from '../verificaciones/reporte-revision.component';
import { githubApi } from './proyectos.api';
import { ProgresoConstruccionComponent } from './progreso-construccion.component';

describe('Progreso de la revisión', () => {
  beforeEach(() => TestBed.configureTestingModule({
    imports: [HttpClientTestingModule, RouterTestingModule, ProgresoConstruccionComponent, ReporteRevisionComponent],
  }));

  it('distingue la espera sin señal de la etapa confirmada por el worker', fakeAsync(() => {
    const fixture = TestBed.createComponent(ProgresoConstruccionComponent);
    const vista = fixture.nativeElement as HTMLElement;
    const fecha = new Date(Date.now() - 30000).toISOString();
    const registro = { id: 'r1', tipo: 'servidor', estado: 'EN_COLA', fecha, progreso: { delante: 2 } };
    fixture.componentRef.setInput('proyecto', { id: 'p1' });
    fixture.componentRef.setInput('rutaRevision', ['/proyectos', 'p1', 'revisiones', 'r1']);
    fixture.componentRef.setInput('registro', registro);
    fixture.detectChanges();
    tick();
    fixture.detectChanges();
    expect(vista.textContent).toContain('2 trabajos por delante');
    expect(vista.textContent).toContain('Sin señal reciente');
    expect(vista.textContent).toContain('0:30');
    const inicio = new Date().toISOString();
    fixture.componentRef.setInput('registro', {
      ...registro, estado: 'COMPILANDO', bitacoraDisponible: true,
      progreso: { etapa: 'COMPILACION', desde: inicio, contacto: inicio, delante: 0 },
    });
    fixture.detectChanges();
    expect(vista.querySelector('[aria-current="step"]')?.textContent).toContain('Compilación');
    const http = TestBed.inject(HttpTestingController);
    const log = githubApi + '/proyectos/p1/revisiones/r1/bitacora';
    http.expectOne(log).flush('anterior\nprimera\nsegunda\n\x1b[32mtercera\x1b[0m\n');
    fixture.detectChanges();
    expect(vista.querySelector('pre')?.textContent).toBe('primera\nsegunda\ntercera');
    tick(4000);
    fixture.componentRef.setInput('registro', {
      ...registro, estado: 'COMPILANDO', bitacoraDisponible: true,
      progreso: { etapa: 'COMPILACION', desde: inicio, contacto: new Date().toISOString(), delante: 0 },
    });
    fixture.detectChanges();
    http.expectOne(log).flush('Archivo generado');
    fixture.detectChanges();
    expect(vista.querySelector('pre')?.textContent).toBe('Archivo generado');
    http.verify();
    expect(vista.querySelector('a')?.getAttribute('href')).toBe('/proyectos/p1/revisiones/r1/bitacora');
    expect(vista.textContent).not.toContain('Sin señal reciente');
    tick(24000);
    fixture.detectChanges();
    expect(vista.textContent).toContain('dejó de enviar actualizaciones');
    expect(vista.querySelector('[aria-current="step"]')?.textContent).toContain('Compilación');
    fixture.destroy();
  }));

  it('sitúa la duración a la derecha del veredicto en tarjetas anchas y estrechas', fakeAsync(() => {
    const fixture = TestBed.createComponent(ReporteRevisionComponent);
    const http = TestBed.inject(HttpTestingController);
    const id = '00000000-0000-4000-8000-000000000002';
    fixture.componentRef.setInput('id', id);
    fixture.detectChanges();
    http.expectOne(verificacionesApi + '/catalogo').flush({ unidades: [], fichas: [] });
    tick();
    http.expectOne(verificacionesApi + '/' + id).flush({
      id, estado: 'COMPLETADA', creadaEn: '2026-12-23T12:00:00Z', actualizadaEn: '2026-12-23T12:00:06.600Z',
      informe: { decision: 'SATISFACE_PERFIL', perfil: 'eeasa-build-v1/constructor-clave-interna/1', controles: [] },
    });
    fixture.detectChanges();
    const tarjeta = fixture.nativeElement.querySelector('section[aria-labelledby="veredicto-revision"]') as HTMLElement;
    const titulo = tarjeta.querySelector('h3')!;
    const tiempos = tarjeta.querySelector('dl')!;
    expect(tiempos.querySelector('dd')?.textContent).toBe('6,6 s');
    for (const ancho of [1000, 320]) {
      tarjeta.style.width = ancho + 'px';
      expect(tiempos.getBoundingClientRect().left).toBeGreaterThan(titulo.getBoundingClientRect().right);
      expect(tarjeta.scrollWidth).toBeLessThanOrEqual(tarjeta.clientWidth);
    }
    http.verify();
    fixture.destroy();
  }));

  it('avanza sólo al recibir conteos del evaluador y deja de consultar al finalizar', fakeAsync(() => {
    const fixture = TestBed.createComponent(ReporteRevisionComponent);
    const http = TestBed.inject(HttpTestingController);
    const id = '00000000-0000-4000-8000-000000000001';
    const url = verificacionesApi + '/' + id;
    fixture.componentRef.setInput('id', id);
    fixture.detectChanges();
    http.expectOne(verificacionesApi + '/catalogo').flush({ unidades: [], fichas: [] });
    tick();
    const revision = { id, estado: 'EN_EJECUCION', archivo: 'entrega.zip' };
    http.expectOne(url).flush({ ...revision, progreso: { evaluados: 2, total: 15, actual: 'LOCAL-02' } });
    fixture.detectChanges();
    const vista = fixture.nativeElement as HTMLElement;
    expect(vista.textContent).toContain('2 de 15 controles evaluados');
    expect(vista.textContent).toContain('Generación del SBOM');
    tick(1600);
    fixture.detectChanges();
    expect(vista.querySelector('[role="progressbar"]')?.getAttribute('aria-valuenow')).toBe('2');
    http.expectOne(url).flush('', { status: 503, statusText: 'Temporalmente no disponible' });
    fixture.detectChanges();
    expect(vista.textContent).toContain('Reintentando');
    expect(vista.textContent).toContain('2 de 15');
    tick(800);
    http.expectOne(url).flush({ ...revision, progreso: { evaluados: 7, total: 15, actual: 'CV-B15.3' } });
    fixture.detectChanges();
    expect(vista.textContent).toContain('7 de 15');
    expect(vista.textContent).not.toContain('Reintentando');
    expect(vista.textContent).toContain('OPA');
    tick(800);
    http.expectOne(url).flush({ ...revision, estado: 'FALLIDA', error: 'Error de prueba' });
    tick(1600);
    fixture.detectChanges();
    expect(vista.querySelector('[role="progressbar"]')).toBeNull();
    expect(vista.textContent).toContain('Error de prueba');
    http.verify();
    fixture.destroy();
  }));
});
