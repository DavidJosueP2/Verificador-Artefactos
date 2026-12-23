import { Directive, ElementRef, HostListener, Input } from '@angular/core';

export type ButtonVariant = 'default' | 'secondary' | 'outline' | 'ghost' | 'destructive' | 'link';
export type ButtonSize = 'sm' | 'default' | 'lg' | 'icon';

@Directive({
  selector: 'button[uiButton], a[uiButton]',
  standalone: true,
  host: {
    class: 'ui-button',
    '[attr.data-variant]': 'variant',
    '[attr.data-size]': 'size',
  },
})
export class UiButton {
  @Input() variant: ButtonVariant = 'default';
  @Input() size: ButtonSize = 'default';

  constructor(private readonly host: ElementRef<HTMLElement>) {}

  @HostListener('click', ['$event'])
  protected preventDisabledNavigation(event: Event): void {
    if (this.host.nativeElement.getAttribute('aria-disabled') !== 'true') return;
    event.preventDefault();
    event.stopImmediatePropagation();
  }
}

@Directive({
  selector: '[uiBadge]',
  standalone: true,
  host: { class: 'ui-badge', '[attr.data-variant]': 'variant' },
})
export class UiBadge {
  @Input() variant: BadgeVariant = 'default';
}

export type BadgeVariant = 'default' | 'secondary' | 'outline' | 'destructive' | 'success' | 'warning' | 'info';

@Directive({
  selector: 'input[uiInput], textarea[uiTextarea], select[uiNativeSelect]',
  standalone: true,
  host: { class: 'ui-input' },
})
export class UiInput {}

@Directive({
  selector: 'input[type=checkbox][uiSwitch]',
  standalone: true,
  host: { class: 'ui-switch', role: 'switch' },
})
export class UiSwitch {}
