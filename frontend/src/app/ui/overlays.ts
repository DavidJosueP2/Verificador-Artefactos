import { CommonModule } from '@angular/common';
import { Dialog, DialogModule, DialogRef } from '@angular/cdk/dialog';
import { ConnectedPosition, Overlay, OverlayModule, OverlayRef } from '@angular/cdk/overlay';
import { TemplatePortal } from '@angular/cdk/portal';
import { Component, Directive, ElementRef, Input, OnDestroy, TemplateRef, ViewContainerRef } from '@angular/core';
import { Subscription } from 'rxjs';

type DialogKind = 'dialog' | 'alert-dialog' | 'sheet' | 'drawer';
let nextPopoverId = 0;

@Directive({
  selector: 'button[uiDialogTrigger]',
  standalone: true,
  host: { 'aria-haspopup': 'dialog', '(click)': 'open()' },
})
export class UiDialogTrigger implements OnDestroy {
  @Input({ required: true }) uiDialogTrigger!: TemplateRef<unknown>;
  @Input({ required: true }) dialogLabel!: string;
  @Input() dialogKind: DialogKind = 'dialog';
  @Input() dialogDescribedBy?: string;
  private ref?: DialogRef<unknown, unknown>;

  constructor(private readonly dialog: Dialog, private readonly overlay: Overlay) {}

  open(): void {
    if (this.ref) return;
    const side = this.dialogKind === 'sheet';
    const bottom = this.dialogKind === 'drawer';
    const position = this.overlay.position().global();
    if (side) position.right('0').top('0');
    else if (bottom) position.centerHorizontally().bottom('0');
    else position.centerHorizontally().centerVertically();

    this.ref = this.dialog.open(this.uiDialogTrigger, {
      ariaLabel: this.dialogLabel,
      ariaDescribedBy: this.dialogDescribedBy ?? null,
      role: this.dialogKind === 'alert-dialog' ? 'alertdialog' : 'dialog',
      backdropClass: 'ui-dialog-backdrop',
      panelClass: ['ui-dialog-window', `ui-${this.dialogKind}`],
      width: bottom ? '100%' : side ? 'min(26rem, 100vw)' : 'min(29rem, calc(100vw - 2rem))',
      height: side ? '100dvh' : undefined,
      maxWidth: '100vw',
      positionStrategy: position,
      disableClose: this.dialogKind === 'alert-dialog',
      autoFocus: 'first-tabbable',
      restoreFocus: true,
    });
    if (this.dialogKind === 'alert-dialog') {
      const ref = this.ref;
      const keydown = ref.keydownEvents.subscribe((event) => {
        if (event.key !== 'Escape') return;
        event.preventDefault();
        ref.close();
      });
      ref.closed.subscribe(() => keydown.unsubscribe());
    }
    this.ref.closed.subscribe(() => { this.ref = undefined; });
  }

  ngOnDestroy(): void { this.ref?.close(); }
}

@Component({
  selector: 'ui-dialog-panel',
  standalone: true,
  imports: [CommonModule, DialogModule],
  host: { class: 'ui-dialog' },
  template: `
    <button *ngIf="drawer" type="button" class="ui-drawer-handle" aria-label="Cerrar el panel inferior"
      (pointerdown)="startDrag($event)" (pointerup)="endDrag($event)" (click)="close()">
      <span aria-hidden="true"></span>
    </button>
    <button *ngIf="closeButton" type="button" aria-label="Cerrar" title="Cerrar"
      class="ui-button absolute end-3 top-3" data-variant="ghost" data-size="icon" (click)="dialogRef.close()">
      <svg aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round"><path d="m18 6-12 12M6 6l12 12"/></svg>
    </button>
    <ng-content></ng-content>
  `,
})
export class UiDialogPanel {
  @Input() closeButton = true;
  private startY: number | null = null;
  private ignoreClick = false;
  constructor(protected readonly dialogRef: DialogRef<unknown>) {}

  protected get drawer(): boolean {
    const classes = this.dialogRef.config.panelClass;
    return Array.isArray(classes) && classes.includes('ui-drawer');
  }

  protected startDrag(event: PointerEvent): void {
    this.startY = event.clientY;
    this.ignoreClick = false;
    (event.currentTarget as HTMLElement).setPointerCapture(event.pointerId);
  }

  protected endDrag(event: PointerEvent): void {
    if (this.startY === null) return;
    const distance = event.clientY - this.startY;
    this.startY = null;
    this.ignoreClick = Math.abs(distance) > 8;
    if (distance > 48) this.dialogRef.close();
  }

