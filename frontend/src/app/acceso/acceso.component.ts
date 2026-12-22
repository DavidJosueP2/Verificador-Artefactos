import { CommonModule } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule, NgForm } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { UiButton, UiInput } from '../ui/primitives';
import { SesionService } from './sesion.service';

@Component({
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink, UiButton, UiInput],
  templateUrl: './acceso.component.html',
})
export class AccesoComponent {
  protected registro = false;
  protected nombre = '';
  protected correo = '';
  protected clave = '';
  protected enviando = false;
  protected error = '';

  constructor(protected sesion: SesionService, private router: Router, private destroy: DestroyRef) {}

  protected cambiarModo(): void {
    this.registro = !this.registro;
    this.clave = '';
    this.error = '';
  }

  protected ingresar(formulario: NgForm): void {
    if (formulario.invalid || this.enviando) return;
    this.enviando = true;
    this.error = '';
    this.sesion.ingresar({ nombre: this.nombre, correo: this.correo, clave: this.clave }, this.registro)
      .pipe(takeUntilDestroyed(this.destroy), finalize(() => { this.enviando = false; }))
      .subscribe({
        next: () => { this.clave = ''; void this.router.navigateByUrl('/github'); },
        error: (error: HttpErrorResponse) => {
          this.error = error.status === 429 ? 'Hubo varios intentos. Espera un minuto y vuelve a intentarlo.'
            : error.error?.message || 'No se pudo acceder. Inténtalo de nuevo.';
        },
      });
  }
}
