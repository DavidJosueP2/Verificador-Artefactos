import { Clipboard } from '@angular/cdk/clipboard';
import { CommonModule } from '@angular/common';
import { AfterViewInit, Component, ElementRef, EventEmitter, Input, NgZone, OnChanges, OnDestroy, Output, SimpleChanges, ViewChild } from '@angular/core';
import type { Chart, ChartConfiguration } from 'chart.js';
import EmblaCarousel, { EmblaCarouselType } from 'embla-carousel';

type CodeLanguage = 'text' | 'json' | 'yaml' | 'bash' | 'sql';
let codeHighlighter: Promise<typeof import('highlight.js/lib/core')['default']> | undefined;

function loadCodeHighlighter() {
  codeHighlighter ??= Promise.all([
    import('highlight.js/lib/core'),
    import('highlight.js/lib/languages/json'),
    import('highlight.js/lib/languages/yaml'),
    import('highlight.js/lib/languages/bash'),
    import('highlight.js/lib/languages/sql'),
  ]).then(([core, json, yaml, bash, sql]) => {
    const highlighter = core.default.newInstance();
    highlighter.registerLanguage('json', json.default);
    highlighter.registerLanguage('yaml', yaml.default);
    highlighter.registerLanguage('bash', bash.default);
    highlighter.registerLanguage('sql', sql.default);
    return highlighter;
  }).catch((error) => {
    codeHighlighter = undefined;
    throw error;
  });
  return codeHighlighter;
}

@Component({
  selector: 'ui-avatar',
  standalone: true,
  imports: [CommonModule],
  host: { class: 'ui-avatar', role: 'img', '[attr.aria-label]': 'label' },
  template: `<span aria-hidden="true">{{ initials }}</span>
    <img *ngIf="src && !failed" [src]="src" alt="" (error)="failed = true">`,
})
export class UiAvatar implements OnChanges {
  @Input({ required: true }) label!: string;
  @Input() src?: string;
  @Input() fallback?: string;
  protected failed = false;

  protected get initials(): string {
    return this.fallback ?? this.label?.trim().split(/\s+/).slice(0, 2).map((name) => name.charAt(0).toLocaleUpperCase()).join('');
  }

  ngOnChanges(changes: SimpleChanges): void {
    if (changes['src']) this.failed = false;
  }
}

@Component({
  selector: 'ui-progress',
  standalone: true,
  imports: [CommonModule],
  template: `<progress class="ui-progress" [attr.aria-label]="label" [attr.value]="visibleValue" max="100"></progress>`,
})
export class UiProgress {
  @Input({ required: true }) label!: string;
  @Input() value: number | null = null;

  protected get visibleValue(): number | null {
    return this.value !== null && Number.isFinite(this.value) ? Math.min(100, Math.max(0, this.value)) : null;
  }
}

@Component({
  selector: 'ui-code-block',
  standalone: true,
  imports: [CommonModule],
  template: `
    <figure class="overflow-hidden rounded-surface border border-border bg-card">
      <figcaption class="flex items-center justify-between gap-3 px-3 py-2 text-sm font-semibold">
        <span>{{ label }}</span>
        <button type="button" class="ui-button" data-size="sm" data-variant="outline" (click)="copy()">Copiar</button>
      </figcaption>
      <pre class="ui-scroll-area bg-popover p-3 font-mono text-sm"><code *ngIf="highlighted !== null; else plain" class="ui-code" [innerHTML]="highlighted"></code><ng-template #plain><code>{{ code }}</code></ng-template></pre>
      <p class="sr-only" role="status">{{ feedback }}</p>
    </figure>
  `,
})
export class UiCodeBlock implements OnChanges, OnDestroy {
  @Input() label = 'Código';
  @Input() code = '';
  @Input() language: CodeLanguage = 'text';
  protected feedback = '';
  protected highlighted: string | null = null;
  private revision = 0;

  constructor(private readonly clipboard: Clipboard) {}

  ngOnChanges(): void {
    const revision = ++this.revision;
    this.highlighted = null;
    if (this.language === 'text' || !this.code) return;
    const { code, language } = this;
    void loadCodeHighlighter().then((highlighter) => {
      if (this.revision === revision) this.highlighted = highlighter.highlight(code, { language }).value;
    }).catch(() => {
      // The escaped plain-text view remains available.
    });
  }

