import { HttpClientTestingModule, HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { DatosPullRequests } from './datos-pull-requests';
import { Actividad, githubApi, PullRequestGithub } from './proyectos.api';

describe('DatosPullRequests', () => {
  it('consulta una vez cada grupo de PR y conserva los datos durante el sondeo', () => {
    TestBed.configureTestingModule({ imports: [HttpClientTestingModule], providers: [DatosPullRequests] });
    const servicio = TestBed.inject(DatosPullRequests);
    const http = TestBed.inject(HttpTestingController);
    const revisiones: Actividad[] = [
      { id: 'primera', pr: 27, tipo: 'servidor', estado: 'COMPLETADA' },
      { id: 'segunda', pr: 27, tipo: 'servidor', estado: 'COMPILANDO' },
      { id: 'otra', pr: 28, tipo: 'actions', estado: 'TERMINADA' },
      { id: 'manual', tipo: 'servidor', estado: 'COMPLETADA' },
    ];
    servicio.actualizar('uno', revisiones);
    const ruta = githubApi + '/proyectos/uno/pull-requests/datos';
    const peticion = http.expectOne(r => r.url === ruta && r.params.get('numeros') === '27,28');
    servicio.actualizar('uno', [...revisiones].reverse());
    http.expectNone(r => r.url === ruta);
    const pr: PullRequestGithub = {
      numero: 27, titulo: 'Título real', autor: 'ana', avatar: null, perfil: null, repositorio: 'org/uno',
    };
    peticion.flush([pr, { ...pr, numero: 28 }]);
    expect(servicio.obtener(27)).toEqual(pr);

    servicio.actualizar('uno', revisiones);
    http.expectNone(r => r.url === ruta);
    servicio.actualizar('dos', [revisiones[0]]);
    expect(servicio.obtener(27)).toBeUndefined();
    http.expectOne(r => r.url === githubApi + '/proyectos/dos/pull-requests/datos')
      .flush([{ ...pr, titulo: 'Otro PR', autor: 'luis' }]);
    expect(servicio.obtener(27)?.autor).toBe('luis');
    http.verify();
  });
});
