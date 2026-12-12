import { Component, computed, input, signal } from '@angular/core';
import { TranslocoPipe } from '@jsverse/transloco';

import { NumPipe } from '../format/format.pipes';

export interface StatusCounts {
  COMPLIANT?: number;
  AT_RISK?: number;
  NON_COMPLIANT?: number;
  UNRESOLVED?: number;
}

const STATUS_ORDER = ['COMPLIANT', 'AT_RISK', 'NON_COMPLIANT', 'UNRESOLVED'] as const;

/**
 * Status composition as one horizontal 100 % stacked bar (DESIGN_SYSTEM.md §10):
 * fixed segment order, 2-px gaps, legend with counts, and a table view alternative.
 */
@Component({
  selector: 'klx-status-bar',
  imports: [TranslocoPipe, NumPipe],
  template: `
    <figure class="figure">
      <figcaption class="caption">{{ caption() }}</figcaption>
      @if (total() > 0) {
        @if (!table()) {
          <svg class="bar" viewBox="0 0 1000 20" preserveAspectRatio="none" role="img" [attr.aria-label]="caption()">
            @for (seg of segments(); track seg.key) {
              @if (seg.width > 0) {
                <rect [attr.x]="seg.x" y="0" [attr.width]="seg.width" height="20" rx="4" [attr.class]="'seg seg--' + seg.key">
                  <title>{{ 'status.' + seg.key | transloco }}: {{ seg.value | num }} ({{ seg.share | num: 2 }} %)</title>
                </rect>
              }
            }
          </svg>
          <ul class="legend">
            @for (seg of segments(); track seg.key) {
              <li><span class="swatch" [attr.class]="'swatch seg--' + seg.key" aria-hidden="true"></span>
                {{ 'status.' + seg.key | transloco }} <strong class="tabular">{{ seg.value | num }}</strong></li>
            }
          </ul>
        } @else {
          <table class="data">
            <caption class="visually-hidden">{{ caption() }}</caption>
            <thead><tr><th scope="col">{{ 'common.status' | transloco }}</th><th scope="col" class="num">{{ 'common.count' | transloco }}</th><th scope="col" class="num">%</th></tr></thead>
            <tbody>
              @for (seg of segments(); track seg.key) {
                <tr><td>{{ 'status.' + seg.key | transloco }}</td><td class="num">{{ seg.value | num }}</td><td class="num">{{ seg.share | num: 2 }}</td></tr>
              }
            </tbody>
          </table>
        }
        <button type="button" class="btn btn--tertiary btn--small" (click)="table.set(!table())" [attr.aria-pressed]="table()">
          {{ (table() ? 'common.chartView' : 'common.tableView') | transloco }}
        </button>
      } @else {
        <p class="muted">{{ 'common.noData' | transloco }}</p>
      }
    </figure>
  `,
  styles: `
    .figure { margin: 0; }
    .caption { margin-bottom: var(--space-2); font-size: var(--fs-sm); color: var(--color-text-secondary); }
    .bar { width: 100%; height: 20px; display: block; }
    .seg--COMPLIANT { fill: var(--color-success-fill); background: var(--color-success-fill); }
    .seg--AT_RISK { fill: var(--color-warning-fill); background: var(--color-warning-fill); }
    .seg--NON_COMPLIANT { fill: var(--color-danger-fill); background: var(--color-danger-fill); }
    .seg--UNRESOLVED { fill: var(--color-unresolved-fill); background: var(--color-unresolved-fill); }
    .legend { display: flex; flex-wrap: wrap; gap: var(--space-2) var(--space-5); margin: var(--space-3) 0; padding: 0; list-style: none; font-size: var(--fs-sm); }
    .legend li { display: inline-flex; align-items: center; gap: var(--space-2); }
    .swatch { width: 12px; height: 12px; border-radius: 3px; display: inline-block; }
    @media (forced-colors: active) { rect { stroke: CanvasText; } .swatch { border: 1px solid CanvasText; } }
  `,
})
export class StatusBar {
  readonly counts = input.required<StatusCounts>();
  readonly caption = input.required<string>();
  protected readonly table = signal(false);

  protected readonly total = computed(() => STATUS_ORDER.reduce((sum, k) => sum + (this.counts()[k] ?? 0), 0));
  protected readonly segments = computed(() => {
    const total = this.total();
    const gap = 2;
    let x = 0;
    return STATUS_ORDER.map((key) => {
      const value = this.counts()[key] ?? 0;
      const raw = total ? (value / total) * 1000 : 0;
      const width = value > 0 ? Math.max(raw - gap, 2) : 0;
      const seg = { key, value, share: total ? (value * 100) / total : 0, x, width };
      x += value > 0 ? raw : 0;
      return seg;
    });
  });
}

