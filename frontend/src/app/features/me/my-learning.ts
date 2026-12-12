import { Component, OnInit, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';

import { ApiService } from '../../core/api/api.service';
import { Profile } from '../../core/api/models';
import { ToastService } from '../../core/notify/toast.service';
import { ProfileView } from './profile-view';

/** Employee home (S-02): "What must I do, and am I OK?" Self only — the URL never carries an employee id. */
@Component({
  selector: 'klx-my-learning',
  imports: [TranslocoPipe, RouterLink, ProfileView],
  template: `
    <div class="page-header">
      <div>
        <h1>{{ 'me.title' | transloco }}</h1>
        <p>{{ 'me.subtitle' | transloco }}</p>
      </div>
      <div class="row">
        <a class="btn" routerLink="/catalogue">{{ 'nav.catalogue' | transloco }}</a>
        <a class="btn" routerLink="/certifications">{{ 'cert.register' | transloco }}</a>
        <a class="btn btn--primary" routerLink="/assistant">{{ 'nav.assistant' | transloco }}</a>
      </div>
    </div>
    @if (profile(); as p) {
      <klx-profile-view [profile]="p" [self]="true" (accept)="accept($event)" (acceptAll)="acceptAll()" />
    } @else if (failed()) {
      <div class="alert alert--danger" role="alert"><p>{{ 'common.loadError' | transloco }}</p>
        <button type="button" class="btn btn--small" (click)="load()">{{ 'common.retry' | transloco }}</button></div>
    } @else {
      <div class="skeleton" aria-busy="true"><span class="visually-hidden">{{ 'common.loading' | transloco }}</span></div>
    }
  `,
})
export class MyLearning implements OnInit {
  private readonly api = inject(ApiService);
  private readonly toasts = inject(ToastService);
  protected readonly profile = signal<Profile | null>(null);
  protected readonly failed = signal(false);

  ngOnInit(): void {
    void this.load();
  }

  protected async load(): Promise<void> {
    this.failed.set(false);
    try {
      this.profile.set(await this.api.get<Profile>('/me/profile'));
    } catch {
      this.failed.set(true);
    }
  }

  protected async accept(id: number): Promise<void> {
    try {
      await this.api.post(`/assignments/${id}/accept`);
      this.toasts.success('profile.accepted', { count: 1 });
      await this.load();
    } catch (e) {
      this.toasts.error(e);
    }
  }

  protected async acceptAll(): Promise<void> {
    try {
      const res = await this.api.post<{ accepted: number }>('/assignments/recommendations/accept-all');
      this.toasts.success('profile.accepted', { count: res.accepted });
      await this.load();
    } catch (e) {
      this.toasts.error(e);
    }
  }
}
