import { Component, effect, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';

import { ApiService, problemOf } from '../../core/api/api.service';
import { Profile } from '../../core/api/models';
import { AuthService } from '../../core/auth/auth.service';
import { ToastService } from '../../core/notify/toast.service';
import { ProfileView } from './profile-view';

/** Drill-down profile: Manager for direct reports only, Training for anyone (enforced by the API). */
@Component({
  selector: 'klx-person-profile',
  imports: [TranslocoPipe, RouterLink, ProfileView],
  template: `
    <nav aria-label="Breadcrumb" class="small breadcrumb">
      <a [routerLink]="auth.role() === 'MANAGER' ? '/team' : '/company'">{{ (auth.role() === 'MANAGER' ? 'nav.myTeam' : 'nav.company') | transloco }}</a>
      <span aria-hidden="true"> › </span>
      <span aria-current="page">{{ profile()?.person?.name ?? id() }}</span>
    </nav>
    <div class="page-header">
      <div>
        <h1>{{ profile()?.person?.name ?? ('common.loading' | transloco) }}</h1>
        <p>{{ 'people.subtitle' | transloco }}</p>
      </div>
      @if (auth.role() === 'MANAGER' && profile()) {
        <button type="button" class="btn btn--primary" (click)="remind()" [disabled]="busy()">{{ 'team.remind' | transloco }}</button>
      }
    </div>
    @if (profile(); as p) {
      <klx-profile-view [profile]="p" />
    } @else if (denied()) {
      <div class="alert alert--danger" role="alert"><p>{{ 'errors.error.forbidden' | transloco }}</p></div>
    } @else if (failed()) {
      <div class="alert alert--danger" role="alert"><p>{{ 'common.loadError' | transloco }}</p></div>
    } @else {
      <div class="skeleton" aria-busy="true"></div>
    }
  `,
  styles: `.breadcrumb { margin-bottom: var(--space-2); }`,
})
export class PersonProfile {
  readonly id = input.required<string>();
  protected readonly auth = inject(AuthService);
  private readonly api = inject(ApiService);
  private readonly toasts = inject(ToastService);
  protected readonly profile = signal<Profile | null>(null);
  protected readonly denied = signal(false);
  protected readonly failed = signal(false);
  protected readonly busy = signal(false);

  constructor() {
    effect(() => void this.load(this.id()));
  }

  private async load(id: string): Promise<void> {
    this.profile.set(null);
    this.denied.set(false);
    this.failed.set(false);
    try {
      this.profile.set(await this.api.get<Profile>(`/employees/${encodeURIComponent(id)}/profile`));
    } catch (e) {
      (problemOf(e).status === 403 ? this.denied : this.failed).set(true);
    }
  }

  protected async remind(): Promise<void> {
    this.busy.set(true);
    try {
      const res = await this.api.post<{ pendingObligations: number }>(`/team/${encodeURIComponent(this.id())}/remind`);
      this.toasts.success('team.reminded', { name: this.profile()?.person.name, count: res.pendingObligations });
    } catch (e) {
      this.toasts.error(e);
    } finally {
      this.busy.set(false);
    }
  }
}
