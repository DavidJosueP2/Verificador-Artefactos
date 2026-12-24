import { CommonModule } from '@angular/common';
import { ChangeDetectionStrategy, ChangeDetectorRef, Component, ElementRef, EventEmitter, Input, OnChanges, OnDestroy,
  Output, SimpleChanges, ViewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ArrowRight, Focus, LucideAngularModule, Maximize, Minus, Network, Plus } from 'lucide-angular';
import { filterTableRows, UiColumn, UiColumnFilter } from '../ui/collections';
import { UiButton } from '../ui/primitives';
import { UiOption, UiSelect } from '../ui/select.component';
import { ComponenteSbom, InventarioSbom } from './sbom-cyclonedx';
import { altoNodo, anchoNodo, dibujarGrafoGeneral, dibujarGrafoSbom, NodoGrafoSbom, VistaGrafoSbom } from './sbom-grafo';

@Component({
  selector: 'app-sbom-grafo',
  standalone: true,
  imports: [CommonModule, FormsModule, LucideAngularModule, UiButton, UiSelect],
  templateUrl: './sbom-grafo.component.html',
  styleUrls: ['./sbom-grafo.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SbomGrafoComponent implements OnChanges, OnDestroy {
  private static secuencia = 0;
  @Input({ required: true }) inventario!: InventarioSbom;
  @Input({ required: true }) columnas!: readonly UiColumn[];
  @Input() filtros: readonly UiColumnFilter[] = [];
  @Input() busqueda = '';
  @Input() enfoque?: { componente: ComponenteSbom };
  @Output() readonly abrir = new EventEmitter<ComponenteSbom>();
  @ViewChild('lienzo') private lienzo?: ElementRef<HTMLElement>;

  protected readonly flecha = ArrowRight;
  protected readonly iconoAcercar = Plus;
  protected readonly iconoAlejar = Minus;
  protected readonly iconoCentrar = Focus;
  protected readonly iconoAjustar = Maximize;
  protected readonly iconoGeneral = Network;
  protected readonly id = 'sbom-grafo-' + ++SbomGrafoComponent.secuencia;
  protected readonly anchoNodo = anchoNodo;
  protected readonly altoNodo = altoNodo;
  protected readonly niveles = [
    { value: 1, label: '1 salto' }, { value: 2, label: '2 saltos' }, { value: 3, label: '3 saltos' },
    { value: 4, label: '4 saltos' }, { value: 5, label: '5 saltos' }, { value: 10, label: '10 saltos' },
    { value: 0, label: 'Sin límite' },
  ];
  protected opciones: UiOption<number>[] = [];
  protected coincidencias = new Set<ComponenteSbom>();
  protected centro?: ComponenteSbom;
  protected grafo?: VistaGrafoSbom;
  protected saltos = 1;
  protected zoom = 1;
  protected x = 0;
  protected y = 0;
  protected arrastre?: { id: number; x: number; y: number };
  private catalogo: ComponenteSbom[] = [];
  private indices = new Map<ComponenteSbom, number>();
  private general?: VistaGrafoSbom;
  private cuadroAjuste?: number;

  constructor(private readonly cambios: ChangeDetectorRef) {}

  ngOnChanges(cambios: SimpleChanges): void {
    if (cambios['inventario']) {
      this.catalogo = [...new Set([...this.inventario.componentes, ...this.inventario.grafo.nodos.values()])];
      this.indices = new Map(this.catalogo.map((paquete, indice) => [paquete, indice]));
      this.general = dibujarGrafoGeneral(this.inventario);
    }
    const cambioDeFiltro = cambios['inventario'] || cambios['filtros'] || cambios['busqueda'] || cambios['columnas'];
    if (cambioDeFiltro) {
      this.coincidencias = new Set(filterTableRows(this.inventario.componentes, this.columnas, this.filtros, this.busqueda));
    }
    const solicitado = (cambios['enfoque'] || cambios['inventario']) && this.enfoque?.componente;
    if (solicitado && this.indices.has(solicitado)) {
      this.enfocar(solicitado);
    } else if (cambios['inventario']) {
      this.verGeneral();
    } else if (cambioDeFiltro) {
      this.actualizarOpciones();
    }
  }

  ngOnDestroy(): void {
    if (this.cuadroAjuste !== undefined) cancelAnimationFrame(this.cuadroAjuste);
  }

  protected get hayFiltros(): boolean { return !!(this.busqueda.trim() || this.filtros.length); }
  protected get indiceCentro(): number | null { return this.centro ? this.indices.get(this.centro) ?? null : null; }
  protected get compacto(): boolean { return this.zoom < .55; }

  protected seleccionarCentro(indice: number): void {
    const componente = this.catalogo[indice];
    if (componente) this.enfocar(componente);
  }

  protected cambiarSaltos(saltos: number): void {
    this.saltos = saltos;
    if (this.centro) this.enfocar(this.centro);
  }

  protected verGeneral(lienzo?: HTMLElement): void {
    this.centro = undefined;
    this.grafo = this.general;
    this.actualizarOpciones();
    if (lienzo) {
      this.ajustar(lienzo);
      return;
    }
    if (this.cuadroAjuste !== undefined) cancelAnimationFrame(this.cuadroAjuste);
    this.cuadroAjuste = requestAnimationFrame(() => {
      this.cuadroAjuste = undefined;
      if (!this.centro && this.lienzo) this.ajustar(this.lienzo.nativeElement);
      this.cambios.markForCheck();
    });
  }

  protected fueraDelFiltro(nodo: NodoGrafoSbom): boolean {
    return this.hayFiltros && (!nodo.componente || !this.coincidencias.has(nodo.componente));
  }

  protected centrar(lienzo?: HTMLElement): void {
    const centro = this.grafo?.centro;
    if (!centro) {
      if (lienzo) this.ajustar(lienzo);
      return;
    }
    this.zoom = 1;
    this.x = -(centro.x + anchoNodo / 2);
    this.y = -(centro.y + altoNodo / 2);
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
      case 'Home': this.centrar(lienzo); break;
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
    return Math.max(Number.EPSILON, Math.min(1, lienzo.clientWidth / this.grafo.ancho, lienzo.clientHeight / this.grafo.alto));
  }

  private enfocar(componente: ComponenteSbom): void {
    this.centro = componente;
    this.grafo = dibujarGrafoSbom(this.inventario, componente, this.saltos || Infinity);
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
