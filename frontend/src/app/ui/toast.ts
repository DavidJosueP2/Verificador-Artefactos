import { CommonModule } from '@angular/common';
import { Component, Injectable, OnDestroy } from '@angular/core';
import { BehaviorSubject } from 'rxjs';

type ToastVariant = 'default' | 'success' | 'error';
type PauseReason = 'pointer' | 'focus';

export interface ToastOptions {
  title: string;
  description?: string;
  variant?: ToastVariant;
  duration?: number;
  action?: { label: string; run: () => void };
}

interface Toast extends ToastOptions { id: number; }
interface ToastTimer {
  remaining: number;
  startedAt: number;
  pausedBy: Set<PauseReason>;
  timeout?: ReturnType<typeof setTimeout>;
}

@Injectable({ providedIn: 'root' })
export class UiToastService implements OnDestroy {
  private readonly state = new BehaviorSubject<readonly Toast[]>([]);
  readonly toasts = this.state.asObservable();
  private readonly timers = new Map<number, ToastTimer>();
  private nextId = 0;

  show(options: ToastOptions): number {
    const id = ++this.nextId;
    const duration = options.duration ?? (options.variant === 'error' || options.action ? 0 : 5000);
    this.state.next([...this.state.value, { ...options, id }]);
    if (duration > 0) {
      const timer = { remaining: duration, startedAt: 0, pausedBy: new Set<PauseReason>() };
      this.timers.set(id, timer);
      this.start(id, timer);
    }
    return id;
  }

  dismiss(id: number): void {
    clearTimeout(this.timers.get(id)?.timeout);
    this.timers.delete(id);
    this.state.next(this.state.value.filter((toast) => toast.id !== id));
  }

  pause(id: number, reason: PauseReason): void {
    const timer = this.timers.get(id);
    if (!timer) return;
    if (!timer.pausedBy.size) {
      clearTimeout(timer.timeout);
      timer.remaining = Math.max(0, timer.remaining - (Date.now() - timer.startedAt));
    }
    timer.pausedBy.add(reason);
  }

  resume(id: number, reason: PauseReason): void {
    const timer = this.timers.get(id);
    if (timer?.pausedBy.delete(reason) && !timer.pausedBy.size) this.start(id, timer);
  }

  ngOnDestroy(): void {
    this.timers.forEach((timer) => clearTimeout(timer.timeout));
    this.timers.clear();
    this.state.complete();
  }

  private start(id: number, timer: ToastTimer): void {
    timer.startedAt = Date.now();
    timer.timeout = setTimeout(() => this.dismiss(id), timer.remaining);
  }
}

@Component({
  selector: 'ui-toaster',
  standalone: true,
  imports: [CommonModule],
  template: `
    <div class="ui-toast-viewport" aria-label="Notificaciones">
      <div *ngFor="let toast of service.toasts | async; trackBy: trackId" class="ui-toast"
        (pointerenter)="service.pause(toast.id, 'pointer')" (pointerleave)="service.resume(toast.id, 'pointer')"
        (focusin)="service.pause(toast.id, 'focus')" (focusout)="onFocusOut($event, toast.id)">
        <div class="min-w-0 flex-1" [attr.role]="toast.variant === 'error' ? 'alert' : 'status'">
          <strong>{{ toast.title }}</strong>
          <p *ngIf="toast.description" class="text-muted-foreground">{{ toast.description }}</p>
        </div>
        <button *ngIf="toast.action as action" type="button" class="ui-button" data-size="sm" data-variant="secondary"
          (click)="runAction(toast)">{{ action.label }}</button>
        <button type="button" class="ui-button" data-size="sm" data-variant="ghost"
          aria-label="Descartar notificación" (click)="service.dismiss(toast.id)">Cerrar</button>
      </div>
    </div>
  `,
})
export class UiToaster {
  constructor(protected readonly service: UiToastService) {}
  protected trackId(_: number, toast: Toast): number { return toast.id; }

  protected runAction(toast: Toast): void {
    this.service.dismiss(toast.id);
    toast.action?.run();
  }

  protected onFocusOut(event: FocusEvent, id: number): void {
    if (!(event.currentTarget as HTMLElement).contains(event.relatedTarget as Node | null)) this.service.resume(id, 'focus');
  }
}
