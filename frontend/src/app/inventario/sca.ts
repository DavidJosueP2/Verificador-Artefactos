import { CommonModule } from '@angular/common';
import { Component, Input } from '@angular/core';

export const api = '/verificador-artefactos/api/inventario';
export const niveles = ['Desconocida', 'Insignificante', 'Baja', 'Media', 'Alta', 'Crítica'];
export const estados: Record<string, string> = {
  PENDIENTE: 'Pendiente', EN_ANALISIS: 'En análisis', FALLIDO: 'Falló el análisis',
  INSUFICIENTE: 'Información insuficiente', DESACTUALIZADO: 'Desactualizado',
  CON_HALLAZGOS: 'Con hallazgos', SIN_HALLAZGOS: 'Sin hallazgos conocidos',
};

export interface Base {
  construida?: string;
  actualizada?: string;
  valida: boolean;
  error?: string;
}
export interface Hallazgo {
  aviso: string;
  nivel: number;
  corregible: boolean;
  datos: {
    vulnerability: {
      id: string; description?: string; dataSource?: string; severity?: string;
      urls?: string[]; fix?: { versions?: string[]; state?: string };
      cvss?: { vector: string; metrics: { baseScore: number } }[];
    };
    relatedVulnerabilities?: { id: string }[];
    matchDetails?: { type: string; found?: { versionConstraint?: string } }[];
    artifact: { name: string; version: string };
  }[];
}
export interface Aparicion {
  ordinal: number;
  familia: string;
  variante: string;
  evaluable: boolean;
  hallazgos: Hallazgo[];
}
export interface Analisis {
  id: string; fecha: string; generado?: string; motor: string; base: string; construida?: string;
  estado: string; sha?: string; configuracion: string; duracion: number; omitidos: number;
}
export interface RevisionSca {
  documento: string; sha: string; estado: string; error?: string; seleccion?: string; ultimo?: string;
  base: Base; historial: Analisis[]; componentes: Aparicion[];
}

export function estadoComponente(item: Aparicion, estado: string): string {
  if (!item.evaluable) return estados['INSUFICIENTE'];
  if (estado === 'CON_HALLAZGOS' || estado === 'SIN_HALLAZGOS')
    return estados[item.hallazgos.length ? 'CON_HALLAZGOS' : 'SIN_HALLAZGOS'];
  return estados[estado] || 'Sin análisis disponible';
}

@Component({
  standalone: true,
  selector: 'app-avisos',
  imports: [CommonModule],
  template: `
    <details *ngFor="let h of hallazgos" class="border-t border-border py-2 text-sm">
      <summary class="cursor-pointer break-words font-medium">
        <span [class.text-destructive]="h.nivel >= 4">{{ niveles[h.nivel] }}</span> · {{ h.aviso }}
        <span *ngIf="h.corregible" class="text-xs text-muted-foreground"> · Con corrección</span>
      </summary>
      <div *ngFor="let m of h.datos" class="mt-3 space-y-2 break-words text-xs">
        <p class="font-semibold">{{ m.artifact.name }} {{ m.artifact.version }} · {{ m.vulnerability.id }}
          <ng-container *ngFor="let alias of m.relatedVulnerabilities"> · {{ alias.id }}</ng-container>
        </p>
        <p>{{ m.vulnerability.description || 'Sin descripción del proveedor.' }}</p>
        <p>Severidad original · {{ m.vulnerability.severity || 'Sin dato' }}</p>
        <p *ngFor="let valor of m.vulnerability.cvss" class="break-all">CVSS {{ valor.metrics.baseScore }} · {{ valor.vector }}</p>
        <p *ngFor="let detalle of m.matchDetails">Coincidencia {{ detalle.type }}
          <span *ngIf="detalle.found?.versionConstraint as rango"> · Rango afectado {{ rango }}</span>
        </p>
        <p>Versiones corregidas · {{ m.vulnerability.fix?.versions?.join(', ') || 'Sin versión indicada' }}
          <span *ngIf="m.vulnerability.fix?.state as estado">({{ estado }})</span>
        </p>
        <a *ngIf="m.vulnerability.dataSource as fuente" class="block underline" target="_blank" rel="noopener noreferrer" [href]="fuente">Consultar aviso original</a>
        <details *ngIf="m.vulnerability.urls?.length">
          <summary class="cursor-pointer">Referencias</summary>
          <a *ngFor="let url of m.vulnerability.urls" class="block break-all underline" target="_blank" rel="noopener noreferrer" [href]="url">{{ url }}</a>
        </details>
      </div>
      <p class="mt-3 text-xs text-muted-foreground">El aviso corresponde a la versión identificada. La posibilidad de explotación en esta aplicación no se ha evaluado.</p>
    </details>
  `,
})
export class AvisosComponent {
  @Input() hallazgos: Hallazgo[] = [];
  protected readonly niveles = niveles;
}
