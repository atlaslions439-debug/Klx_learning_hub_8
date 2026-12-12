import { Component, OnInit, inject, signal } from '@angular/core';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';

import { ApiService } from '../../core/api/api.service';
import { KpiView } from '../../core/api/models';
import { AuthService } from '../../core/auth/auth.service';
import { errorMessage } from '../../core/notify/toast.service';
import { DayPipe, HoursPipe, NumPipe, RatePipe } from '../../shared/format/format.pipes';
import { KpiTile } from '../../shared/ui/kpi-tile';
import { StatusBar } from '../../shared/viz/charts';
import { AssistantPanel } from '../assistant/assistant-panel';

/** Executive KPIs (FD §2.13, §3.7, AT13): Training company-wide with filters, Manager limited to the team. */
@Component({
  selector: 'klx-kpis',
  imports: [TranslocoPipe, DayPipe, HoursPipe, NumPipe, RatePipe, KpiTile, StatusBar, AssistantPanel],
  template: `
    <div class="page-header">
      <div>
        <h1>{{ 'kpi.title' | transloco }}</h1>
        <p>{{ 'kpi.subtitle' | transloco }}</p>
      </div>
    </div>

    <form class="filters card" role="search" (submit)="$event.preventDefault(); load()">
      @if (auth.role() === 'TRAINING') {
        <div class="field">
          <label for="k-bu">{{ 'profile.bu' | transloco }}</label>
          <select id="k-bu" class="select" (change)="bu.set($any($event.target).value)">
            <option value="">{{ 'common.all' | transloco }}</option>
            @for (b of bus(); track b) { <option [value]="b" [selected]="b === bu()">{{ b }}</option> }
          </select>
        </div>
        <div class="field">
          <label for="k-emp">{{ 'kpi.employeeId' | transloco }}</label>
          <input id="k-emp" class="input" inputmode="numeric" pattern="[0-9]*" (change)="employeeId.set($any($event.target).value)" />
        </div>
      }
      <div class="field">
        <label for="k-cat">{{ 'profile.category' | transloco }}</label>
        <select id="k-cat" class="select" (change)="category.set($any($event.target).value)">
          <option value="">{{ 'common.all' | transloco }}</option>
          <option value="KLx_Int">{{ 'company.internal' | transloco }}</option>
          <option value="KLx_Ext">{{ 'company.external' | transloco }}</option>
        </select>
      </div>
      <div class="field">
        <label for="k-from">{{ 'kpi.from' | transloco }}</label>
        <input id="k-from" class="input" type="date" [value]="from()" (change)="from.set($any($event.target).value)" />
      </div>
      <div class="field">
        <label for="k-to">{{ 'kpi.to' | transloco }}</label>
        <input id="k-to" class="input" type="date" [value]="to()" (change)="to.set($any($event.target).value)" />
      </div>
      <button type="submit" class="btn btn--primary">{{ 'common.apply' | transloco }}</button>
    </form>

    @if (error()) {
      <div class="alert alert--danger" role="alert"><p>{{ error() }}</p></div>
    }

    @if (view(); as v) {
      @let k = v.kpis;
      <div class="stack" [attr.aria-busy]="loading()">
        <p class="muted small">{{ 'kpi.basis' | transloco: { from: (k.intervalStart | day), to: (k.intervalEnd | day), scope: ('kpi.scope.' + v.filters.scope | transloco), ref: (v.referenceDate | day) } }}</p>
        <div class="grid-tiles">
          <klx-kpi [label]="'kpi.active' | transloco" [value]="k.activeEmployees | num" />
          <klx-kpi [label]="'kpi.requests' | transloco" [value]="k.trainingRequests | num" [detail]="('kpi.approved' | transloco) + ': ' + k.approvedRequests" />
          <klx-kpi [label]="'kpi.implementation' | transloco" [value]="k.implementationRate | rate"
                   [detail]="k.implementedTrainings + ' / ' + k.approvedRequests + ' ' + ('kpi.implementedNote' | transloco)" />
          <klx-kpi [label]="'kpi.distinctCourses' | transloco" [value]="k.distinctCourses | num" [detail]="('kpi.participations' | transloco) + ': ' + k.participations" />
          <klx-kpi [label]="'kpi.totalHours' | transloco" [value]="k.totalHours | hours" [detail]="'kpi.observedNote' | transloco" />
          <klx-kpi [label]="'kpi.averageHours' | transloco" [value]="k.averageHours | hours: ('common.na' | transloco)"
                   [detail]="'kpi.averageNote' | transloco: { count: k.activeEmployees }" />
          <klx-kpi [label]="'compliance.employeeRate' | transloco" [value]="v.compliance.employeeRate | rate"
                   [detail]="v.compliance.employeeRate.numerator + ' / ' + v.compliance.employeeRate.denominator" />
          <klx-kpi [label]="'compliance.obligationRate' | transloco" [value]="v.compliance.obligationRate | rate"
                   [detail]="v.compliance.obligationRate.numerator + ' / ' + v.compliance.obligationRate.denominator" />
        </div>

        <div class="grid-2">
          <section class="card">
            <h2>{{ 'kpi.trainingStatus' | transloco }}</h2>
            <table class="data">
              <thead><tr><th scope="col">{{ 'common.status' | transloco }}</th><th scope="col" class="num">{{ 'common.count' | transloco }}</th></tr></thead>
              <tbody>
                @for (s of ['COMPLETED', 'IN_PROGRESS', 'NOT_STARTED']; track s) {
                  <tr><td>{{ 'status.' + s | transloco }}</td><td class="num">{{ k.trainingStatus[s] ?? 0 | num }}</td></tr>
                }
              </tbody>
            </table>
            <p class="muted small">{{ 'kpi.hoursRecords' | transloco: { with: k.recordsWithHours, without: k.recordsMissingHours, undated: k.undatedRecords } }}</p>
          </section>
          <section class="card">
            <h2>{{ 'kpi.coverage' | transloco }}</h2>
            <div class="alert alert--info"><p>{{ 'kpi.coverageNote' | transloco }}</p></div>
            <table class="data">
              <thead><tr>
                <th scope="col">{{ 'profile.col.provider' | transloco }}</th>
                <th scope="col">{{ 'kpi.from' | transloco }}</th>
                <th scope="col">{{ 'kpi.to' | transloco }}</th>
                <th scope="col" class="num">{{ 'kpi.rows' | transloco }}</th>
              </tr></thead>
              <tbody>
                @for (c of k.coverage; track c.provider) {
                  <tr><td>{{ c.provider }}</td><td>{{ c.from | day }}</td><td>{{ c.to | day }}</td><td class="num">{{ c.rows | num }}</td></tr>
                }
              </tbody>
            </table>
          </section>
        </div>

        <section class="card">
          <h2>{{ 'compliance.composition' | transloco }}</h2>
          <klx-status-bar [counts]="v.compliance.employeeStatus" [caption]="'company.compositionCaption' | transloco: { total: v.compliance.activeHeadcount }" />
        </section>

        <section class="card">
          <h2>{{ 'kpi.insights' | transloco }}</h2>
          <p class="muted small">{{ 'kpi.insightsNote' | transloco }}</p>
          <klx-assistant-panel [preset]="'assistant.kpiQuestion' | transloco" [compact]="true" [pageContext]="'KPI_DASHBOARD'" />
        </section>
      </div>
    } @else if (!error()) {
      <div class="skeleton" aria-busy="true"></div>
    }
  `,
  styles: `.filters.card { padding: var(--space-4); margin-bottom: var(--space-6); }`,
})
export class KpisPage implements OnInit {
  private readonly api = inject(ApiService);
  protected readonly auth = inject(AuthService);
  private readonly transloco = inject(TranslocoService);
  protected readonly view = signal<KpiView | null>(null);
  protected readonly loading = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly bus = signal<string[]>([]);
  protected readonly bu = signal('');
  protected readonly category = signal('');
  protected readonly employeeId = signal('');
  protected readonly from = signal('');
  protected readonly to = signal('');

  async ngOnInit(): Promise<void> {
    await this.load();
    const v = this.view();
    if (v) {
      this.from.set(v.kpis.intervalStart);
      this.to.set(v.kpis.intervalEnd);
      this.bus.set(v.complianceByBu.map((b) => b.bu));
    }
  }

  protected async load(): Promise<void> {
    this.loading.set(true);
    this.error.set(null);
    try {
      this.view.set(
        await this.api.get<KpiView>('/kpis', {
          bu: this.bu(), category: this.category(), employeeId: this.employeeId(), from: this.from(), to: this.to(),
        }),
      );
    } catch (e) {
      this.error.set(errorMessage(this.transloco, e));
    } finally {
      this.loading.set(false);
    }
  }
}
