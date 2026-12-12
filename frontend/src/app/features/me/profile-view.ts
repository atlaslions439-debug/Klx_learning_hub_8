import { Component, computed, input, output, signal } from '@angular/core';
import { TranslocoPipe } from '@jsverse/transloco';

import { Profile } from '../../core/api/models';
import { DayPipe, EurPipe, HoursPipe, NumPipe } from '../../shared/format/format.pipes';
import { KpiTile } from '../../shared/ui/kpi-tile';
import { StatusBadge } from '../../shared/ui/status-badge';
import { ProgressBar } from '../../shared/viz/charts';

type Tab = 'obligations' | 'recommendations' | 'certifications' | 'platforms' | 'paths' | 'requests' | 'history';

/** Individual learning profile (FD §2.7, AT07, AT11, AT17): identical data for the person, manager and Training. */
@Component({
  selector: 'klx-profile-view',
  imports: [TranslocoPipe, DayPipe, HoursPipe, NumPipe, EurPipe, StatusBadge, KpiTile, ProgressBar],
  template: `
    @let p = profile();
    <section class="card status-card" aria-labelledby="status-title">
      <div class="card__header">
        <h2 id="status-title">{{ 'profile.statusTitle' | transloco }}</h2>
        <klx-status [value]="p.status" />
      </div>
      <dl class="meta">
        <dt>{{ 'profile.bu' | transloco }}</dt><dd>{{ p.person.primaryBu ?? ('common.unavailable' | transloco) }}</dd>
        <dt>{{ 'profile.category' | transloco }}</dt><dd>{{ p.person.category }}</dd>
        <dt>{{ 'profile.jobTitle' | transloco }}</dt><dd>{{ p.person.jobTitle ?? '—' }}</dd>
        <dt>{{ 'profile.manager' | transloco }}</dt><dd>{{ p.person.managerName ?? '—' }}</dd>
        <dt>{{ 'profile.targetGroup' | transloco }}</dt><dd>{{ p.targetGroup ?? ('common.unavailable' | transloco) }}</dd>
      </dl>
      @if (p.status === 'UNRESOLVED') {
        <div class="alert alert--warning top-gap"><p>{{ 'profile.unresolved' | transloco }} ({{ p.eligibilityDiagnostic }})</p></div>
      }
      @if (p.status === 'NOT_APPLICABLE') {
        <div class="alert alert--info top-gap"><p>{{ 'profile.notApplicable' | transloco }}</p></div>
      }
      <div class="grid-tiles top-gap">
        <klx-kpi [label]="'status.COMPLIANT' | transloco" [value]="(counts()['COMPLIANT'] ?? 0) + ''" />
        <klx-kpi [label]="'status.AT_RISK' | transloco" [value]="(counts()['AT_RISK'] ?? 0) + ''" />
        <klx-kpi [label]="'status.NON_COMPLIANT' | transloco" [value]="(counts()['NON_COMPLIANT'] ?? 0) + ''" />
        <klx-kpi [label]="'profile.nextDeadline' | transloco"
                 [value]="next() ? (next()!.targetDate | day) : ('common.none' | transloco)"
                 [detail]="next() ? next()!.title + ' · ' + ('profile.daysLeft' | transloco: { days: next()!.daysToTarget }) : null" />
      </div>
    </section>

    <div class="tabs" role="tablist" [attr.aria-label]="'profile.sections' | transloco">
      @for (t of tabs; track t) {
        <button type="button" role="tab" [id]="'tab-' + t" [attr.aria-selected]="tab() === t" [attr.aria-controls]="'panel-' + t"
                [attr.tabindex]="tab() === t ? 0 : -1" (click)="tab.set(t)" (keydown)="onTabKey($event)">
          {{ 'profile.tab.' + t | transloco }}
        </button>
      }
    </div>

    <section class="card" role="tabpanel" [id]="'panel-' + tab()" [attr.aria-labelledby]="'tab-' + tab()">
      @switch (tab()) {
        @case ('obligations') {
          @if (p.obligations.length === 0) {
            <p class="empty">{{ 'profile.noObligations' | transloco }}</p>
          } @else {
            <div class="table-wrap">
              <table class="data data--stack">
                <caption>{{ 'profile.obligationsCaption' | transloco }}</caption>
                <thead><tr>
                  <th scope="col">{{ 'profile.col.item' | transloco }}</th>
                  <th scope="col">{{ 'profile.col.source' | transloco }}</th>
                  <th scope="col">{{ 'profile.col.target' | transloco }}</th>
                  <th scope="col">{{ 'profile.col.state' | transloco }}</th>
                  <th scope="col">{{ 'profile.col.training' | transloco }}</th>
                  <th scope="col">{{ 'profile.col.evidence' | transloco }}</th>
                </tr></thead>
                <tbody>
                  @for (o of p.obligations; track o.key) {
                    <tr>
                      <td [attr.data-label]="'profile.col.item' | transloco">
                        {{ o.title ?? (o.courseId ?? o.certificationId) }} <span class="muted">({{ o.courseId ?? o.certificationId }})</span>
                        @if (o.kind === 'CERTIFICATION') { <span class="tag">{{ 'profile.certification' | transloco }}</span> }
                        @if (!o.courseActive) { <span class="tag">{{ 'catalogue.inactive' | transloco }}</span> }
                      </td>
                      <td [attr.data-label]="'profile.col.source' | transloco">{{ o.sources.join(', ') }}</td>
                      <td [attr.data-label]="'profile.col.target' | transloco" class="nowrap">
                        {{ o.targetDate | day }}
                        <span class="muted small">· {{ 'profile.window' | transloco: { days: o.windowDays } }}</span>
                      </td>
                      <td [attr.data-label]="'profile.col.state' | transloco"><klx-status [value]="o.state" /></td>
                      <td [attr.data-label]="'profile.col.training' | transloco">
                        <klx-status [value]="o.trainingStatus" />
                        @if (o.completionDate) { <span class="muted small"> {{ o.completionDate | day }}</span> }
                      </td>
                      <td [attr.data-label]="'profile.col.evidence' | transloco" class="small">
                        @for (e of o.evidence; track e.activityId) {
                          <div>{{ e.provider }} · {{ e.sourceFile }}:{{ e.sourceRow }}</div>
                        } @empty { — }
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          }
        }
        @case ('recommendations') {
          <div class="card__header">
            <h2>{{ 'profile.recommendations' | transloco }}</h2>
            @if (self() && openRecommendations() > 0) {
              <button type="button" class="btn btn--primary btn--small" (click)="acceptAll.emit()">{{ 'profile.acceptAll' | transloco }}</button>
            }
          </div>
          <p class="muted small">{{ 'profile.recommendationsNote' | transloco }}</p>
          @for (group of [p.recommendations, p.enrolments]; track $index) {
            @if ($index === 1) { <h3 class="top-gap">{{ 'profile.enrolments' | transloco }}</h3> }
            @if (group.length === 0) {
              <p class="empty">{{ 'common.none' | transloco }}</p>
            } @else {
              <table class="data data--stack">
                <thead><tr>
                  <th scope="col">{{ 'profile.col.item' | transloco }}</th>
                  <th scope="col">{{ 'profile.col.assigned' | transloco }}</th>
                  <th scope="col">{{ 'profile.col.status' | transloco }}</th>
                  <th scope="col"><span class="visually-hidden">{{ 'common.actions' | transloco }}</span></th>
                </tr></thead>
                <tbody>
                  @for (a of group; track a.id) {
                    <tr>
                      <td [attr.data-label]="'profile.col.item' | transloco">{{ a.title ?? a.courseId }} <span class="muted">({{ a.courseId }})</span></td>
                      <td [attr.data-label]="'profile.col.assigned' | transloco">{{ a.assignedDate | day }} · {{ a.assignedBy }}</td>
                      <td [attr.data-label]="'profile.col.status' | transloco"><span class="tag">{{ 'assignment.status.' + a.status | transloco }}</span></td>
                      <td>
                        @if (self() && a.type === 'RECOMMENDATION' && a.status === 'OPEN') {
                          <button type="button" class="btn btn--small" (click)="accept.emit(a.id)">
                            {{ 'profile.accept' | transloco }}<span class="visually-hidden"> {{ a.title }}</span>
                          </button>
                        }
                        @if (a.url) {
                          <a class="btn btn--tertiary btn--small" [href]="a.url" target="_blank" rel="noopener noreferrer">
                            {{ 'catalogue.open' | transloco }}<span class="visually-hidden"> {{ a.title }} ({{ 'common.newTab' | transloco }})</span>
                          </a>
                        }
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
            }
          }
        }
        @case ('certifications') {
          @if (p.certifications.length === 0) {
            <p class="empty">{{ 'common.none' | transloco }}</p>
          } @else {
            <table class="data data--stack">
              <thead><tr>
                <th scope="col">{{ 'cert.name' | transloco }}</th>
                <th scope="col">{{ 'cert.obtained' | transloco }}</th>
                <th scope="col">{{ 'cert.expiry' | transloco }}</th>
                <th scope="col">{{ 'cert.validation' | transloco }}</th>
                <th scope="col">{{ 'cert.relevant' | transloco }}</th>
                <th scope="col">{{ 'cert.renewal' | transloco }}</th>
              </tr></thead>
              <tbody>
                @for (c of p.certifications; track c.id) {
                  <tr>
                    <td [attr.data-label]="'cert.name' | transloco">{{ c.name }} <span class="muted">({{ c.id }} · {{ c.issuer }})</span></td>
                    <td [attr.data-label]="'cert.obtained' | transloco">{{ c.obtainedDate | day }}</td>
                    <td [attr.data-label]="'cert.expiry' | transloco">{{ c.expiryDate | day }}</td>
                    <td [attr.data-label]="'cert.validation' | transloco"><klx-status [value]="c.validationState" /></td>
                    <td [attr.data-label]="'cert.relevant' | transloco">{{ (c.roleRelevant ? 'common.yes' : 'common.no') | transloco }}</td>
                    <td [attr.data-label]="'cert.renewal' | transloco" class="small">
                      @if (c.replacesId) { {{ 'cert.replaces' | transloco: { id: c.replacesId } }} }
                      @if (c.replacedById) { {{ 'cert.replacedBy' | transloco: { id: c.replacedById } }} }
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          }
        }
        @case ('platforms') {
          <p class="muted small">{{ 'profile.platformsNote' | transloco }}</p>
          <table class="data data--stack">
            <caption class="visually-hidden">{{ 'profile.tab.platforms' | transloco }}</caption>
            <thead><tr>
              <th scope="col">{{ 'profile.col.provider' | transloco }}</th>
              <th scope="col">{{ 'profile.col.association' | transloco }}</th>
              <th scope="col">{{ 'profile.col.entitlement' | transloco }}</th>
              <th scope="col">{{ 'profile.col.renewal' | transloco }}</th>
            </tr></thead>
            <tbody>
              @for (pl of p.platforms; track pl.provider) {
                <tr>
                  <td [attr.data-label]="'profile.col.provider' | transloco">{{ pl.provider }}</td>
                  <td [attr.data-label]="'profile.col.association' | transloco">
                    {{ (pl.association ? 'profile.associated' : 'profile.notAssociated') | transloco: { rows: pl.activityRows } }}
                  </td>
                  <td [attr.data-label]="'profile.col.entitlement' | transloco">
                    @if (pl.entitlement === 'Unknown') { <span class="tag">{{ 'profile.unknown' | transloco }}</span> }
                    @else { <klx-status [value]="pl.entitlement" /> }
                  </td>
                  <td [attr.data-label]="'profile.col.renewal' | transloco">{{ pl.renewalDate | day }}</td>
                </tr>
              }
            </tbody>
          </table>
        }
        @case ('paths') {
          @for (path of p.paths; track path.pathId) {
            <article class="path">
              <h3>{{ path.pathId }}</h3>
              @if (path.validationError) {
                <div class="alert alert--warning"><p>{{ 'errors.' + path.validationError | transloco }} — {{ 'common.na' | transloco }}</p></div>
              } @else {
                <klx-progress [percent]="path.progress" [label]="path.pathId"
                              [text]="('paths.progressText' | transloco: { done: path.completedMandatory, total: path.totalMandatory }) + ' — ' + (path.progress | num: 2) + ' %'" />
              }
              <ul class="modules">
                @for (m of path.modules; track m.moduleId) {
                  <li>
                    <klx-status [value]="m.completed ? 'COMPLETED' : 'NOT_STARTED'" />
                    {{ m.moduleId }} · {{ m.courseId }}
                    @if (!m.mandatory) { <span class="tag">{{ 'paths.optional' | transloco }}</span> }
                    @if (m.completionDate) { <span class="muted small">{{ m.completionDate | day }} · {{ 'paths.evidence' | transloco }} #{{ m.evidenceIds.join(', #') }}</span> }
                  </li>
                }
              </ul>
            </article>
          } @empty {
            <p class="empty">{{ 'paths.none' | transloco }}</p>
          }
        }
        @case ('requests') {
          @if (p.requests.length === 0) {
            <p class="empty">{{ 'common.none' | transloco }}</p>
          } @else {
            <table class="data data--stack">
              <thead><tr>
                <th scope="col">{{ 'requests.id' | transloco }}</th>
                <th scope="col">{{ 'profile.col.item' | transloco }}</th>
                <th scope="col" class="num">{{ 'requests.cost' | transloco }}</th>
                <th scope="col">{{ 'requests.state' | transloco }}</th>
                <th scope="col">{{ 'requests.next' | transloco }}</th>
              </tr></thead>
              <tbody>
                @for (r of p.requests; track r.id) {
                  <tr>
                    <td [attr.data-label]="'requests.id' | transloco">{{ r.id }}</td>
                    <td [attr.data-label]="'profile.col.item' | transloco">{{ r.courseTitle ?? r.certificationName ?? r.courseId ?? r.certificationId }}</td>
                    <td [attr.data-label]="'requests.cost' | transloco" class="num">{{ r.costEur | eur }}</td>
                    <td [attr.data-label]="'requests.state' | transloco"><klx-status [value]="r.state" /></td>
                    <td [attr.data-label]="'requests.next' | transloco">{{ r.nextRole ? ('roles.' + r.nextRole | transloco) : '—' }}</td>
                  </tr>
                }
              </tbody>
            </table>
          }
        }
        @case ('history') {
          <p class="muted small">{{ 'profile.historyNote' | transloco: { count: p.history.length } }}</p>
          <div class="table-wrap">
            <table class="data data--stack">
              <thead><tr>
                <th scope="col">{{ 'profile.col.provider' | transloco }}</th>
                <th scope="col">{{ 'profile.col.item' | transloco }}</th>
                <th scope="col">{{ 'profile.col.activityDate' | transloco }}</th>
                <th scope="col">{{ 'profile.col.completion' | transloco }}</th>
                <th scope="col" class="num">{{ 'profile.col.hours' | transloco }}</th>
                <th scope="col">{{ 'profile.col.sourceRow' | transloco }}</th>
              </tr></thead>
              <tbody>
                @for (a of p.history.slice(0, historyLimit()); track a.id) {
                  <tr>
                    <td [attr.data-label]="'profile.col.provider' | transloco">{{ a.provider }}</td>
                    <td [attr.data-label]="'profile.col.item' | transloco">{{ a.content ?? a.courseId }}</td>
                    <td [attr.data-label]="'profile.col.activityDate' | transloco">{{ a.activityDate | day }}</td>
                    <td [attr.data-label]="'profile.col.completion' | transloco">
                      @if (a.completed) { {{ a.completionDate | day }} } @else if (a.progress !== null) { {{ a.progress | num: 0 }} % } @else { — }
                    </td>
                    <td [attr.data-label]="'profile.col.hours' | transloco" class="num">{{ a.hours | hours: ('common.unavailable' | transloco) }}</td>
                    <td [attr.data-label]="'profile.col.sourceRow' | transloco" class="small">{{ a.sourceFile }}:{{ a.sourceRow }}</td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
          @if (p.history.length > historyLimit()) {
            <button type="button" class="btn btn--small top-gap" (click)="historyLimit.set(historyLimit() + 50)">{{ 'common.showMore' | transloco }}</button>
          }
        }
      }
    </section>
  `,
  styles: `
    :host { display: grid; gap: var(--space-6); }
    .top-gap { margin-top: var(--space-4); }
    .tabs { margin-bottom: calc(-1 * var(--space-2)); }
    .path + .path { margin-top: var(--space-6); }
    .modules { margin: var(--space-3) 0 0; padding: 0; list-style: none; display: grid; gap: var(--space-2); font-size: var(--fs-sm); }
  `,
})
export class ProfileView {
  readonly profile = input.required<Profile>();
  readonly self = input(false);
  readonly accept = output<number>();
  readonly acceptAll = output<void>();

