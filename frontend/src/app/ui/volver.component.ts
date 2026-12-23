import { Component, Input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ArrowLeft, LucideAngularModule } from 'lucide-angular';

@Component({
  selector: 'app-volver',
  standalone: true,
  imports: [RouterLink, LucideAngularModule],
  host: { class: 'block' },
  template: `
    <a [routerLink]="destino"
      class="inline-flex min-h-9 items-center gap-2 rounded-control text-sm font-medium text-muted-foreground hover:text-foreground hover:underline focus-visible:outline-ring">
      <lucide-icon [img]="flecha" [size]="16" aria-hidden="true"></lucide-icon>
      <ng-content></ng-content>
    </a>
  `,
})
export class VolverComponent {
  @Input({ required: true }) destino!: string[] | string;
  protected readonly flecha = ArrowLeft;
}
