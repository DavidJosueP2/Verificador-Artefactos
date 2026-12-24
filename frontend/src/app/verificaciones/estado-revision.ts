import { BadgeVariant } from '../ui/primitives';

export type DecisionRevision = 'SATISFACE_PERFIL' | 'NO_SATISFACE_PERFIL' | 'NO_DETERMINADA';
export type EstadoVisual = { etiqueta: string; variante: BadgeVariant };

export const decisionesRevision: Record<DecisionRevision, EstadoVisual> = {
  SATISFACE_PERFIL: { etiqueta: 'Satisface el perfil', variante: 'success' },
  NO_SATISFACE_PERFIL: { etiqueta: 'No satisface el perfil', variante: 'destructive' },
  NO_DETERMINADA: { etiqueta: 'Indeterminada', variante: 'warning' },
};

export const variantesControl: Record<string, BadgeVariant> = {
  ACREDITADO: 'success', REFUTADO: 'destructive', ERROR: 'destructive',
  INDETERMINADO: 'warning', NO_APLICA: 'secondary', ACREDITADA: 'success',
  REFUTADA: 'destructive', INDETERMINADA: 'warning', NO_EJECUTADA: 'secondary',
};
