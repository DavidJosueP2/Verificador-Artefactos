import { CommonModule } from '@angular/common';
import { Component } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterModule } from '@angular/router';
import type { ChartConfiguration } from 'chart.js';
import { UiModule } from './ui/ui.module';
import { UiToastService } from './ui/toast';
import { UiColumn } from './ui/collections';

@Component({
  selector: 'app-catalog',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterModule, UiModule],
  templateUrl: './catalog.component.html',
})
export class CatalogComponent {
  protected readonly formatos = [
    { value: 'war', label: 'WAR' },
    { value: 'jar', label: 'JAR' },
    { value: 'ear', label: 'EAR' },
    { value: 'oci', label: 'Imagen OCI', disabled: true },
  ];
  protected readonly columns: UiColumn[] = [
    { key: 'archivo', label: 'Archivo', sortable: true },
    { key: 'formato', label: 'Formato', sortable: true },
    { key: 'controles', label: 'Controles', sortable: true },
  ];
  protected readonly rows = [
    { archivo: 'incidencias.war', formato: 'WAR', controles: 3 },
    { archivo: 'eventos.jar', formato: 'JAR', controles: 1 },
    { archivo: 'gestion.ear', formato: 'EAR', controles: 2 },
  ];
  protected readonly chart: ChartConfiguration<'bar'> = {
    type: 'bar',
    data: { labels: ['WAR', 'JAR', 'EAR'], datasets: [{ label: 'Controles', data: [3, 1, 2], backgroundColor: '#72946f', borderRadius: 6 }] },
    options: { plugins: { legend: { display: false } }, scales: { y: { beginAtZero: true, ticks: { stepSize: 1 } } } },
  };
  protected readonly example = JSON.stringify({ estado: 'disponible', controles: 3 }, null, 2);
  protected format = '';
  protected selected = '';
  protected fecha: Date | null = null;
  protected examinar = false;
  protected titulo = '';
  protected readonly validarTitulo = () => this.titulo.trim() ? null : 'Escribe un nombre para continuar.';

  constructor(private readonly toast: UiToastService) {}

  avisar(title: string): void { this.toast.show({ title, variant: 'success' }); }
}
