import { CommonModule } from '@angular/common';
import { ChangeDetectionStrategy, Component, EventEmitter, Input, OnChanges, Output, SimpleChanges } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ArrowRight, Focus, LucideAngularModule, Maximize, Minus, Plus } from 'lucide-angular';
import { filterTableRows, UiColumn, UiColumnFilter } from '../ui/collections';
import { UiButton } from '../ui/primitives';
import { UiOption, UiSelect } from '../ui/select.component';
import { ComponenteSbom, InventarioSbom } from './sbom-cyclonedx';
import { altoNodo, anchoNodo, dibujarGrafoSbom, NodoGrafoSbom, VistaGrafoSbom } from './sbom-grafo';

@Component({
  selector: 'app-sbom-grafo',
  standalone: true,
  imports: [CommonModule, FormsModule, LucideAngularModule, UiButton, UiSelect],
  templateUrl: './sbom-grafo.component.html',
  styleUrls: ['./sbom-grafo.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SbomGrafoComponent implements OnChanges {
  private static secuencia = 0;
  @Input({ required: true }) inventario!: InventarioSbom;
  @Input({ required: true }) columnas!: readonly UiColumn[];
  @Input() filtros: readonly UiColumnFilter[] = [];
  @Input() busqueda = '';
  @Input() enfoque?: { componente: ComponenteSbom };
  @Output() readonly abrir = new EventEmitter<ComponenteSbom>();

  protected readonly flecha = ArrowRight;
  protected readonly iconoAcercar = Plus;
  protected readonly iconoAlejar = Minus;
  protected readonly iconoCentrar = Focus;
  protected readonly iconoAjustar = Maximize;
  protected readonly id = 'sbom-grafo-' + ++SbomGrafoComponent.secuencia;
  protected readonly anchoNodo = anchoNodo;
  protected readonly altoNodo = altoNodo;
  protected readonly niveles = [
    { value: 1, label: '1 salto' }, { value: 2, label: '2 saltos' }, { value: 3, label: '3 saltos' },
  ];
  protected catalogo: ComponenteSbom[] = [];
  protected opciones: UiOption<number>[] = [];
  protected coincidencias = new Set<ComponenteSbom>();
  protected centro?: ComponenteSbom;
  protected indiceCentro?: number;
  protected grafo?: VistaGrafoSbom;
  protected saltos = 1;
  protected zoom = 1;
  protected x = 0;
  protected y = 0;
  protected arrastre?: { id: number; x: number; y: number };
  private indices = new Map<ComponenteSbom, number>();

  ngOnChanges(cambios: SimpleChanges): void {
    if (cambios['inventario']) {
      this.catalogo = [...new Set([...this.inventario.componentes, ...this.inventario.grafo.nodos.values()])];
      this.indices = new Map(this.catalogo.map((paquete, indice) => [paquete, indice]));
    }
    const cambioDeFiltro = cambios['inventario'] || cambios['filtros'] || cambios['busqueda'] || cambios['columnas'];
    if (cambioDeFiltro) {
      this.coincidencias = new Set(filterTableRows(this.inventario.componentes, this.columnas, this.filtros, this.busqueda));
    }
    const solicitado = cambios['enfoque'] && this.enfoque?.componente;
    if (solicitado && this.indices.has(solicitado) && this.coincidencias.size) {
      this.enfocar(solicitado);
    } else if (!this.centro || (cambioDeFiltro && !this.coincidencias.has(this.centro))) {
      const origen = this.inventario.grafo.origenes
        .map(ref => this.inventario.grafo.nodos.get(ref))
        .find(paquete => paquete && this.coincidencias.has(paquete));
      this.enfocar(origen ?? this.coincidencias.values().next().value);
    } else if (cambioDeFiltro) {
      this.actualizarOpciones();
    }
  }

  protected get hayFiltros(): boolean { return !!(this.busqueda.trim() || this.filtros.length); }

  protected seleccionarCentro(indice: number): void {
    this.enfocar(this.catalogo[indice]);
  }

  protected cambiarSaltos(saltos: number): void {
    this.saltos = saltos;
    this.enfocar(this.centro);
  }

  protected fueraDelFiltro(nodo: NodoGrafoSbom): boolean {
    return this.hayFiltros && (!nodo.componente || !this.coincidencias.has(nodo.componente));
  }

  protected centrar(): void {
    if (!this.grafo) return;
    this.zoom = 1;
    this.x = -(this.grafo.centro.x + anchoNodo / 2);
    this.y = -(this.grafo.centro.y + altoNodo / 2);
  }

  protected ajustar(lienzo: HTMLElement): void {
    if (!this.grafo) return;
    this.zoom = this.zoomDeAjuste(lienzo);
    this.x = -this.grafo.ancho * this.zoom / 2;
    this.y = -this.grafo.alto * this.zoom / 2;
  }

  protected zoomMinimo(lienzo: HTMLElement): number { return Math.min(.25, this.zoomDeAjuste(lienzo)); }

  protected cambiarZoom(lienzo: HTMLElement, factor: number, x = 0, y = 0): void {
    const nuevo = Math.max(this.zoomMinimo(lienzo), Math.min(2.5, this.zoom * factor));
    const razon = nuevo / this.zoom;
    this.x = x + (this.x - x) * razon;
    this.y = y + (this.y - y) * razon;
    this.zoom = nuevo;
  }

  protected rueda(evento: WheelEvent, lienzo: HTMLElement): void {
    if ((!evento.ctrlKey && !evento.metaKey) || !evento.deltaY) return;
    evento.preventDefault();
    const rect = lienzo.getBoundingClientRect();
    this.cambiarZoom(lienzo, evento.deltaY < 0 ? 1.12 : 1 / 1.12,
      evento.clientX - rect.left - rect.width / 2, evento.clientY - rect.top - rect.height / 2);
  }

  protected comenzarArrastre(evento: PointerEvent, lienzo: HTMLElement): void {
    if (!evento.isPrimary || evento.button !== 0 || (evento.target as Element).closest('button')) return;
    lienzo.setPointerCapture(evento.pointerId);
    this.arrastre = { id: evento.pointerId, x: evento.clientX - this.x, y: evento.clientY - this.y };
  }

  protected mover(evento: PointerEvent): void {
    if (this.arrastre?.id !== evento.pointerId) return;
    this.x = evento.clientX - this.arrastre.x;
    this.y = evento.clientY - this.arrastre.y;
  }

  protected terminarArrastre(evento: PointerEvent): void {
    if (this.arrastre?.id === evento.pointerId) this.arrastre = undefined;
  }

  protected teclado(evento: KeyboardEvent, lienzo: HTMLElement): void {
    if (evento.target !== lienzo || evento.ctrlKey || evento.metaKey || evento.altKey) return;
    switch (evento.key) {
      case 'ArrowLeft': this.x += 64; break;
      case 'ArrowRight': this.x -= 64; break;
      case 'ArrowUp': this.y += 64; break;
      case 'ArrowDown': this.y -= 64; break;
      case '+': this.cambiarZoom(lienzo, 1.25); break;
      case '-': this.cambiarZoom(lienzo, .8); break;
      case 'Home': this.centrar(); break;
      default: return;
    }
    evento.preventDefault();
  }

  protected revelarNodo(evento: FocusEvent, nodo: NodoGrafoSbom, lienzo: HTMLElement): void {
    if (!(evento.target as HTMLElement).matches(':focus-visible')) return;
    const margenX = Math.max(0, (lienzo.clientWidth - anchoNodo * this.zoom) / 2 - 10);
    const margenY = Math.max(0, (lienzo.clientHeight - altoNodo * this.zoom) / 2 - 10);
    const x = this.x + (nodo.x + anchoNodo / 2) * this.zoom;
    const y = this.y + (nodo.y + altoNodo / 2) * this.zoom;
    this.x += Math.max(-margenX, Math.min(margenX, x)) - x;
    this.y += Math.max(-margenY, Math.min(margenY, y)) - y;
  }

  private zoomDeAjuste(lienzo: HTMLElement): number {
    if (!this.grafo) return 1;
    return Math.max(.01, Math.min(1, lienzo.clientWidth / this.grafo.ancho, lienzo.clientHeight / this.grafo.alto));
  }

  private enfocar(componente?: ComponenteSbom): void {
    this.centro = componente;
    this.indiceCentro = componente && this.indices.get(componente);
    this.grafo = componente && dibujarGrafoSbom(this.inventario, componente, this.saltos);
    this.actualizarOpciones();
    this.centrar();
  }

  private actualizarOpciones(): void {
    const disponibles = [...this.coincidencias];
    if (this.centro && !this.coincidencias.has(this.centro)) disponibles.push(this.centro);
    this.opciones = disponibles.map(paquete => ({
      value: this.indices.get(paquete)!,
      label: [paquete.nombre, paquete.version, paquete.ecosistema].filter(Boolean).join(' · '),
    }));
  }
}
