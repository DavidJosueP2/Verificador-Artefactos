import { HttpClient } from '@angular/common/http';
import { Component, OnInit } from '@angular/core';

@Component({
  selector: 'app-root',
  templateUrl: './app.component.html',
  styleUrls: ['./app.component.scss']
})
export class AppComponent implements OnInit {
  mensajeConexion = 'Comprobando la conexión con el backend…';

  constructor(private readonly http: HttpClient) {}

  ngOnInit(): void {
    this.http.get<{ estado: string }>('/verificador-artefactos/api/salud').subscribe({
      next: ({ estado }) => {
        this.mensajeConexion = estado === 'disponible'
          ? 'Backend conectado.'
          : 'El backend devolvió un estado inesperado.';
      },
      error: () => {
        this.mensajeConexion = 'No se pudo conectar con el backend.';
      }
    });
  }
}