  ngOnDestroy(): void { this.revision++; }

  protected copy(): void {
    this.feedback = this.clipboard.copy(this.code) ? 'Copiado al portapapeles.' : 'No se pudo copiar.';
  }
}

@Component({
  selector: 'ui-carousel',
  standalone: true,
  imports: [CommonModule],
  template: `
    <section role="region" aria-roledescription="carrusel" [attr.aria-label]="label">
      <div class="overflow-hidden rounded-surface" #viewport>
        <div class="ui-carousel-track"><ng-content></ng-content></div>
      </div>
      <div class="mt-3 flex flex-wrap items-center gap-2">
        <button class="ui-button" data-size="sm" data-variant="outline" type="button" [disabled]="!hasPrevious"
          (click)="carousel?.scrollPrev()">Anterior</button>
        <button class="ui-button" data-size="sm" data-variant="outline" type="button" [disabled]="!hasNext"
          (click)="carousel?.scrollNext()">Siguiente</button>
        <span *ngIf="count" class="text-sm tabular-nums text-muted-foreground" aria-live="polite">{{ selected + 1 }} de {{ count }}</span>
      </div>
    </section>
  `,
})
export class UiCarousel implements AfterViewInit, OnDestroy {
  @Input() label = 'Carrusel';
  @ViewChild('viewport', { static: true }) private viewport!: ElementRef<HTMLElement>;
  protected carousel?: EmblaCarouselType;
  protected hasPrevious = false;
  protected hasNext = false;
  protected count = 0;
  protected selected = 0;

  constructor(private readonly zone: NgZone) {}

  ngAfterViewInit(): void {
    const node = this.viewport.nativeElement;
    const direction = getComputedStyle(node).direction === 'rtl' ? 'rtl' : 'ltr';
    this.carousel = this.zone.runOutsideAngular(() => EmblaCarousel(node, { direction }));
    this.carousel.on('select', this.update).on('reInit', this.update);
    queueMicrotask(() => { if (this.carousel) this.update(this.carousel); });
  }

  ngOnDestroy(): void {
    this.carousel?.destroy();
    this.carousel = undefined;
  }

  private readonly update = (carousel: EmblaCarouselType) => this.zone.run(() => {
    this.hasPrevious = carousel.canScrollPrev();
    this.hasNext = carousel.canScrollNext();
    this.count = carousel.scrollSnapList().length;
    this.selected = carousel.selectedScrollSnap();
  });
}

@Component({
  selector: 'ui-chart',
  standalone: true,
  imports: [CommonModule],
  template: `<div class="ui-chart" [hidden]="failed"><canvas #canvas role="img" [attr.aria-label]="label"></canvas></div>
    <p *ngIf="failed" class="text-sm text-muted-foreground" role="status">No se pudo cargar el gráfico.</p>
    <ng-content></ng-content>`,
})
export class UiChart implements AfterViewInit, OnChanges, OnDestroy {
  @Input({ required: true }) config!: ChartConfiguration;
  @Input({ required: true }) label!: string;
  @ViewChild('canvas', { static: true }) private canvas!: ElementRef<HTMLCanvasElement>;
  protected failed = false;
  private chart?: Chart;
  private renderId = 0;
  private ready = false;
  private themeObserver?: MutationObserver;

  ngAfterViewInit(): void {
    this.ready = true;
    const root = this.canvas.nativeElement.ownerDocument.documentElement;
    this.themeObserver = new MutationObserver(() => { void this.render(); });
    this.themeObserver.observe(root, { attributes: true, attributeFilter: ['class', 'style'] });
    void this.render();
  }
  ngOnChanges(): void { if (this.ready) void this.render(); }
  ngOnDestroy(): void {
    this.ready = false;
    this.themeObserver?.disconnect();
    this.chart?.destroy();
  }

