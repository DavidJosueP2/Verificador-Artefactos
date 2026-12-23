import { DIALOG_DATA } from '@angular/cdk/dialog';
import { CommonModule } from '@angular/common';
import { ChangeDetectorRef, Component, ElementRef, Inject, ViewChild } from '@angular/core';
import { ArrowLeft, ChevronRight, LucideAngularModule } from 'lucide-angular';
import { UiDialogPanel } from '../ui/overlays';
import { UiBadge } from '../ui/primitives';
import { ComponenteSbom, DetalleDependenciaSbom, detallarDependencia, InventarioSbom } from './sbom-cyclonedx';

interface DatosDetalleSbom {
  inventario: InventarioSbom;
  componente: ComponenteSbom;
}

@Component({
  standalone: true,
  imports: [CommonModule, LucideAngularModule, UiDialogPanel, UiBadge],
  templateUrl: './detalle-componente-sbom.component.html',
})
export class DetalleComponenteSbomComponent {
  @ViewChild('titulo', { static: true }) private titulo!: ElementRef<HTMLHeadingElement>;
  protected readonly flecha = ChevronRight;
  protected readonly flechaVolver = ArrowLeft;
  protected detalle: DetalleDependenciaSbom;
  private readonly historial: DetalleDependenciaSbom[] = [];

  constructor(@Inject(DIALOG_DATA) private readonly datos: DatosDetalleSbom, private readonly cambio: ChangeDetectorRef) {
    this.detalle = detallarDependencia(datos.inventario, datos.componente);
  }

  protected get anterior(): ComponenteSbom | undefined {
    return this.historial[this.historial.length - 1]?.componente;
  }

  protected abrir(componente: ComponenteSbom): void {
    this.historial.push(this.detalle);
    this.mostrar(detallarDependencia(this.datos.inventario, componente));
  }

  protected volver(): void {
    const detalle = this.historial.pop();
    if (detalle) this.mostrar(detalle);
  }

  private mostrar(detalle: DetalleDependenciaSbom): void {
    this.detalle = detalle;
    this.cambio.detectChanges();
    this.titulo.nativeElement.focus();
  }
}
