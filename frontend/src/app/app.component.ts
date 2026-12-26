import { ConnectedPosition } from '@angular/cdk/overlay';
import { Component, DestroyRef, OnInit } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NavigationStart, Router } from '@angular/router';
import { filter } from 'rxjs';
import { SesionService } from './acceso/sesion.service';
import { Tema, TemaService } from './ui/tema.service';

@Component({
  selector: 'app-root',
  templateUrl: './app.component.html',
  styles: [`:host { display: flex; flex-direction: column; min-height: 100vh; min-height: 100dvh; }`],
})
export class AppComponent implements OnInit {
  protected readonly anio = new Date().getFullYear();
  protected errorSesion = '';
  protected menuAbierto = false;
  protected cerrandoSesion = false;
  protected readonly opcionesTema: { valor: Tema; nombre: string; icono: string }[] = [
    { valor: 'system', nombre: 'Sistema', icono: 'monitor' },
    { valor: 'light', nombre: 'Claro', icono: 'sun' },
    { valor: 'dark', nombre: 'Oscuro', icono: 'moon' },
  ];
  protected readonly posicionesCuenta: ConnectedPosition[] = [
    { originX: 'end', originY: 'bottom', overlayX: 'end', overlayY: 'top', offsetY: 6 },
    { originX: 'start', originY: 'bottom', overlayX: 'start', overlayY: 'top', offsetY: 6 },
  ];

  constructor(protected sesion: SesionService, protected tema: TemaService,
              private router: Router, private destroy: DestroyRef) {}

  protected get enAcceso(): boolean {
    return this.router.isActive('/acceso', {
      paths: 'exact', queryParams: 'ignored', matrixParams: 'ignored', fragment: 'ignored',
    });
  }

  ngOnInit(): void {
    this.sesion.actualizar().subscribe({ error: () => this.errorSesion = 'No se pudo consultar la sesión.' });
    this.router.events.pipe(
      filter(evento => evento instanceof NavigationStart), takeUntilDestroyed(this.destroy),
    ).subscribe(() => this.menuAbierto = false);
  }

  protected cerrarConEscape(evento: KeyboardEvent): void {
    if (evento.key !== 'Escape') return;
    evento.preventDefault();
    this.menuAbierto = false;
  }

  protected salir(): void {
    if (this.cerrandoSesion) return;
    this.cerrandoSesion = true;
    this.sesion.salir().subscribe({
      next: () => {
        this.cerrandoSesion = false;
        this.menuAbierto = false;
        this.errorSesion = '';
        void this.router.navigateByUrl('/acceso', { replaceUrl: true });
      },
      error: () => {
        this.cerrandoSesion = false;
        this.menuAbierto = false;
        this.errorSesion = 'No se pudo cerrar la sesión. Inténtalo de nuevo.';
      },
    });
  }
}
