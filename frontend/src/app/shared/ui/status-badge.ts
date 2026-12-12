import { Component, computed, input } from '@angular/core';
import { TranslocoPipe } from '@jsverse/transloco';

const KIND: Record<string, string> = {
  COMPLIANT: 'success',
  APPROVED: 'success',
  VALIDATED: 'success',
  COMPLETED: 'success',
  Active: 'success',
  AT_RISK: 'warning',
  PENDING: 'warning',
  IN_PROGRESS: 'warning',
  NON_COMPLIANT: 'danger',
  REJECTED: 'danger',
  NOT_COMPLETED: 'danger',
  Inactive: 'danger',
  UNRESOLVED: 'unresolved',
};

const ICON: Record<string, string> = {
  success: 'M5 12.5l4.5 4.5L19 7.5',
  warning: 'M12 7v6M12 16.5v.5',
  danger: 'M7 7l10 10M17 7L7 17',
  unresolved: 'M9.5 9a2.5 2.5 0 1 1 3.5 2.3c-.7.3-1 .8-1 1.5v.7M12 16.5v.5',
  neutral: 'M7 12h10',
};

/** Status pill: soft fill + strong text + icon, so state is never conveyed by colour alone (WCAG 1.4.1). */
@Component({
  selector: 'klx-status',
  imports: [TranslocoPipe],
  template: `
    <span class="badge" [class]="'badge badge--' + kind()">
      <svg viewBox="0 0 24 24" width="14" height="14" aria-hidden="true" focusable="false">
        <path [attr.d]="icon()" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" />
      </svg>
      {{ 'status.' + value() | transloco }}
    </span>
  `,
  styles: `
    .badge {
      display: inline-flex;
      align-items: center;
      gap: var(--space-1);
      padding: 2px var(--space-2);
      border-radius: var(--radius-pill);
      font-size: var(--fs-sm);
      font-weight: var(--fw-medium);
      white-space: nowrap;
      border: 1px solid transparent;
    }
    .badge--success { background: var(--color-success-soft); color: var(--color-success); }
    .badge--warning { background: var(--color-warning-soft); color: var(--color-warning); }
    .badge--danger { background: var(--color-danger-soft); color: var(--color-danger); }
    .badge--unresolved { background: var(--color-unresolved-soft); color: var(--color-unresolved); }
    .badge--neutral { background: var(--color-neutral-soft); color: var(--color-neutral); }
    @media (forced-colors: active) { .badge { border-color: CanvasText; } }
  `,
})
export class StatusBadge {
  readonly value = input.required<string>();
  protected readonly kind = computed(() => KIND[this.value()] ?? 'neutral');
  protected readonly icon = computed(() => ICON[this.kind()]);
}
