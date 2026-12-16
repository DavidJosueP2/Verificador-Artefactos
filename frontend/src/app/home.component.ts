import { HttpClient } from '@angular/common/http';
import { CommonModule } from '@angular/common';
import { DialogModule } from '@angular/cdk/dialog';
import { Component, OnInit } from '@angular/core';
import { UiBadge, UiButton } from './ui/primitives';
import { UiDialogPanel, UiDialogTrigger } from './ui/overlays';

@Component({
  selector: 'app-home',
  standalone: true,
  imports: [CommonModule, DialogModule, UiBadge, UiButton, UiDialogTrigger, UiDialogPanel],
  templateUrl: './home.component.html',
})
export class HomeComponent implements OnInit {
  protected estado: 'comprobando' | 'disponible' | 'error' = 'comprobando';
  protected mensajeConexion = 'Comprobando la conexión con el backend…';

  constructor(private readonly http: HttpClient) {}

  ngOnInit(): void { this.comprobar(); }

  protected comprobar(): void {
    this.estado = 'comprobando';
    this.mensajeConexion = 'Comprobando la conexión con el backend…';

    this.http.get<{ estado: string }>('/verificador-artefactos/api/salud').subscribe({
      next: ({ estado }) => {
        this.estado = estado === 'disponible' ? 'disponible' : 'error';
        this.mensajeConexion = estado === 'disponible'
          ? 'Backend conectado.'
          : 'El backend devolvió un estado inesperado.';
      },
      error: () => {
        this.estado = 'error';
        this.mensajeConexion = 'No se pudo conectar con el backend.';
      },
    });
  }
}