  protected close(): void {
    if (!this.ignoreClick) this.dialogRef.close();
    this.ignoreClick = false;
  }
}

@Directive({
  selector: 'button[uiPopover]',
  standalone: true,
  exportAs: 'uiPopover',
  host: {
    'aria-haspopup': 'dialog',
    '[attr.aria-expanded]': 'isOpen',
    '[attr.aria-controls]': 'isOpen ? id : null',
    '(click)': 'toggle()',
    '(pointerenter)': 'enter()',
    '(pointerleave)': 'leave()',
    '(keydown.escape)': 'close(true)',
  },
})
export class UiPopover implements OnDestroy {
  @Input({ required: true }) uiPopover!: TemplateRef<unknown>;
  @Input({ required: true }) popoverLabel!: string;
  @Input() popoverMode: 'click' | 'hover' = 'click';
  readonly id = `ui-popover-${++nextPopoverId}`;
  private ref?: OverlayRef;
  private popupEvents?: Subscription;
  private openTimeout?: ReturnType<typeof setTimeout>;
  private closeTimeout?: ReturnType<typeof setTimeout>;

  constructor(private readonly overlay: Overlay, private readonly trigger: ElementRef<HTMLButtonElement>,
    private readonly view: ViewContainerRef) {}

  get isOpen(): boolean { return !!this.ref; }

  toggle(): void {
    if (this.ref) this.close(true);
    else this.open(true);
  }

  enter(): void {
    if (this.popoverMode !== 'hover') return;
    clearTimeout(this.closeTimeout);
    this.openTimeout = setTimeout(() => this.open(false), 160);
  }

  leave(): void {
    clearTimeout(this.openTimeout);
    if (this.popoverMode !== 'hover') return;
    clearTimeout(this.closeTimeout);
    this.closeTimeout = setTimeout(() => {
      if (!this.ref?.overlayElement.contains(this.trigger.nativeElement.ownerDocument.activeElement)) this.close();
    }, 220);
  }

  close(restoreFocus = false): void {
    clearTimeout(this.openTimeout);
    clearTimeout(this.closeTimeout);
    const ref = this.ref;
    this.ref = undefined;
    this.popupEvents?.unsubscribe();
    ref?.dispose();
    if (ref && restoreFocus) this.trigger.nativeElement.focus();
  }

  ngOnDestroy(): void { this.close(); }

  private open(focus: boolean): void {
    if (this.ref || !this.uiPopover || this.trigger.nativeElement.disabled) return;
    const positions: ConnectedPosition[] = [
      { originX: 'start', originY: 'bottom', overlayX: 'start', overlayY: 'top', offsetY: 6 },
      { originX: 'start', originY: 'top', overlayX: 'start', overlayY: 'bottom', offsetY: -6 },
    ];
    const ref = this.overlay.create({
      positionStrategy: this.overlay.position().flexibleConnectedTo(this.trigger).withPositions(positions)
        .withViewportMargin(12).withPush(true),
      scrollStrategy: this.overlay.scrollStrategies.reposition(),
      panelClass: 'ui-overlay-surface',
      maxWidth: 'calc(100vw - 1.5rem)',
    });
    this.ref = ref;
    ref.attach(new TemplatePortal(this.uiPopover, this.view));
    const pane = ref.overlayElement;
    pane.id = this.id;
    pane.setAttribute('role', 'dialog');
    pane.setAttribute('aria-label', this.popoverLabel);
    pane.tabIndex = -1;

    this.popupEvents = new Subscription();
    this.popupEvents.add(ref.outsidePointerEvents().subscribe((event) => {
      if (!this.trigger.nativeElement.contains(event.target as Node)) this.close();
    }));
    this.popupEvents.add(ref.keydownEvents().subscribe((event) => {
      if (event.key === 'Escape') {
        event.preventDefault();
        event.stopPropagation();
        this.close(true);
      }
    }));
    if (this.popoverMode === 'hover') {
      const cancelClose = () => clearTimeout(this.closeTimeout);
      const onLeave = () => this.leave();
      pane.addEventListener('pointerenter', cancelClose);
      pane.addEventListener('pointerleave', onLeave);
      this.popupEvents.add(() => {
        pane.removeEventListener('pointerenter', cancelClose);
        pane.removeEventListener('pointerleave', onLeave);
      });
    }
    if (focus) (pane.querySelector<HTMLElement>('[autofocus], button:not(:disabled), input:not(:disabled), a[href]') ?? pane).focus();
  }
}
