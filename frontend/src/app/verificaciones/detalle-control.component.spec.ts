import { HttpClientTestingModule, HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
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
});
