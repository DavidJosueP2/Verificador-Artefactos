import { DOCUMENT } from '@angular/common';
import { inject, Injectable, OnDestroy, signal } from '@angular/core';

export type Tema = 'system' | 'light' | 'dark';
const preferencia = 'ui-theme';
const consultaOscuro = '(prefers-color-scheme: dark)';

function leerTema(documento: Document): Tema {
  try {
    const guardado = documento.defaultView?.localStorage.getItem(preferencia);
    return guardado === 'light' || guardado === 'dark' ? guardado : 'system';
  } catch {
    return 'system';
  }
}

export function aplicarTemaInicial(documento: Document): void {
  const tema = leerTema(documento);
  const oscuro = documento.defaultView?.matchMedia(consultaOscuro).matches ?? false;
  documento.documentElement.classList.toggle('dark', tema === 'dark' || (tema === 'system' && oscuro));
}

@Injectable({ providedIn: 'root' })
export class TemaService implements OnDestroy {
  private readonly documento = inject(DOCUMENT);
  private readonly esquema = this.documento.defaultView?.matchMedia(consultaOscuro);
  private readonly tema = signal<Tema>(leerTema(this.documento));
  readonly actual = this.tema.asReadonly();
  private readonly actualizar = () => this.documento.documentElement.classList.toggle(
    'dark', this.tema() === 'dark' || (this.tema() === 'system' && Boolean(this.esquema?.matches)),
  );

  constructor() {
    this.actualizar();
    this.esquema?.addEventListener('change', this.actualizar);
  }

  seleccionar(tema: Tema): void {
    this.tema.set(tema);
    this.actualizar();
    try {
      this.documento.defaultView?.localStorage.setItem(preferencia, tema);
    } catch { /* La elección permanece activa durante la sesión. */ }
  }

  ngOnDestroy(): void {
    this.esquema?.removeEventListener('change', this.actualizar);
  }
}
