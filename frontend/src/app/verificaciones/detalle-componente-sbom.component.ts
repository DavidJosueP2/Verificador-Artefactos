import { AvisosComponent, RevisionSca } from '../inventario/sca';
import { RouterLink } from '@angular/router';
import { DIALOG_DATA, DialogRef } from '@angular/cdk/dialog';
import { CommonModule } from '@angular/common';
import { ChangeDetectorRef, Component, ElementRef, Inject, ViewChild } from '@angular/core';
import { ArrowLeft, ChevronRight, LucideAngularModule, Workflow } from 'lucide-angular';
import { UiDialogPanel } from '../ui/overlays';
import { UiBadge, UiButton } from '../ui/primitives';
import { ComponenteSbom, DetalleDependenciaSbom, detallarDependencia, InventarioSbom } from './sbom-cyclonedx';

export interface DatosDetalleSbom {
  sca?: RevisionSca;
  inventario: InventarioSbom;
  componente: ComponenteSbom;
}

@Component({
  standalone: true,
  imports: [CommonModule, RouterLink, AvisosComponent, LucideAngularModule, UiDialogPanel, UiBadge, UiButton],
  templateUrl: './detalle-componente-sbom.component.html',
})
export class DetalleComponenteSbomComponent {
  @ViewChild('titulo', { static: true }) private titulo!: ElementRef<HTMLHeadingElement>;
  protected readonly flecha = ChevronRight;
  protected readonly flechaVolver = ArrowLeft;
  protected readonly iconoGrafo = Workflow;
  protected detalle: DetalleDependenciaSbom;
  private readonly historial: DetalleDependenciaSbom[] = [];

  constructor(@Inject(DIALOG_DATA) private readonly datos: DatosDetalleSbom, private readonly cambio: ChangeDetectorRef,
              private readonly dialogo: DialogRef<ComponenteSbom>) {
    this.detalle = detallarDependencia(datos.inventario, datos.componente);
  }

  protected get aparicion() {
    return this.datos.sca?.componentes[this.datos.inventario.componentes.indexOf(this.detalle.componente)];
  }

  protected get analisis() {
    return this.datos.sca?.historial.find(a => a.id === this.datos.sca?.seleccion);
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

  protected centrarEnGrafo(): void {
    this.dialogo.close(this.detalle.componente);
  }

  private mostrar(detalle: DetalleDependenciaSbom): void {
    this.detalle = detalle;
    this.cambio.detectChanges();
    this.titulo.nativeElement.focus();
  }
}
