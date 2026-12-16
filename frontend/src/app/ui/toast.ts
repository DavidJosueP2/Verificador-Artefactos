import { CommonModule } from '@angular/common';
import { Component, Injectable, Input, OnDestroy } from '@angular/core';
import { BehaviorSubject } from 'rxjs';

export type ToastVariant = 'default' | 'success' | 'error' | 'info' | 'warning' | 'loading';
export type ToastPosition = 'top-start' | 'top-center' | 'top-end' | 'bottom-start' | 'bottom-center' | 'bottom-end';
type PauseReason = 'pointer' | 'focus';

export interface ToastOptions {
  title: string;
  description?: string;
  variant?: ToastVariant;
  duration?: number;
  action?: { label: string; run: () => void };
}

export interface ToastPromiseMessages<T> {
  loading: string;
  success: string | ((value: T) => string);
  error: string | ((error: unknown) => string);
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
    this.state.next([...this.state.value, { ...options, id }]);
    this.schedule(id, options);
    return id;
  }

  promise<T>(task: Promise<T>, messages: ToastPromiseMessages<T>): Promise<T> {
    const id = this.show({ title: messages.loading, variant: 'loading' });
    return task.then(
      (value) => {
        this.replace(id, {
          title: typeof messages.success === 'function' ? messages.success(value) : messages.success,
          variant: 'success',
        });
        return value;
      },
      (error: unknown) => {
        this.replace(id, {
          title: typeof messages.error === 'function' ? messages.error(error) : messages.error,
          variant: 'error',
        });
        throw error;
      },
    );
  }

  private replace(id: number, options: ToastOptions): void {
    if (!this.state.value.some((toast) => toast.id === id)) return;
    this.state.next(this.state.value.map((toast) => toast.id === id ? { ...options, id } : toast));
    this.schedule(id, options);
  }

  private schedule(id: number, options: ToastOptions): void {
    clearTimeout(this.timers.get(id)?.timeout);
    this.timers.delete(id);
    const duration = options.duration ?? (options.variant === 'error' || options.variant === 'loading' || options.action ? 0 : 5000);
    if (duration > 0) {
      const timer = { remaining: duration, startedAt: 0, pausedBy: new Set<PauseReason>() };
      this.timers.set(id, timer);
      this.start(id, timer);
    }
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
  selector: 'ui-toaster, ui-sonner',
  standalone: true,
  imports: [CommonModule],
  template: `
    <div class="ui-toast-viewport" [attr.data-position]="position" aria-label="Notificaciones">
      <div *ngFor="let toast of service.toasts | async; trackBy: trackId" class="ui-toast" [attr.data-variant]="toast.variant"
        (pointerenter)="service.pause(toast.id, 'pointer')" (pointerleave)="service.resume(toast.id, 'pointer')"
        (focusin)="service.pause(toast.id, 'focus')" (focusout)="onFocusOut($event, toast.id)">
        <div class="min-w-0 flex-1" [attr.role]="toast.variant === 'error' ? 'alert' : 'status'">
          <div class="flex items-center gap-2">
            <span *ngIf="toast.variant === 'loading'" class="ui-spinner" aria-hidden="true"></span>
            <strong>{{ toast.title }}</strong>
          </div>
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
  @Input() position: ToastPosition = 'bottom-end';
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
