import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';

import { ApiService } from '../../core/api/api.service';
import { PersonRow, TeamView } from '../../core/api/models';
import { ToastService } from '../../core/notify/toast.service';
import { DayPipe, RatePipe } from '../../shared/format/format.pipes';
import { KpiTile } from '../../shared/ui/kpi-tile';
import { StatusBadge } from '../../shared/ui/status-badge';
import { StatusBar } from '../../shared/viz/charts';

/** Manager home (S-12): direct reports only (FD §2.7, AT07). */
@Component({
  selector: 'klx-team',
  imports: [TranslocoPipe, RouterLink, DayPipe, RatePipe, KpiTile, StatusBadge, StatusBar],
  template: `
    <div class="page-header">
      <div>
        <h1>{{ 'team.title' | transloco }}</h1>
        <p>{{ 'team.subtitle' | transloco }}</p>
      </div>
    <div class="row">
      <a class="btn" routerLink="/kpis">{{ 'team.kpis' | transloco }}</a>
      <a class="btn btn--primary" routerLink="/assistant">{{ 'nav.assistant' | transloco }}</a>
    </div>
    </div>

    @if (view(); as v) {
      <div class="stack">
        <div class="grid-tiles">
          <klx-kpi [label]="'compliance.employeeRate' | transloco" [value]="v.summary.employeeRate | rate"
                   [detail]="v.summary.employeeRate.numerator + ' / ' + v.summary.employeeRate.denominator" />
          <klx-kpi [label]="'compliance.obligationRate' | transloco" [value]="v.summary.obligationRate | rate"
                   [detail]="v.summary.obligationRate.numerator + ' / ' + v.summary.obligationRate.denominator" />
          <klx-kpi [label]="'team.active' | transloco" [value]="v.summary.activeHeadcount + ''" />
          <klx-kpi [label]="'status.AT_RISK' | transloco" [value]="(v.summary.employeeStatus['AT_RISK'] ?? 0) + ''" />
          <klx-kpi [label]="'status.NON_COMPLIANT' | transloco" [value]="(v.summary.employeeStatus['NON_COMPLIANT'] ?? 0) + ''" />
        </div>

        <section class="card">
          <h2>{{ 'compliance.composition' | transloco }}</h2>
          <klx-status-bar [counts]="v.summary.employeeStatus" [caption]="'team.compositionCaption' | transloco: { total: v.summary.activeHeadcount }" />
        </section>

        <section class="card" aria-labelledby="members-title">
          <div class="card__header">
            <h2 id="members-title">{{ 'team.members' | transloco }}</h2>
          </div>
          <div class="quick-filters" role="group" [attr.aria-label]="'team.quickFilters' | transloco">
            <button type="button" class="btn btn--small" [class.btn--primary]="!status()"
                    [attr.aria-pressed]="!status()" aria-controls="team-members-table" (click)="status.set('')">{{ 'common.all' | transloco }}</button>
            <button type="button" class="btn btn--small" [class.btn--primary]="status() === 'AT_RISK'"
                    [attr.aria-pressed]="status() === 'AT_RISK'" aria-controls="team-members-table" (click)="status.set('AT_RISK')">{{ 'status.AT_RISK' | transloco }}</button>
            <button type="button" class="btn btn--small" [class.btn--primary]="status() === 'NON_COMPLIANT'"
                    [attr.aria-pressed]="status() === 'NON_COMPLIANT'" aria-controls="team-members-table" (click)="status.set('NON_COMPLIANT')">{{ 'status.NON_COMPLIANT' | transloco }}</button>
          </div>
          <div class="filters" role="search">
            <div class="field">
              <label for="team-q">{{ 'common.search' | transloco }}</label>
              <input id="team-q" class="input" type="search" [value]="query()" (input)="query.set($any($event.target).value)" />
            </div>
            <div class="field">
              <label for="team-status">{{ 'common.status' | transloco }}</label>
              <select id="team-status" class="select" [value]="status()" (change)="status.set($any($event.target).value)">
                <option value="">{{ 'common.all' | transloco }}</option>
                @for (s of statuses; track s) { <option [value]="s">{{ 'status.' + s | transloco }}</option> }
              </select>
            </div>
          </div>
          <p class="visually-hidden" aria-live="polite">{{ 'common.results' | transloco: { count: rows().length } }}</p>
          <div class="table-wrap">
            <table id="team-members-table" class="data data--stack">
              <caption class="visually-hidden">{{ 'team.members' | transloco }}</caption>
              <thead><tr>
                <th scope="col">{{ 'common.name' | transloco }}</th>
                <th scope="col">{{ 'common.status' | transloco }}</th>
                <th scope="col" class="num">{{ 'team.atRisk' | transloco }}</th>
                <th scope="col" class="num">{{ 'team.overdue' | transloco }}</th>
                <th scope="col">{{ 'profile.nextDeadline' | transloco }}</th>
                <th scope="col"><span class="visually-hidden">{{ 'common.actions' | transloco }}</span></th>
              </tr></thead>
              <tbody>
                @for (m of rows(); track m.id) {
                  <tr>
                    <td [attr.data-label]="'common.name' | transloco"><a [routerLink]="['/people', m.id]">{{ m.name }}</a>
                      <div class="muted small">{{ m.primaryBu ?? ('common.unavailable' | transloco) }} · {{ m.category }}</div></td>
                    <td [attr.data-label]="'common.status' | transloco"><klx-status [value]="m.status" /></td>
                    <td [attr.data-label]="'team.atRisk' | transloco" class="num">{{ m.atRisk }}</td>
                    <td [attr.data-label]="'team.overdue' | transloco" class="num">{{ m.overdue }}</td>
                    <td [attr.data-label]="'profile.nextDeadline' | transloco">{{ m.nextDeadline | day }} <span class="muted small">{{ m.nextDeadlineTitle }}</span></td>
                    <td>
                      <button type="button" class="btn btn--small" (click)="remind(m)">
                        {{ 'team.remind' | transloco }}<span class="visually-hidden"> {{ m.name }}</span>
                      </button>
                    </td>
                  </tr>
                } @empty {
                  <tr><td colspan="6" class="empty">{{ 'common.noResults' | transloco }}</td></tr>
                }
              </tbody>
            </table>
          </div>
        </section>
      </div>
    } @else if (failed()) {
      <div class="alert alert--danger" role="alert"><p>{{ 'common.loadError' | transloco }}</p></div>
    } @else {
      <div class="skeleton" aria-busy="true"></div>
    }
  `,
  styles: `.quick-filters { display: flex; flex-wrap: wrap; gap: var(--space-2); margin-bottom: var(--space-4); }`,
})
export class Team implements OnInit {
  private readonly api = inject(ApiService);
  private readonly toasts = inject(ToastService);
  private readonly transloco = inject(TranslocoService);
  protected readonly statuses = ['NON_COMPLIANT', 'AT_RISK', 'UNRESOLVED', 'COMPLIANT', 'NOT_APPLICABLE'];
  protected readonly view = signal<TeamView | null>(null);
  protected readonly failed = signal(false);
  protected readonly query = signal('');
  protected readonly status = signal('');

  protected readonly rows = computed(() => {
    const q = this.query().trim().toLowerCase();
    return (this.view()?.members ?? []).filter(
      (m) => (!q || m.name.toLowerCase().includes(q)) && (!this.status() || m.status === this.status()),
    );
  });

  async ngOnInit(): Promise<void> {
    try {
      this.view.set(await this.api.get<TeamView>('/team'));
    } catch {
      this.failed.set(true);
    }
  }

  protected async remind(m: PersonRow): Promise<void> {
    try {
      const res = await this.api.post<{ pendingObligations: number }>(`/team/${m.id}/remind`);
      this.toasts.success('team.reminded', { name: m.name, count: res.pendingObligations });
    } catch (e) {
      this.toasts.error(e);
    }
  }
}
