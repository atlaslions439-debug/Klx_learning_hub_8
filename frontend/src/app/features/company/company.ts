import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';

import { ApiService } from '../../core/api/api.service';
import { CompanyView, Rate } from '../../core/api/models';
import { DayPipe, RatePipe } from '../../shared/format/format.pipes';
import { KpiTile } from '../../shared/ui/kpi-tile';
import { StatusBadge } from '../../shared/ui/status-badge';
import { BarItem, BarList, StatusBar } from '../../shared/viz/charts';

/** Training home (S-13): company compliance with BU / category / status filters (FD §2.6, §2.7, AT06, AT07). */
@Component({
  selector: 'klx-company',
  imports: [TranslocoPipe, RouterLink, DayPipe, RatePipe, KpiTile, StatusBadge, StatusBar, BarList],
  template: `
    <div class="page-header">
      <div>
        <h1>{{ 'company.title' | transloco }}</h1>
        <p>{{ 'company.subtitle' | transloco }}</p>
      </div>
      <div class="row">
        <button type="button" class="btn" (click)="exportCsv()">{{ 'audit.exportCompliance' | transloco }}</button>
        <a class="btn btn--primary" routerLink="/kpis">{{ 'nav.kpis' | transloco }}</a>
      </div>
    </div>

    <div class="filters card" role="search">
      <div class="field">
        <label for="f-bu">{{ 'profile.bu' | transloco }}</label>
        <select id="f-bu" class="select" (change)="bu.set($any($event.target).value); load()">
          <option value="">{{ 'common.all' | transloco }}</option>
          @for (b of view()?.businessUnits ?? []; track b) { <option [value]="b" [selected]="b === bu()">{{ b }}</option> }
        </select>
      </div>
      <div class="field">
        <label for="f-cat">{{ 'profile.category' | transloco }}</label>
        <select id="f-cat" class="select" (change)="category.set($any($event.target).value); load()">
          <option value="">{{ 'common.all' | transloco }}</option>
          <option value="KLx_Int">{{ 'company.internal' | transloco }} (KLx_Int)</option>
          <option value="KLx_Ext">{{ 'company.external' | transloco }} (KLx_Ext)</option>
        </select>
      </div>
      <div class="field">
        <label for="f-status">{{ 'common.status' | transloco }}</label>
        <select id="f-status" class="select" (change)="status.set($any($event.target).value); page.set(0); load()">
          <option value="">{{ 'common.all' | transloco }}</option>
          @for (s of statuses; track s) { <option [value]="s">{{ 'status.' + s | transloco }}</option> }
        </select>
      </div>
      <div class="field">
        <label for="f-q">{{ 'common.search' | transloco }}</label>
        <input id="f-q" class="input" type="search" (change)="q.set($any($event.target).value); page.set(0); load()" />
      </div>
    </div>

    @if (view(); as v) {
      <div class="stack" [attr.aria-busy]="loading()">
        <div class="grid-tiles">
          <klx-kpi [label]="'compliance.employeeRate' | transloco" [value]="v.summary.employeeRate | rate"
                   [detail]="v.summary.employeeRate.numerator + ' / ' + v.summary.employeeRate.denominator + ' ' + ('compliance.concerned' | transloco)" />
          <klx-kpi [label]="'compliance.obligationRate' | transloco" [value]="v.summary.obligationRate | rate"
                   [detail]="v.summary.obligationRate.numerator + ' / ' + v.summary.obligationRate.denominator" />
          <klx-kpi [label]="'company.active' | transloco" [value]="v.summary.activeHeadcount + ''" />
          <klx-kpi [label]="'status.UNRESOLVED' | transloco" [value]="(v.summary.employeeStatus['UNRESOLVED'] ?? 0) + ''"
                   [detail]="'company.unresolvedNote' | transloco" />
        </div>

        <div class="grid-2">
          <section class="card">
            <h2>{{ 'compliance.composition' | transloco }}</h2>
            <klx-status-bar [counts]="v.summary.employeeStatus" [caption]="'company.compositionCaption' | transloco: { total: v.summary.activeHeadcount }" />
          </section>
          <section class="card">
            <h2>{{ 'company.byBu' | transloco }}</h2>
            <klx-bar-list [items]="buItems()" [caption]="'company.byBuCaption' | transloco"
                          [labelHeader]="'profile.bu' | transloco" [valueHeader]="'compliance.employeeRate' | transloco" />
          </section>
        </div>

        <section class="card">
          <h2>{{ 'company.byTraining' | transloco }}</h2>
          <p class="muted small">{{ 'company.trainingRateNote' | transloco }}</p>
          <div class="table-wrap">
            <table class="data">
              <thead><tr>
                <th scope="col">{{ 'catalogue.course' | transloco }}</th>
                <th scope="col" class="num">{{ 'compliance.trainingRate' | transloco }}</th>
                <th scope="col" class="num">{{ 'company.compliantOfConcerned' | transloco }}</th>
              </tr></thead>
              <tbody>
                @for (t of v.byTraining.slice(0, trainingLimit()); track t.courseId) {
                  <tr><td>{{ t.courseId }}</td><td class="num">{{ t.rate | rate }}</td><td class="num">{{ t.rate.numerator }} / {{ t.rate.denominator }}</td></tr>
                }
              </tbody>
            </table>
          </div>
          @if (v.byTraining.length > trainingLimit()) {
            <button type="button" class="btn btn--small" (click)="trainingLimit.set(v.byTraining.length)">{{ 'common.showAll' | transloco }}</button>
          }
        </section>

        <section class="card" aria-labelledby="people-title">
          <h2 id="people-title">{{ 'company.people' | transloco }}</h2>
          <div class="table-wrap">
            <table class="data data--stack">
              <thead><tr>
                <th scope="col">{{ 'common.name' | transloco }}</th>
                <th scope="col">{{ 'profile.bu' | transloco }}</th>
                <th scope="col">{{ 'common.status' | transloco }}</th>
                <th scope="col" class="num">{{ 'team.atRisk' | transloco }}</th>
                <th scope="col" class="num">{{ 'team.overdue' | transloco }}</th>
                <th scope="col">{{ 'profile.nextDeadline' | transloco }}</th>
              </tr></thead>
              <tbody>
                @for (m of v.people; track m.id) {
                  <tr>
                    <td [attr.data-label]="'common.name' | transloco"><a [routerLink]="['/people', m.id]">{{ m.name }}</a></td>
                    <td [attr.data-label]="'profile.bu' | transloco">{{ m.buBucket }} <span class="muted small">{{ m.category }}</span></td>
                    <td [attr.data-label]="'common.status' | transloco"><klx-status [value]="m.status" /></td>
                    <td [attr.data-label]="'team.atRisk' | transloco" class="num">{{ m.atRisk }}</td>
                    <td [attr.data-label]="'team.overdue' | transloco" class="num">{{ m.overdue }}</td>
                    <td [attr.data-label]="'profile.nextDeadline' | transloco">{{ m.nextDeadline | day }}</td>
                  </tr>
                } @empty {
                  <tr><td colspan="6" class="empty">{{ 'common.noResults' | transloco }}</td></tr>
                }
              </tbody>
            </table>
          </div>
          <div class="pager">
            <span aria-live="polite">{{ 'common.range' | transloco: { from: v.totalPeople ? v.page * v.size + 1 : 0, to: v.page * v.size + v.people.length, total: v.totalPeople } }}</span>
            <button type="button" class="btn btn--small" [disabled]="v.page === 0" (click)="go(-1)">{{ 'common.previous' | transloco }}</button>
            <button type="button" class="btn btn--small" [disabled]="(v.page + 1) * v.size >= v.totalPeople" (click)="go(1)">{{ 'common.next' | transloco }}</button>
          </div>
        </section>
      </div>
    } @else if (failed()) {
      <div class="alert alert--danger" role="alert"><p>{{ 'common.loadError' | transloco }}</p></div>
    } @else {
      <div class="skeleton" aria-busy="true"></div>
    }
  `,
  styles: `.filters.card { padding: var(--space-4); margin-bottom: var(--space-6); }`,
})
export class Company implements OnInit {
  private readonly api = inject(ApiService);
  private readonly transloco = inject(TranslocoService);
  protected readonly statuses = ['NON_COMPLIANT', 'AT_RISK', 'UNRESOLVED', 'COMPLIANT', 'NOT_APPLICABLE'];
  protected readonly view = signal<CompanyView | null>(null);
  protected readonly loading = signal(false);
  protected readonly failed = signal(false);
  protected readonly bu = signal('');
  protected readonly category = signal('');
  protected readonly status = signal('');
  protected readonly q = signal('');
  protected readonly page = signal(0);
  protected readonly trainingLimit = signal(15);

