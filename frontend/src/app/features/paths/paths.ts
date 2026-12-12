import { Component, OnInit, inject, signal } from '@angular/core';
import { TranslocoPipe } from '@jsverse/transloco';

import { ApiService } from '../../core/api/api.service';
import { AssignedProgress, PathDefinition } from '../../core/api/models';
import { AuthService } from '../../core/auth/auth.service';
import { ToastService } from '../../core/notify/toast.service';
import { DayPipe, NumPipe } from '../../shared/format/format.pipes';
import { ProgressBar } from '../../shared/viz/charts';

/** Learning paths (FD §2.5, AT05): Training manages, Manager + Training see progress. */
@Component({
  selector: 'klx-paths',
  imports: [TranslocoPipe, DayPipe, NumPipe, ProgressBar],
  template: `
    <div class="page-header">
      <div>
        <h1>{{ 'paths.title' | transloco }}</h1>
        <p>{{ 'paths.subtitle' | transloco }}</p>
      </div>
    </div>

    <div class="stack">
      @for (p of paths(); track p.pathId) {
        <section class="card" [attr.aria-labelledby]="'path-' + p.pathId">
          <div class="card__header">
            <h2 [id]="'path-' + p.pathId">{{ p.pathName }} <span class="muted">({{ p.pathId }})</span></h2>
            <span class="tag">{{ 'paths.modules' | transloco: { count: p.modules.length, mandatory: p.mandatoryModules } }}</span>
          </div>

          <div class="table-wrap">
            <table class="data">
              <caption class="visually-hidden">{{ 'paths.moduleList' | transloco }}</caption>
              <thead><tr>
                <th scope="col">#</th>
                <th scope="col">{{ 'paths.module' | transloco }}</th>
                <th scope="col">{{ 'catalogue.course' | transloco }}</th>
                <th scope="col">{{ 'paths.mandatory' | transloco }}</th>
              </tr></thead>
              <tbody>
                @for (m of p.modules; track m.moduleId) {
                  <tr>
                    <td>{{ m.sequence }}</td>
                    <td>{{ m.moduleId }}</td>
                    <td>{{ m.courseId }}</td>
                    <td>{{ (m.mandatory ? 'common.yes' : 'common.no') | transloco }}</td>
                  </tr>
                }
              </tbody>
            </table>
          </div>

          @if (progress()[p.pathId]; as pp) {
            <h3 class="top-gap">{{ 'paths.assignedProgress' | transloco }}</h3>
            <div class="table-wrap">
              <table class="data data--stack">
                <thead><tr>
                  <th scope="col">{{ 'common.name' | transloco }}</th>
                  <th scope="col">{{ 'assignments.targetDate' | transloco }}</th>
                  <th scope="col">{{ 'paths.progress' | transloco }}</th>
                </tr></thead>
                <tbody>
                  @for (a of pp; track a.assignment.id) {
                    <tr>
                      <td [attr.data-label]="'common.name' | transloco">{{ a.employeeName }}</td>
                      <td [attr.data-label]="'assignments.targetDate' | transloco">{{ a.assignment.targetDate | day }}</td>
                      <td [attr.data-label]="'paths.progress' | transloco">
                        @if (a.progress.validationError) {
                          <span class="tag">{{ 'common.na' | transloco }}</span> ({{ a.progress.validationError }})
                        } @else {
                          <klx-progress [percent]="a.progress.progress" [label]="a.employeeName"
                                        [text]="(a.progress.progress | num: 1) + ' %'" />
                        }
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          }

          @if (!expanded().has(p.pathId)) {
            <button type="button" class="btn btn--small top-gap" (click)="loadProgress(p.pathId)">{{ 'paths.showProgress' | transloco }}</button>
          }
        </section>
      } @empty {
        <p class="empty">{{ 'paths.none' | transloco }}</p>
      }
    </div>
  `,
  styles: `.top-gap { margin-top: var(--space-4); }`,
})
export class Paths implements OnInit {
  private readonly api = inject(ApiService);
  private readonly toasts = inject(ToastService);
  protected readonly auth = inject(AuthService);
  protected readonly paths = signal<PathDefinition[]>([]);
  protected readonly progress = signal<Record<string, AssignedProgress[]>>({});
  protected readonly expanded = signal(new Set<string>());

  async ngOnInit(): Promise<void> {
    try {
      this.paths.set(await this.api.get<PathDefinition[]>('/paths'));
    } catch (e) { this.toasts.error(e); }
  }

  protected async loadProgress(pathId: string): Promise<void> {
    try {
      const pp = await this.api.get<AssignedProgress[]>(`/paths/${encodeURIComponent(pathId)}/progress`);
      this.progress.update((m) => ({ ...m, [pathId]: pp }));
      this.expanded.update((s) => { const n = new Set(s); n.add(pathId); return n; });
    } catch (e) { this.toasts.error(e); }
  }
}
