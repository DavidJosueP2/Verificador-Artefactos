import { HttpClientTestingModule, HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { RouterTestingModule } from '@angular/router/testing';
import { AppComponent } from './app.component';

describe('AppComponent', () => {
  beforeEach(() => TestBed.configureTestingModule({
    imports: [HttpClientTestingModule, RouterTestingModule],
    declarations: [AppComponent]
  }));

  afterEach(() => TestBed.inject(HttpTestingController).verify());

  it('should create the app', () => {
    const fixture = TestBed.createComponent(AppComponent);
    const app = fixture.componentInstance;
    expect(app).toBeTruthy();
  });

  it('muestra la conexión cuando el backend responde', () => {
    const fixture = TestBed.createComponent(AppComponent);
    fixture.detectChanges();
    const solicitud = TestBed.inject(HttpTestingController).expectOne('/verificador-artefactos/api/salud');
    expect(solicitud.request.method).toBe('GET');
    solicitud.flush({ estado: 'disponible' });
    fixture.detectChanges();

    const compiled = fixture.nativeElement as HTMLElement;
    expect(compiled.querySelector('h1')?.textContent).toContain('Verificador de artefactos');
    expect(compiled.querySelector('[role="status"]')?.textContent).toContain('Backend conectado.');
  });
});
