import { CommonModule } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, OnInit } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule, NgForm } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { Eye, EyeOff, Github, Layers3, LucideAngularModule, PackageCheck } from 'lucide-angular';
import { UiButton, UiInput } from '../ui/primitives';
import { SesionService } from './sesion.service';
import { autorizarGithub, avisoConexion } from '../github/proyectos.api';
import { destinoAcceso } from './sesion.guard';

@Component({
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink, LucideAngularModule, UiButton, UiInput],
  templateUrl: './acceso.component.html',
  styleUrls: ['./acceso.component.scss'],
})
export class AccesoComponent implements OnInit {
  protected registro = false;
  protected nombre = '';
  protected correo = '';
  protected clave = '';
  protected enviando = false;
  protected mostrarClave = false;
  protected error = '';
  protected readonly iconoVerClave = Eye;
  protected readonly iconoOcultarClave = EyeOff;
  protected readonly iconoGithub = Github;
  protected readonly iconoMarca = Layers3;
  protected readonly iconoArtefacto = PackageCheck;

  protected readonly volver: string;

  constructor(protected sesion: SesionService, private router: Router, ruta: ActivatedRoute, private destroy: DestroyRef) {
    this.volver = destinoAcceso(ruta.snapshot.queryParamMap.get('volver'));
    this.error = avisoConexion(ruta.snapshot.queryParamMap.get('conexion'));
  }

  ngOnInit(): void {
    if (this.sesion.estado()?.usuario) {
      void this.router.navigateByUrl(this.volver, { replaceUrl: true });
      return;
    }
    this.sesion.actualizar().pipe(takeUntilDestroyed(this.destroy)).subscribe({
      next: estado => {
        if (estado.usuario) void this.router.navigateByUrl(this.volver, { replaceUrl: true });
      },
      error: () => {},
    });
  }

  protected get autorizar(): string { return autorizarGithub(this.volver, 'acceso'); }

  protected cambiarModo(): void {
    this.registro = !this.registro;
    this.clave = '';
    this.mostrarClave = false;
    this.error = '';
  }

  protected ingresar(formulario: NgForm): void {
    if (formulario.invalid || this.enviando) return;
    this.enviando = true;
    this.error = '';
    this.sesion.ingresar({ nombre: this.nombre, correo: this.correo, clave: this.clave }, this.registro)
      .pipe(takeUntilDestroyed(this.destroy), finalize(() => { this.enviando = false; }))
      .subscribe({
        next: () => { this.clave = ''; void this.router.navigateByUrl(this.volver, { replaceUrl: true }); },
        error: (error: HttpErrorResponse) => {
          this.error = error.status === 429 ? 'Hubo varios intentos. Espera un minuto y vuelve a intentarlo.'
            : error.error?.message || (error.status === 401 ? 'Correo o contraseña incorrectos.' : 'No se pudo acceder. Inténtalo de nuevo.');
        },
      });
  }
}
