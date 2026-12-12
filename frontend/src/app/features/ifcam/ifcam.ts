import { Component, OnInit, inject, signal } from '@angular/core';
import { TranslocoPipe } from '@jsverse/transloco';

import { ApiService } from '../../core/api/api.service';
import { IfcamException, IfcamRun } from '../../core/api/models';
import { ToastService } from '../../core/notify/toast.service';
import { DayPipe, NumPipe } from '../../shared/format/format.pipes';

/** IFCAM directory sync (FD §2.11, AT11): Training triggers and reviews runs. */
@Component({
  selector: 'klx-ifcam',
  imports: [TranslocoPipe, DayPipe, NumPipe],
  template: `
    <div class="page-header">
      <div>
        <h1>{{ 'ifcam.title' | transloco }}</h1>
        <p>{{ 'ifcam.subtitle' | transloco }}</p>
      </div>
      <button type="button" class="btn btn--primary" [disabled]="running()" (click)="run()">{{ 'ifcam.run' | transloco }}</button>
    </div>

    <div class="stack">
      @for (r of runs(); track r.id) {
        <section class="card" [attr.aria-labelledby]="'run-' + r.id">
          <div class="card__header">
            <h2 [id]="'run-' + r.id">{{ 'ifcam.runLabel' | transloco: { id: r.id } }}</h2>
            <span class="muted small">{{ r.runAt | day }} · {{ r.actor }}</span>
          </div>
          <dl class="meta">
            @for (key of statsKeys(r); track key) {
              <dt>{{ key }}</dt><dd>{{ r.stats[key] | num }}</dd>
            }
          </dl>
          <div class="row top-gap">
            <button type="button" class="btn btn--small" (click)="showExceptions(r.id)">{{ 'ifcam.exceptions' | transloco }}</button>
            <button type="button" class="btn btn--small" (click)="download(r.id, 'directory')">{{ 'ifcam.downloadDirectory' | transloco }}</button>
            <button type="button" class="btn btn--small" (click)="download(r.id, 'change-report')">{{ 'ifcam.downloadReport' | transloco }}</button>
          </div>
          @if (exceptions()[r.id]; as ex) {
            <div class="table-wrap top-gap">
              <table class="data">
                <caption>{{ 'ifcam.exceptionsCaption' | transloco: { count: ex.length } }}</caption>
                <thead><tr>
                  <th scope="col">{{ 'ifcam.externalId' | transloco }}</th>
                  <th scope="col">{{ 'ifcam.code' | transloco }}</th>
                  <th scope="col">{{ 'ifcam.detail' | transloco }}</th>
                </tr></thead>
                <tbody>
                  @for (e of ex.slice(0, exLimit()); track $index) {
                    <tr><td>{{ e.externalId ?? '—' }}</td><td><span class="tag">{{ e.code }}</span></td><td>{{ e.detail ?? '—' }}</td></tr>
                  }
                </tbody>
              </table>
              @if (ex.length > exLimit()) {
                <button type="button" class="btn btn--small" (click)="exLimit.set(ex.length)">{{ 'common.showAll' | transloco }} ({{ ex.length }})</button>
              }
            </div>
          }
        </section>
      } @empty {
        <p class="empty">{{ 'ifcam.noRuns' | transloco }}</p>
      }
    </div>
  `,
  styles: `.top-gap { margin-top: var(--space-4); }`,
})
export class Ifcam implements OnInit {
  private readonly api = inject(ApiService);
  private readonly toasts = inject(ToastService);
  protected readonly runs = signal<IfcamRun[]>([]);
  protected readonly running = signal(false);
  protected readonly exceptions = signal<Record<number, IfcamException[]>>({});
  protected readonly exLimit = signal(50);

  async ngOnInit(): Promise<void> {
    try { this.runs.set(await this.api.get<IfcamRun[]>('/ifcam/runs')); } catch (e) { this.toasts.error(e); }
  }

  protected statsKeys(r: IfcamRun): string[] { return Object.keys(r.stats); }

  protected async run(): Promise<void> {
    this.running.set(true);
    try {
      await this.api.post('/ifcam/runs');
      this.toasts.success('ifcam.runComplete');
      this.runs.set(await this.api.get<IfcamRun[]>('/ifcam/runs'));
    } catch (e) { this.toasts.error(e); } finally { this.running.set(false); }
  }

  protected async showExceptions(id: number): Promise<void> {
    try {
      const ex = await this.api.get<IfcamException[]>(`/ifcam/runs/${id}/exceptions`);
      this.exceptions.update((m) => ({ ...m, [id]: ex }));
    } catch (e) { this.toasts.error(e); }
  }

  protected download(id: number, type: string): void {
    void this.api.download(`/ifcam/runs/${id}/${type}.csv`, `${type}-${id}.csv`);
  }
}
