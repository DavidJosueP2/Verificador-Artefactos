import { CommonModule } from '@angular/common';
import { Component } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterModule } from '@angular/router';
import type { ChartConfiguration } from 'chart.js';
import { UiModule } from './ui/ui.module';
import { UiToastService } from './ui/toast';
import { UiColumn } from './ui/collections';
import { UiCommandGroup, UiNavigationGroup, UiNavigationLink } from './ui/actions';
import { UiDateInterval, UiSliderValue } from './ui/forms';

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
  protected readonly evidencias = [
    { value: 'inventario', label: 'Inventario de archivos' },
    { value: 'sbom', label: 'SBOM CycloneDX' },
    { value: 'origen', label: 'Procedencia SLSA' },
    { value: 'firma', label: 'Firma Sigstore' },
    { value: 'politica', label: 'Política Rego' },
    { value: 'perfil', label: 'Perfil de verificación' },
    { value: 'configuracion', label: 'Configuración de compilación' },
    { value: 'bitacora', label: 'Bitácora de ejecución' },
    { value: 'resumen', label: 'Resumen de controles' },
    { value: 'huella', label: 'Huella SHA-256' },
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
    data: { labels: ['WAR', 'JAR', 'EAR'], datasets: [{ label: 'Controles', data: [3, 1, 2], borderRadius: 6 }] },
    options: { plugins: { legend: { display: false } }, scales: { y: { beginAtZero: true, ticks: { stepSize: 1 } } } },
  };
  protected readonly example = JSON.stringify({ estado: 'disponible', controles: 3 }, null, 2);
  protected readonly comandos: UiCommandGroup[] = [
    { label: 'Revisión', items: [
      { value: 'informe', label: 'Abrir informe', keywords: ['reporte'], shortcut: 'I' },
      { value: 'evidencia', label: 'Ver evidencia', keywords: ['archivo'] },
    ] },
    { label: 'Configuración', items: [{ value: 'publicar', label: 'Publicar', disabled: true }] },
  ];
  protected readonly navegacion: (UiNavigationLink | UiNavigationGroup)[] = [
    { label: 'Inicio', route: '/' },
    { label: 'Explorar', links: [
      { label: 'Inicio', route: '/', description: 'Estado de la aplicación' },
      { label: 'Componentes', route: '/componentes', description: 'Catálogo de la interfaz' },
    ] },
  ];
  protected readonly vistas = [{ value: 'resumen', label: 'Resumen' }, { value: 'detalle', label: 'Detalle' }];
  protected vista: readonly string[] = ['resumen'];
  protected rangoFechas: UiDateInterval | null = null;
  protected umbral: UiSliderValue = 75;
  protected intervalo: UiSliderValue = [25, 75];
  protected format: string | null = null;
  protected evidenciasSeleccionadas = ['inventario', 'sbom'];
  protected selected = '';
  protected fecha: Date | null = null;
  protected examinar = false;
  protected titulo = '';
  protected readonly validarTitulo = () => this.titulo.trim() ? null : 'Escribe un nombre para continuar.';

  constructor(private readonly toast: UiToastService) {}

  avisar(title: string): void { this.toast.show({ title, variant: 'success' }); }

  avisarProceso(): void {
    const tarea = new Promise<void>((resolve) => setTimeout(resolve, 650));
    void this.toast.promise(tarea, {
      loading: 'Preparando la muestra…',
      success: 'Muestra preparada.',
      error: 'No se pudo preparar la muestra.',
    });
  }
}
