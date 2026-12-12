import { Component, OnInit, inject, signal } from '@angular/core';
import { TranslocoPipe } from '@jsverse/transloco';

import { ApiService } from '../../core/api/api.service';
import { AuditRow } from '../../core/api/models';
import { AuthService } from '../../core/auth/auth.service';
import { ToastService } from '../../core/notify/toast.service';
import { DayPipe } from '../../shared/format/format.pipes';

/** Audit trail (FD §2.16, AT16): role-scoped read-only log. */
@Component({
  selector: 'klx-audit',
  imports: [TranslocoPipe, DayPipe],
  template: `
    <div class="page-header">
      <div>
        <h1>{{ 'audit.title' | transloco }}</h1>
        <p>{{ 'audit.subtitle' | transloco }}</p>
      </div>
      <div class="row">
        @if (auth.role() === 'TRAINING' || auth.role() === 'MANAGER') {
          <button type="button" class="btn" (click)="exportCompliance()">{{ 'audit.exportCompliance' | transloco }}</button>
          <button type="button" class="btn" (click)="exportLearning()">{{ 'audit.exportLearning' | transloco }}</button>
        }
      </div>
    </div>

    <form class="filters card" role="search" (submit)="$event.preventDefault(); load()">
      <div class="field">
        <label for="au-action">{{ 'audit.action' | transloco }}</label>
        <input id="au-action" class="input" (change)="action.set($any($event.target).value)" />
      </div>
      <div class="field">
        <label for="au-entity">{{ 'audit.entityType' | transloco }}</label>
        <input id="au-entity" class="input" (change)="entityType.set($any($event.target).value)" />
      </div>
      <div class="field">
        <label for="au-limit">{{ 'audit.limit' | transloco }}</label>
        <select id="au-limit" class="select" (change)="limit.set(+$any($event.target).value)">
          <option value="50">50</option>
          <option value="200" selected>200</option>
          <option value="500">500</option>
        </select>
      </div>
      <button type="submit" class="btn btn--primary">{{ 'common.apply' | transloco }}</button>
    </form>

    <section class="card" [attr.aria-busy]="loading()">
      <p class="visually-hidden" aria-live="polite">{{ 'common.results' | transloco: { count: rows().length } }}</p>
      <div class="table-wrap">
        <table class="data data--stack">
          <caption class="visually-hidden">{{ 'audit.title' | transloco }}</caption>
          <thead><tr>
            <th scope="col">{{ 'audit.when' | transloco }}</th>
            <th scope="col">{{ 'audit.actor' | transloco }}</th>
            <th scope="col">{{ 'audit.action' | transloco }}</th>
            <th scope="col">{{ 'audit.entity' | transloco }}</th>
            <th scope="col">{{ 'audit.details' | transloco }}</th>
          </tr></thead>
          <tbody>
            @for (r of rows(); track r.id) {
              <tr>
                <td [attr.data-label]="'audit.when' | transloco">{{ r.occurredAt | day }}</td>
                <td [attr.data-label]="'audit.actor' | transloco">{{ r.actor }} <span class="muted small">({{ r.actorRole }})</span></td>
                <td [attr.data-label]="'audit.action' | transloco"><span class="tag">{{ r.action }}</span></td>
                <td [attr.data-label]="'audit.entity' | transloco">{{ r.entityType }} <span class="muted">{{ r.entityId }}</span>
                  @if (r.subjectEmployeeId) { <div class="muted small">{{ 'audit.subject' | transloco }}: #{{ r.subjectEmployeeId }}</div> }</td>
                <td [attr.data-label]="'audit.details' | transloco" class="small">{{ r.details ?? '—' }}
                  @if (r.sourceFile) { <div class="muted">{{ r.sourceFile }}:{{ r.sourceRow }}</div> }</td>
              </tr>
            } @empty {
              <tr><td colspan="5" class="empty">{{ 'common.none' | transloco }}</td></tr>
            }
          </tbody>
        </table>
      </div>
    </section>
  `,
  styles: `.filters.card { padding: var(--space-4); margin-bottom: var(--space-6); }`,
})
export class Audit implements OnInit {
  private readonly api = inject(ApiService);
  private readonly toasts = inject(ToastService);
  protected readonly auth = inject(AuthService);
  protected readonly rows = signal<AuditRow[]>([]);
  protected readonly loading = signal(false);
  protected readonly action = signal('');
  protected readonly entityType = signal('');
  protected readonly limit = signal(200);

  ngOnInit(): void { void this.load(); }

  protected async load(): Promise<void> {
    this.loading.set(true);
    try {
      this.rows.set(await this.api.get<AuditRow[]>('/audit', {
        action: this.action(), entityType: this.entityType(), limit: this.limit(),
      }));
    } catch (e) { this.toasts.error(e); } finally { this.loading.set(false); }
  }

  protected exportCompliance(): void { void this.api.download('/exports/compliance.csv', 'compliance.csv'); }
  protected exportLearning(): void { void this.api.download('/exports/learning.csv', 'learning.csv'); }
}
