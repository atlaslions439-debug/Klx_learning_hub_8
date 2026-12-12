import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';

@Component({
  selector: 'klx-forbidden',
  imports: [TranslocoPipe, RouterLink],
  template: `
    <div class="page-header" style="text-align:center; padding-top: var(--space-8)">
      <h1>403</h1>
      <p>{{ 'errors.forbidden' | transloco }}</p>
      <a routerLink="/" class="btn btn--primary">{{ 'errors.goHome' | transloco }}</a>
    </div>
  `,
})
export class Forbidden {}
