import { OverlayContainer } from '@angular/cdk/overlay';
import { HttpClientTestingModule, HttpTestingController } from '@angular/common/http/testing';
import { fakeAsync, TestBed, tick } from '@angular/core/testing';
import { RouterTestingModule } from '@angular/router/testing';
import { ReporteRevisionComponent, verificacionesApi } from './reporte-revision.component';

describe('Lista de controles evaluados', () => {
  it('combina los filtros de etiqueta con la búsqueda y vuelve a la primera página', fakeAsync(() => {
    TestBed.configureTestingModule({ imports: [HttpClientTestingModule, RouterTestingModule, ReporteRevisionComponent] });
    const fixture = TestBed.createComponent(ReporteRevisionComponent);
    const http = TestBed.inject(HttpTestingController);
    const overlay = TestBed.inject(OverlayContainer).getContainerElement();
    const id = '00000000-0000-4000-8000-000000000001';
    const ruta = ['/proyectos', 'piloto', 'revisiones', id];
    const controles = Array.from({ length: 27 }, (_, indice) => ({
      id: indice === 10 ? 'CV-T01.2' : 'CV-B04.' + (indice + 1),
      detalle: indice === 10 ? 'Resultado de auditoría' : 'Resultado del control',
      estado: indice === 10 || indice === 12 ? 'REFUTADO' : 'ACREDITADO',
      disposiciones: [],
    }));
    fixture.componentRef.setInput('id', id);
    fixture.componentRef.setInput('rutaRevision', ruta);
    fixture.detectChanges();
    http.expectOne(verificacionesApi + '/catalogo').flush({
      referencias: {},
      fichas: ['CV-T01.2'],
      unidades: [
        { id: 'B04', nombre: 'Correspondencia', controles: controles.filter(c => c.id.startsWith('CV-B04.')) },
        { id: 'T01', nombre: 'Origen', controles: [{ id: 'CV-T01.2', nombre: 'Referencia de origen' }] },
      ],
    });
    tick();
    http.expectOne(verificacionesApi + '/' + id).flush({
      id,
      estado: 'COMPLETADA',
      informe: { perfil: 'eeasa-build-v1/constructor-clave-interna/4', decision: 'NO_SATISFACE_PERFIL', controles },
    });
    fixture.detectChanges();
    tick();
    const vista = fixture.nativeElement.querySelector('[aria-labelledby="controles-evaluados"]') as HTMLElement;
    const filas = () => vista.querySelectorAll('ul > li');
    const seleccionar = (etiqueta: string, opcion: string) => {
      const chips = Array.from(vista.querySelectorAll<HTMLButtonElement>('ui-select .select-trigger'));
      chips.find(chip => chip.textContent?.trim().startsWith(etiqueta))!.click();
      fixture.detectChanges();
      const panel = overlay.querySelector('[role="dialog"]')!;
      const opciones = Array.from(panel.querySelectorAll<HTMLElement>('[role="option"]'));
      opciones.find(elemento => elemento.textContent?.trim() === opcion)!.click();
      panel.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
      fixture.detectChanges();
    };

    expect(filas().length).toBe(10);
    expect(vista.textContent).toContain('1–10 de 27 controles');
    vista.querySelector<HTMLButtonElement>('[aria-label="Página 2"]')!.click();
    fixture.detectChanges();
    expect(filas().length).toBe(10);
    expect(vista.textContent).toContain('11–20 de 27 controles');
    vista.querySelector<HTMLButtonElement>('[aria-label="Página 3"]')!.click();
    fixture.detectChanges();
    expect(filas().length).toBe(7);
    expect(vista.textContent).toContain('21–27 de 27 controles');

    seleccionar('Estado', 'Refutado');
    expect(filas().length).toBe(2);
    const estado = vista.querySelector<HTMLButtonElement>('ui-select .select-trigger')!;
    expect(estado.querySelector('.select-trigger-value')?.textContent?.trim()).toBe('Estado: Refutado');
    expect(estado.querySelector('.select-count')?.textContent?.trim()).toBe('1');
    seleccionar('Estado', 'Acreditado');
    expect(estado.querySelector('.select-count')?.textContent?.trim()).toBe('2');
    expect(estado.querySelector('.select-trigger-value')?.textContent?.trim()).toBe('Estado: Acreditado, Refutado');
    seleccionar('Estado', 'Acreditado');
    expect(filas().length).toBe(2);
    expect(vista.textContent).toContain('1–2 de 2 controles');
    expect(vista.querySelector('ui-pagination')).toBeNull();
    seleccionar('Unidad', 'T01 · Origen');
    expect(filas().length).toBe(1);
    expect(filas()[0].querySelector('a')?.getAttribute('href')).toBe(ruta.join('/') + '/controles/CV-T01.2');

    const buscador = vista.querySelector<HTMLInputElement>('input[type="search"]')!;
    buscador.value = 'auditoria';
    buscador.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(filas().length).toBe(1);
    buscador.value = 'sin coincidencia';
    buscador.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(vista.textContent).toContain('Ningún control coincide con los filtros.');
    const limpiar = vista.querySelector<HTMLButtonElement>('[aria-label="Limpiar todos los filtros"]')!;
    expect(limpiar.disabled).toBeFalse();
    limpiar.click();
    fixture.detectChanges();
    tick();
    fixture.detectChanges();
    expect(buscador.value).toBe('');
    expect(limpiar.disabled).toBeTrue();
    expect(filas().length).toBe(10);
    expect(vista.textContent).toContain('25 de 27 acreditados');
    seleccionar('Estado', 'Refutado');
    vista.querySelector<HTMLButtonElement>('[aria-label="Quitar filtro de Estado"]')!.click();
    fixture.detectChanges();
    expect(filas().length).toBe(10);
    http.verify();
    fixture.destroy();
  }));
});