export interface BarItem {
  label: string;
  value: number | null;
  display: string;
  detail?: string;
}

/** Horizontal bars sorted by value, single series (DESIGN_SYSTEM.md §10); values shown as text. */
@Component({
  selector: 'klx-bar-list',
  imports: [TranslocoPipe],
  template: `
    <figure class="figure">
      <figcaption class="caption">{{ caption() }}</figcaption>
      @if (!table()) {
        <ul class="bars" role="list">
          @for (item of sorted(); track item.label) {
            <li class="row">
              <span class="name">{{ item.label }}</span>
              <span class="track" aria-hidden="true">
                @if (item.value !== null) {
                  <span class="fill" [style.width.%]="(item.value / max()) * 100"></span>
                }
              </span>
              <span class="val tabular">{{ item.display }}@if (item.detail) {<span class="sub"> {{ item.detail }}</span>}</span>
            </li>
          }
        </ul>
      } @else {
        <table class="data">
          <caption class="visually-hidden">{{ caption() }}</caption>
          <thead><tr><th scope="col">{{ labelHeader() }}</th><th scope="col" class="num">{{ valueHeader() }}</th></tr></thead>
          <tbody>
            @for (item of sorted(); track item.label) {
              <tr><td>{{ item.label }}</td><td class="num">{{ item.display }} {{ item.detail ?? '' }}</td></tr>
            }
          </tbody>
        </table>
      }
      <button type="button" class="btn btn--tertiary btn--small" (click)="table.set(!table())" [attr.aria-pressed]="table()">
        {{ (table() ? 'common.chartView' : 'common.tableView') | transloco }}
      </button>
    </figure>
  `,
  styles: `
    .figure { margin: 0; }
    .caption { margin-bottom: var(--space-3); font-size: var(--fs-sm); color: var(--color-text-secondary); }
    .bars { margin: 0 0 var(--space-3); padding: 0; list-style: none; display: grid; gap: var(--space-2); }
    .row { display: grid; grid-template-columns: minmax(120px, 200px) 1fr minmax(120px, auto); align-items: center; gap: var(--space-3); font-size: var(--fs-sm); }
    .name { overflow-wrap: anywhere; }
    .track { height: 18px; background: var(--chart-grid); border-radius: 4px; overflow: hidden; }
    .fill { display: block; height: 100%; background: var(--series-1); border-radius: 0 4px 4px 0; min-width: 2px; }
    .val { text-align: right; }
    .sub { color: var(--color-text-secondary); }
    @media (forced-colors: active) { .fill { background: CanvasText; } }
    @media (max-width: 600px) { .row { grid-template-columns: 1fr auto; } .track { grid-column: 1 / -1; order: 3; } }
  `,
})
export class BarList {
  readonly items = input.required<BarItem[]>();
  readonly caption = input.required<string>();
  readonly labelHeader = input('');
  readonly valueHeader = input('');
  protected readonly table = signal(false);
  protected readonly sorted = computed(() =>
    [...this.items()].sort((a, b) => (a.value ?? -1) - (b.value ?? -1)),
  );
  protected readonly max = computed(() => Math.max(1, ...this.items().map((i) => i.value ?? 0)));
}

/** Progress bar with an explicit "3 of 5" text; N/A when there is no denominator. */
@Component({
  selector: 'klx-progress',
  template: `
    <div class="progress">
      <span class="track" role="progressbar" [attr.aria-valuenow]="percent()" aria-valuemin="0" aria-valuemax="100"
            [attr.aria-label]="label()" [attr.aria-valuetext]="text()">
        <span class="fill" [style.width.%]="percent() ?? 0"></span>
      </span>
      <span class="text tabular">{{ text() }}</span>
    </div>
  `,
  styles: `
    .progress { display: flex; align-items: center; gap: var(--space-3); }
    .track { flex: 1; height: 10px; background: var(--chart-grid); border-radius: var(--radius-pill); overflow: hidden; min-width: 80px; }
    .fill { display: block; height: 100%; background: var(--series-1); }
    .text { font-size: var(--fs-sm); white-space: nowrap; }
    @media (forced-colors: active) { .track { border: 1px solid CanvasText; } .fill { background: Highlight; } }
  `,
})
export class ProgressBar {
  readonly percent = input<number | null>(null);
  readonly text = input.required<string>();
  readonly label = input.required<string>();
}
