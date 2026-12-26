import { CommonModule } from '@angular/common';
import { Component, DestroyRef, OnInit } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { Activity, ChevronRight, GitBranch, History, Layers3, LucideAngularModule, Plus, Search } from 'lucide-angular';
import { UiBadge, UiButton } from '../ui/primitives';
import { UiClearFilters } from '../ui/clear-filters.component';
import { UiOption, UiSelect } from '../ui/select.component';
import { EstadoVisual } from '../verificaciones/estado-revision';
import { EcosistemaEntorno, iconoEcosistema } from './entornos';
import { IconoProyectoComponent } from './icono-proyecto.component';
import { Proyecto, ProyectosApi, avisoConexion, errorProyecto, estadoActividad, origenActividad } from './proyectos.api';

const ecosistemas: { value: EcosistemaEntorno; label: string; icono: string }[] = [
  { value: 'npm', label: 'npm', icono: iconoEcosistema('npm') },
  { value: 'maven', label: 'Maven', icono: iconoEcosistema('maven') },
  { value: 'gradle', label: 'Gradle', icono: iconoEcosistema('gradle') },
];

interface FilaProyecto {
  proyecto: Proyecto;
  fuente: 'servidor' | 'actions';
  ecosistemas: typeof ecosistemas;
  revision: EstadoVisual;
}

@Component({
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink, LucideAngularModule, UiBadge, UiButton, UiSelect, UiClearFilters, IconoProyectoComponent],
  templateUrl: './proyectos.component.html',
})
export class ProyectosComponent implements OnInit {
  protected readonly agregar = Plus;
  protected readonly buscar = Search;
  protected readonly abrir = ChevronRight;
  protected readonly origen = origenActividad;
  protected readonly filtros = [
    { campo: 'estado', etiqueta: 'Estado', icono: Activity, opciones: [
      { value: 'activo', label: 'Activo' }, { value: 'pausado', label: 'Pausado' },
    ] as UiOption[] },
    { campo: 'fuente', etiqueta: 'Fuente', icono: GitBranch, opciones: [
      { value: 'servidor', label: 'Servidor propio' }, { value: 'actions', label: 'GitHub Actions' },
    ] as UiOption[] },
    { campo: 'ecosistema', etiqueta: 'Ecosistema', icono: Layers3, opciones: [
      ...ecosistemas, { value: 'sin-datos', label: 'Sin datos de entorno' },
    ] as UiOption[] },
    { campo: 'revision', etiqueta: 'Última revisión', icono: History, opciones: [] as UiOption[] },
  ];
  protected proyectos?: FilaProyecto[];
  protected seleccion: Record<string, string[] | null> = {};
  protected busqueda = '';
  protected error = '';
  protected aviso = '';

  constructor(private api: ProyectosApi, private ruta: ActivatedRoute, private destroy: DestroyRef) {}

  ngOnInit(): void {
    this.aviso = avisoConexion(this.ruta.snapshot.queryParamMap.get('conexion'));
    this.cargar();
  }

  protected cargar(): void {
    this.error = '';
    this.api.listar().pipe(takeUntilDestroyed(this.destroy)).subscribe({
      next: proyectos => {
        this.proyectos = proyectos.map(proyecto => ({
          proyecto,
          fuente: proyecto.comando ? 'servidor' : 'actions',
          ecosistemas: this.ecosistemasProyecto(proyecto),
          revision: proyecto.ultimaRevision ? estadoActividad(proyecto.ultimaRevision)
            : { etiqueta: proyecto.ultimaRevision === null ? 'Sin revisiones' : 'Sin datos de revisión', variante: 'secondary' },
        }));
        this.filtros[3].opciones = Array.from(new Set(this.proyectos.map(fila => fila.revision.etiqueta)))
          .map(etiqueta => ({ value: etiqueta, label: etiqueta }));
      },
      error: error => this.error = errorProyecto(error, 'No se pudo cargar el listado de proyectos.'),
    });
  }

  protected get visibles(): FilaProyecto[] {
    const { estado, fuente, ecosistema, revision } = this.seleccion;
    const termino = this.normalizar(this.busqueda.trim());
    return (this.proyectos ?? []).filter(fila => {
      const p = fila.proyecto;
      const herramientas = fila.ecosistemas.length ? fila.ecosistemas.map(e => e.value) : ['sin-datos'];
      return (!termino || this.normalizar(p.nombre + ' ' + p.nombreRepositorio).includes(termino)) &&
        (!estado?.length || estado.includes(p.activo ? 'activo' : 'pausado')) &&
        (!fuente?.length || fuente.includes(fila.fuente)) &&
        (!ecosistema?.length || herramientas.some(herramienta => ecosistema.includes(herramienta))) &&
        (!revision?.length || revision.includes(fila.revision.etiqueta));
    });
  }

  protected limpiar(): void {
    this.busqueda = '';
    this.seleccion = {};
  }

  protected get filtrosActivos(): boolean {
    return !!this.busqueda.trim() || Object.values(this.seleccion).some(valores => !!valores?.length);
  }

  protected identificar(_: number, fila: FilaProyecto): string { return fila.proyecto.id; }

  private ecosistemasProyecto(proyecto: Proyecto): typeof ecosistemas {
    const usados = new Set<EcosistemaEntorno>();
    const entornos = proyecto.componentes?.length ? proyecto.componentes :
      [{ entorno: proyecto.entorno ?? '', comando: proyecto.comando ?? '' }];
    for (const { entorno, comando } of entornos) {
      if (entorno.startsWith('node') || entorno.includes('-node')) usados.add('npm');
      if (entorno.startsWith('gradle') || (entorno.startsWith('java') && /\bgradlew?\b/.test(comando))) usados.add('gradle');
      if (entorno.startsWith('maven') || (entorno.startsWith('java') && !/\bgradlew?\b/.test(comando))) usados.add('maven');
    }
    return ecosistemas.filter(e => usados.has(e.value));
  }

  private normalizar(texto: string): string {
    return texto.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase();
  }
}