  protected readonly tabs: Tab[] = ['obligations', 'recommendations', 'certifications', 'platforms', 'paths', 'requests', 'history'];
  protected readonly tab = signal<Tab>('obligations');
  protected readonly historyLimit = signal(50);

  protected readonly counts = computed(() => {
    const c: Record<string, number> = {};
    for (const o of this.profile().obligations) {
      c[o.state] = (c[o.state] ?? 0) + 1;
    }
    return c;
  });

  protected readonly next = computed(() =>
    this.profile()
      .obligations.filter((o) => !o.completionDate && o.targetDate && o.state !== 'NON_COMPLIANT')
      .sort((a, b) => (a.targetDate! < b.targetDate! ? -1 : 1))[0] ?? null,
  );

  protected readonly openRecommendations = computed(
    () => this.profile().recommendations.filter((r) => r.status === 'OPEN').length,
  );

  /** Roving focus between tabs with the arrow, Home and End keys (WAI-ARIA tabs pattern). */
  protected onTabKey(event: KeyboardEvent): void {
    const i = this.tabs.indexOf(this.tab());
    const next =
      event.key === 'ArrowRight' ? (i + 1) % this.tabs.length
      : event.key === 'ArrowLeft' ? (i - 1 + this.tabs.length) % this.tabs.length
      : event.key === 'Home' ? 0
      : event.key === 'End' ? this.tabs.length - 1
      : -1;
    if (next >= 0) {
      event.preventDefault();
      this.tab.set(this.tabs[next]);
      setTimeout(() => document.getElementById('tab-' + this.tabs[next])?.focus());
    }
  }
}
