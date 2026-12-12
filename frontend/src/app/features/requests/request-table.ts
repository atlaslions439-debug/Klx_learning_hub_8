import { Component, input, output } from '@angular/core';
import { TranslocoPipe } from '@jsverse/transloco';

import { TrainingRequest } from '../../core/api/models';
import { DayPipe, EurPipe } from '../../shared/format/format.pipes';
import { StatusBadge } from '../../shared/ui/status-badge';

/** Request list with the derived state and the full decision trail (FD §2.9). */
@Component({
  selector: 'klx-request-table',
  imports: [TranslocoPipe, DayPipe, EurPipe, StatusBadge],
  template: `
    <div class="table-wrap">
      <table class="data data--stack">
        <caption class="visually-hidden">{{ caption() }}</caption>
        <thead><tr>
          <th scope="col">{{ 'requests.id' | transloco }}</th>
          @if (showEmployee()) { <th scope="col">{{ 'common.name' | transloco }}</th> }
          <th scope="col">{{ 'profile.col.item' | transloco }}</th>
          <th scope="col" class="num">{{ 'requests.cost' | transloco }}</th>
          <th scope="col">{{ 'requests.state' | transloco }}</th>
          <th scope="col">{{ 'requests.trail' | transloco }}</th>
          @if (actionable()) { <th scope="col"><span class="visually-hidden">{{ 'common.actions' | transloco }}</span></th> }
        </tr></thead>
        <tbody>
          @for (r of requests(); track r.id) {
            <tr>
              <td [attr.data-label]="'requests.id' | transloco">{{ r.id }}<div class="muted small">{{ r.requestDate | day }}</div></td>
              @if (showEmployee()) { <td [attr.data-label]="'common.name' | transloco">{{ r.employeeName }}</td> }
              <td [attr.data-label]="'profile.col.item' | transloco">
                {{ r.courseTitle ?? r.certificationName ?? r.courseId ?? r.certificationId }}
                @if (r.justification) { <div class="muted small">{{ r.justification }}</div> }
                @if (r.learningRecommendation; as recommendation) {
                  <section class="learning-evidence" [attr.aria-label]="'requests.recommendationTitle' | transloco">
                    <strong>{{ 'requests.recommendationTitle' | transloco }}</strong>
                    <p><strong>{{ 'requests.recommendation' + recommendation.suggestion | transloco }}</strong></p>
                    @if (recommendation.progressPercent !== null) {
                      <p>{{ 'requests.recommendationProgress' | transloco: { progress: recommendation.progressPercent, count: recommendation.courses, completed: recommendation.completedCourses } }}</p>
                    } @else {
                      <p>{{ 'requests.recommendationProgressUnavailable' | transloco }}</p>
                    }
                    <p>{{ 'requests.recommendationPeriod' | transloco: { start: (recommendation.periodStart | day), end: (recommendation.periodEnd | day), count: recommendation.incompleteRecords, dates: recommendation.missingDateRecords, identity: recommendation.missingIdentityRecords, progress: recommendation.missingProgressRecords } }}</p>
                    <p>{{ 'requests.recommendationNotice' | transloco }}</p>
                  </section>
                }
                @if (r.learningEvidence; as evidence) {
                  <section class="learning-evidence" [attr.aria-label]="'requests.learningEvidenceTitle' | transloco">
                    <strong>{{ 'requests.learningEvidenceTitle' | transloco }}</strong>
                    <p>{{ 'requests.learningEvidenceNotice' | transloco }}</p>
                    <ul>
                      <li>{{ 'requests.learningEvidenceRecords' | transloco: { count: evidence.activityRecords } }}</li>
                      <li>{{ 'requests.learningEvidenceCompleted' | transloco: { count: evidence.completedActivities } }}</li>
                      <li>{{ 'requests.learningEvidenceHours' | transloco: { hours: evidence.observedHours ?? ('common.unavailable' | transloco) } }}</li>
                      <li>{{ 'requests.learningEvidenceMissingHours' | transloco: { count: evidence.recordsMissingHours } }}</li>
                      <li>{{ 'requests.learningEvidenceLatest' | transloco: { date: evidence.latestActivityDate ? (evidence.latestActivityDate | day) : ('common.unavailable' | transloco) } }}</li>
                    </ul>
                  </section>
                }
              </td>
              <td [attr.data-label]="'requests.cost' | transloco" class="num">{{ r.costEur | eur }}
                @if (r.paid) { <div><span class="tag">{{ 'requests.paid' | transloco }}</span></div> }</td>
              <td [attr.data-label]="'requests.state' | transloco">
                <klx-status [value]="r.state" />
                @if (r.nextRole) { <div class="muted small">{{ 'requests.waitingFor' | transloco: { role: ('roles.' + r.nextRole | transloco) } }}</div> }
                @if (r.implemented) { <div><span class="tag">{{ 'requests.implemented' | transloco }}</span></div> }
              </td>
              <td [attr.data-label]="'requests.trail' | transloco" class="small">
                <ol class="trail">
                  @for (stage of r.stages; track stage; let i = $index) {
                    @let d = r.decisions[i];
                    <li>{{ 'roles.' + stage | transloco }}:
                      @if (d) { {{ 'requests.decision.' + d.decision | transloco }} {{ d.decisionDate | day }} <span class="muted">({{ d.actor }})</span> }
                      @else { <span class="muted">—</span> }
                    </li>
                  }
                </ol>
              </td>
              @if (actionable()) {
                <td class="actions">
                  <button type="button" class="btn btn--small btn--primary" (click)="decide.emit({ request: r, approve: true })">
                    {{ 'requests.approve' | transloco }}<span class="visually-hidden"> {{ r.id }}</span></button>
                  <button type="button" class="btn btn--small btn--danger" (click)="decide.emit({ request: r, approve: false })">
                    {{ 'requests.reject' | transloco }}<span class="visually-hidden"> {{ r.id }}</span></button>
                </td>
              }
            </tr>
          } @empty {
            <tr><td [attr.colspan]="7" class="empty">{{ 'common.none' | transloco }}</td></tr>
          }
        </tbody>
      </table>
    </div>
  `,
  styles: `
    .trail { margin: 0; padding-left: var(--space-4); }
    .actions { display: flex; flex-wrap: wrap; gap: var(--space-1); }
    .learning-evidence { margin-top: var(--space-2); padding: var(--space-2); border: 1px solid var(--color-border-subtle); border-radius: var(--radius-md); }
    .learning-evidence p { margin: var(--space-1) 0; }
    .learning-evidence ul { margin: 0; padding-left: var(--space-4); }
  `,
})
export class RequestTable {
  readonly requests = input.required<TrainingRequest[]>();
  readonly caption = input('');
  readonly showEmployee = input(true);
  readonly actionable = input(false);
  readonly decide = output<{ request: TrainingRequest; approve: boolean }>();
}
