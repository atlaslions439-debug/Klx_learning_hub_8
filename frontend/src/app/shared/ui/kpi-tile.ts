import { Component, input } from '@angular/core';

/** One headline number with its basis (numerator / denominator or a short note). */
@Component({
  selector: 'klx-kpi',
  template: `
    <div class="tile" [class.tile--ai]="tone() === 'ai'">
      <p class="label">{{ label() }}</p>
      <p class="value tabular">{{ value() }}</p>
      @if (detail()) {
        <p class="detail tabular">{{ detail() }}</p>
      }
    </div>
  `,
  styles: `
    :host { display: block; }
    .tile {
      height: 100%;
      padding: var(--space-4) var(--space-5);
      background: var(--color-surface);
      border: 1px solid var(--color-border-subtle);
      border-radius: var(--radius-lg);
      box-shadow: var(--shadow-1);
      position: relative;
      overflow: hidden;
    }
    .tile::before { content: ''; display: block; width: 28px; height: 3px; margin-bottom: var(--space-4); border-radius: var(--radius-pill); background: var(--color-primary); }
    .label { margin: 0 0 var(--space-2); font-size: var(--fs-sm); color: var(--color-text-secondary); }
    .value { margin: 0; font-size: var(--fs-2xl); font-weight: var(--fw-bold); line-height: var(--lh-tight); letter-spacing: -0.03em; }
    .detail { margin: var(--space-1) 0 0; font-size: var(--fs-sm); color: var(--color-text-secondary); }
  `,
})
export class KpiTile {
  readonly label = input.required<string>();
  readonly value = input.required<string>();
  readonly detail = input<string | null>(null);
  readonly tone = input<'default' | 'ai'>('default');
}
