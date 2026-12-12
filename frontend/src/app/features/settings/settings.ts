import { Component, OnInit, inject, signal } from '@angular/core';
import { ReactiveFormsModule } from '@angular/forms';
import { TranslocoPipe } from '@jsverse/transloco';

import { ApiService } from '../../core/api/api.service';
import { Approver, ConfigParam } from '../../core/api/models';
import { ToastService } from '../../core/notify/toast.service';

/** Platform settings and approver config (FD §2.16, AT16): Training only. */
@Component({
  selector: 'klx-settings',
  imports: [ReactiveFormsModule, TranslocoPipe],
  template: `
    <div class="page-header">
      <div>
        <h1>{{ 'settings.title' | transloco }}</h1>
        <p>{{ 'settings.subtitle' | transloco }}</p>
      </div>
      <button type="button" class="btn btn--danger" (click)="restore()">{{ 'settings.restore' | transloco }}</button>
    </div>

    <div class="stack">
      <section class="card" aria-labelledby="config-title">
        <h2 id="config-title">{{ 'settings.config' | transloco }}</h2>
        <div class="table-wrap">
          <table class="data">
            <thead><tr>
              <th scope="col">{{ 'settings.key' | transloco }}</th>
              <th scope="col">{{ 'settings.value' | transloco }}</th>
              <th scope="col">{{ 'settings.default' | transloco }}</th>
              <th scope="col"><span class="visually-hidden">{{ 'common.actions' | transloco }}</span></th>
            </tr></thead>
            <tbody>
              @for (p of params(); track p.key) {
                <tr>
                  <td>{{ p.key }}<div class="muted small">{{ p.type }}</div></td>
                  <td>
                    <input class="input input--sm" [value]="p.value" #inp
                           [attr.aria-label]="p.key" />
                  </td>
                  <td class="muted small">{{ p.defaultValue }}</td>
                  <td>
                    <button type="button" class="btn btn--small" (click)="save(p.key, inp.value)">{{ 'common.save' | transloco }}</button>
                  </td>
                </tr>
              }
            </tbody>
          </table>
        </div>
      </section>

      <section class="card" aria-labelledby="approver-title">
        <h2 id="approver-title">{{ 'settings.approvers' | transloco }}</h2>
        <p class="muted small">{{ 'settings.approversNote' | transloco }}</p>
        <div class="table-wrap">
          <table class="data">
            <thead><tr>
              <th scope="col">{{ 'settings.role' | transloco }}</th>
              <th scope="col">{{ 'common.name' | transloco }}</th>
              <th scope="col">{{ 'settings.email' | transloco }}</th>
            </tr></thead>
            <tbody>
              @for (a of approvers(); track a.role) {
                <tr><td>{{ a.role }}</td><td>{{ a.name }}</td><td>{{ a.email }}</td></tr>
              }
            </tbody>
          </table>
        </div>
        <form class="form top-gap" (submit)="$event.preventDefault(); configureApprover()">
          <div class="form-grid">
            <div class="field">
              <label for="ap-role">{{ 'settings.role' | transloco }}</label>
              <select id="ap-role" class="select" #apRole>
                <option value="TRAINING">TRAINING</option>
                <option value="FINANCE">FINANCE</option>
              </select>
            </div>
            <div class="field">
              <label for="ap-id">{{ 'settings.employeeId' | transloco }}</label>
              <input id="ap-id" class="input" type="number" #apId />
            </div>
          </div>
          <div class="row row--end">
            <button type="submit" class="btn btn--primary">{{ 'settings.setApprover' | transloco }}</button>
          </div>
        </form>
      </section>
    </div>
  `,
  styles: `.top-gap { margin-top: var(--space-4); } .input--sm { max-width: 300px; }`,
})
export class Settings implements OnInit {
  private readonly api = inject(ApiService);
  private readonly toasts = inject(ToastService);
  protected readonly params = signal<ConfigParam[]>([]);
  protected readonly approvers = signal<Approver[]>([]);

  async ngOnInit(): Promise<void> {
    await Promise.all([this.loadConfig(), this.loadApprovers()]);
  }

  private async loadConfig(): Promise<void> {
    try { this.params.set(await this.api.get<ConfigParam[]>('/config')); } catch (e) { this.toasts.error(e); }
  }

  private async loadApprovers(): Promise<void> {
    try { this.approvers.set(await this.api.get<Approver[]>('/approvers')); } catch (e) { this.toasts.error(e); }
  }

  protected async save(key: string, value: string): Promise<void> {
    try {
      this.params.set(await this.api.put<ConfigParam[]>('/config', { [key]: value }));
      this.toasts.success('common.saved');
    } catch (e) { this.toasts.error(e); }
  }

  protected async restore(): Promise<void> {
    try {
      this.params.set(await this.api.post<ConfigParam[]>('/config/restore-defaults'));
      this.toasts.success('settings.restored');
    } catch (e) { this.toasts.error(e); }
  }

  protected async configureApprover(): Promise<void> {
    const role = (document.getElementById('ap-role') as HTMLSelectElement).value;
    const id = Number((document.getElementById('ap-id') as HTMLInputElement).value);
    if (!id) return;
    try {
      this.approvers.set(await this.api.put<Approver[]>('/approvers', { role, employeeId: id }));
      this.toasts.success('common.saved');
    } catch (e) { this.toasts.error(e); }
  }
}
