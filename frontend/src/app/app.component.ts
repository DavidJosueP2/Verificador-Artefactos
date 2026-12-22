import { Component, OnInit } from '@angular/core';
import { Router } from '@angular/router';
import { SesionService } from './acceso/sesion.service';

@Component({
  selector: 'app-root',
  templateUrl: './app.component.html',
})
export class AppComponent implements OnInit {
  protected errorSesion = '';

  constructor(protected sesion: SesionService, private router: Router) {}

  ngOnInit(): void {
    this.sesion.actualizar().subscribe({ error: () => this.errorSesion = 'No se pudo consultar la sesión.' });
  }

  protected salir(): void {
    this.sesion.salir().subscribe({
      next: () => { this.errorSesion = ''; void this.router.navigateByUrl('/acceso'); },
      error: () => this.errorSesion = 'No se pudo cerrar la sesión.',
    });
  }
}
