import { CommonModule } from '@angular/common';
import { Component, Input } from '@angular/core';
import { UiAvatar } from '../ui/media';
import { PullRequestGithub } from './proyectos.api';

@Component({
  selector: 'app-autor-pull-request',
  standalone: true,
  imports: [CommonModule, UiAvatar],
  host: {
    class: 'inline-flex min-w-0 items-center gap-1.5 text-xs text-muted-foreground',
    '[hidden]': '!datos?.autor',
  },
  template: `
    <ng-container *ngIf="datos?.autor as autor">
      <ui-avatar [label]="autor" [src]="datos?.avatar || undefined" class="!size-5" aria-hidden="true"></ui-avatar>
      <span class="min-w-0 break-all" [title]="'Autor del pull request: @' + autor">@{{ autor }}</span>
    </ng-container>
  `,
})
export class AutorPullRequestComponent {
  @Input() datos?: PullRequestGithub;
}