  protected readonly buItems = computed<BarItem[]>(() =>
    (this.view()?.byBu ?? []).map((b) => ({
      label: b.bu,
      value: pct(b.summary.employeeRate),
      display: pct(b.summary.employeeRate) === null ? this.transloco.translate('common.na') : `${pct(b.summary.employeeRate)!.toFixed(2)} %`,
      detail: `(${b.summary.employeeRate.numerator}/${b.summary.employeeRate.denominator})`,
    })),
  );

  ngOnInit(): void {
    void this.load();
  }

  protected async load(): Promise<void> {
    this.loading.set(true);
    try {
      this.view.set(
        await this.api.get<CompanyView>('/company', {
          bu: this.bu(), category: this.category(), status: this.status(), q: this.q(), page: this.page(), size: 25,
        }),
      );
      this.failed.set(false);
    } catch {
      this.failed.set(true);
    } finally {
      this.loading.set(false);
    }
  }

  protected go(delta: number): void {
    this.page.update((p) => Math.max(0, p + delta));
    void this.load();
  }

  protected exportCsv(): void {
    void this.api.download('/exports/compliance.csv', 'compliance.csv');
  }
}

/** Display-only conversion of a server rate for bar length; N/A stays null. */
function pct(r: Rate): number | null {
  return r.denominator === 0 ? null : (r.numerator * 100) / r.denominator;
}
