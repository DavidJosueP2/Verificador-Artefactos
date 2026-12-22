import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { catchError, map, of } from 'rxjs';
import { SesionService } from './sesion.service';

export function destinoAcceso(url: string | null): string {
  const ruta = (url ?? '').split(/[?#]/, 1)[0];
  return ruta.length <= 240 && /^\/(?:perfil\/?|proyectos(?:\/[a-zA-Z0-9-]+)*\/?)$/.test(ruta)
    ? ruta : '/proyectos';
}

export const requiereSesion: CanActivateFn = (_, estado) => {
  const router = inject(Router);
  const acceso = router.createUrlTree(['/acceso'], { queryParams: { volver: destinoAcceso(estado.url) } });
  return inject(SesionService).actualizar().pipe(
    map(sesion => sesion.usuario ? true : acceso),
    catchError(() => of(acceso)),
  );
};
