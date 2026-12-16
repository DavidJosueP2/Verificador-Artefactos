import { HttpClientTestingModule, HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { HomeComponent } from './home.component';

describe('HomeComponent', () => {
  beforeEach(() => TestBed.configureTestingModule({ imports: [HttpClientTestingModule, HomeComponent] }));

  afterEach(() => TestBed.inject(HttpTestingController).verify());

  it('crea la vista', () => {
    const fixture = TestBed.createComponent(HomeComponent);
    expect(fixture.componentInstance).toBeTruthy();
  });

  it('muestra la conexión cuando el backend responde', () => {
    const fixture = TestBed.createComponent(HomeComponent);
    fixture.detectChanges();
    const solicitud = TestBed.inject(HttpTestingController).expectOne('/verificador-artefactos/api/salud');
    expect(solicitud.request.method).toBe('GET');
    solicitud.flush({ estado: 'disponible' });
    fixture.detectChanges();

    const elemento = fixture.nativeElement as HTMLElement;
    expect(elemento.querySelector('h1')?.textContent).toContain('Verificador de artefactos');
    expect(elemento.querySelector('[role="status"]')?.textContent).toContain('Backend conectado.');
  });
});