  private async render(): Promise<void> {
    const id = ++this.renderId;
    try {
      const { default: ChartJs } = await import('chart.js/auto');
      if (!this.ready || id !== this.renderId || !this.config) return;
      if (this.failed) this.failed = false;
      const canvas = this.canvas.nativeElement;
      const style = getComputedStyle(canvas);
      const swatch = canvas.ownerDocument.createElement('canvas');
      swatch.width = swatch.height = 1;
      const context = swatch.getContext('2d', { willReadFrequently: true });
      const color = (name: string) => {
        const value = style.getPropertyValue(`--${name}`).trim();
        if (!context || !value) return value;
        context.clearRect(0, 0, 1, 1);
        context.fillStyle = value;
        context.fillRect(0, 0, 1, 1);
        const [red, green, blue, alpha] = Array.from(context.getImageData(0, 0, 1, 1).data);
        return `rgba(${red}, ${green}, ${blue}, ${alpha / 255})`;
      };
      const palette = [1, 2, 3, 4, 5].map((index) => color(`chart-${index}`));
      const segmented = ['pie', 'doughnut', 'polarArea'].includes(this.config.type);
      this.chart?.destroy();
      this.chart = new ChartJs(canvas, {
        ...this.config,
        data: {
          ...this.config.data,
          datasets: this.config.data.datasets.map((dataset, index) => {
            const themed = { ...dataset };
            themed.borderColor ??= palette[index % palette.length];
            themed.backgroundColor ??= segmented
              ? dataset.data.map((_, point) => palette[point % palette.length])
              : palette[index % palette.length];
            return themed;
          }),
        },
        options: {
          responsive: true, maintainAspectRatio: false,
          color: color('muted-foreground'), borderColor: color('border'), ...this.config.options,
        },
      });
    } catch {
      if (this.ready && id === this.renderId) this.failed = true;
    }
  }
}

@Component({
  selector: 'ui-message-scroller',
  standalone: true,
  imports: [CommonModule],
  template: `
    <div #viewport class="ui-scroll-area" tabindex="0" role="log" [attr.aria-label]="label" (scroll)="checkPosition()">
      <div #content><ng-content></ng-content></div>
    </div>
    <button *ngIf="!atEnd" type="button" class="ui-button mt-2" data-size="sm" data-variant="outline"
      (click)="scrollToEnd()">Ir al mensaje más reciente</button>
  `,
})
export class UiMessageScroller implements AfterViewInit, OnDestroy {
  @Input() label = 'Mensajes';
  @ViewChild('viewport', { static: true }) private viewport!: ElementRef<HTMLElement>;
  @ViewChild('content', { static: true }) private content!: ElementRef<HTMLElement>;
  protected atEnd = true;
  private observer?: ResizeObserver;

  constructor(private readonly zone: NgZone) {}

  ngAfterViewInit(): void {
    this.observer = new ResizeObserver(() => this.zone.run(() => {
      if (this.atEnd) this.scrollToEnd();
      this.checkPosition();
    }));
    this.observer.observe(this.content.nativeElement);
  }

  ngOnDestroy(): void { this.observer?.disconnect(); }

  protected checkPosition(): void {
    const node = this.viewport.nativeElement;
    this.atEnd = node.scrollHeight - node.clientHeight - node.scrollTop <= 16;
  }

  protected scrollToEnd(): void {
    const node = this.viewport.nativeElement;
    node.scrollTop = node.scrollHeight;
    this.atEnd = true;
  }
}

export type Feedback = 'positive' | 'negative' | null;

@Component({
  selector: 'ui-social-feedback',
  standalone: true,
  template: `
    <div class="inline-flex flex-wrap items-center gap-1" role="group" [attr.aria-label]="label">
      <button class="ui-button" type="button" data-size="sm" [attr.aria-pressed]="value === 'positive'"
        [attr.data-variant]="value === 'positive' ? 'secondary' : 'ghost'" (click)="choose('positive')">Útil</button>
      <button class="ui-button" type="button" data-size="sm" [attr.aria-pressed]="value === 'negative'"
        [attr.data-variant]="value === 'negative' ? 'secondary' : 'ghost'" (click)="choose('negative')">Poco útil</button>
    </div>
  `,
})
export class UiSocialFeedback {
  @Input() label = 'Valoración';
  @Input() value: Feedback = null;
  @Output() readonly valueChange = new EventEmitter<Feedback>();

  protected choose(value: Feedback): void {
    this.value = this.value === value ? null : value;
    this.valueChange.emit(this.value);
  }
}
