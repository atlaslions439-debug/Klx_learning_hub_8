import { Component, OnInit, inject, signal } from '@angular/core';
import { TranslocoPipe } from '@jsverse/transloco';

import { ApiService } from '../../core/api/api.service';
import { AppNotification } from '../../core/api/models';
import { ToastService } from '../../core/notify/toast.service';
import { DayPipe } from '../../shared/format/format.pipes';

/** Notification list (FD §2.17, AT17): all types, with mark-read. */
@Component({
  selector: 'klx-notifications',
  imports: [TranslocoPipe, DayPipe],
  template: `
    <div class="page-header">
      <div>
        <h1>{{ 'notifications.title' | transloco }}</h1>
        <p>{{ 'notifications.subtitle' | transloco }}</p>
      </div>
      <button type="button" class="btn" (click)="readAll()">{{ 'notifications.readAll' | transloco }}</button>
    </div>
    <section class="card">
      <ul class="notif-list" role="list">
        @for (n of items(); track n.id) {
          <li class="notif" [class.notif--unread]="!n.read">
            <div class="notif__body">
              <span class="tag">{{ 'notifications.type.' + n.type | transloco }}</span>
              <span class="muted small">{{ n.createdAt | day }}</span>
              <p class="small">{{ notifText(n) }}</p>
            </div>
            @if (!n.read) {
              <button type="button" class="btn btn--small" (click)="markRead(n)" [attr.aria-label]="'notifications.markRead' | transloco">✓</button>
            }
          </li>
        } @empty {
          <li class="empty">{{ 'notifications.empty' | transloco }}</li>
        }
      </ul>
    </section>
  `,
  styles: `
    .notif-list { margin: 0; padding: 0; list-style: none; display: grid; gap: 1px; }
    .notif { display: flex; align-items: center; gap: var(--space-3); padding: var(--space-3) var(--space-4); border-bottom: 1px solid var(--color-border-subtle); }
    .notif--unread { background: var(--color-primary-soft); }
    .notif__body { flex: 1; display: grid; gap: var(--space-1); }
    .notif__body p { margin: 0; }
  `,
})
export class Notifications implements OnInit {
  private readonly api = inject(ApiService);
  private readonly toasts = inject(ToastService);
  protected readonly items = signal<AppNotification[]>([]);

  async ngOnInit(): Promise<void> {
    try { this.items.set(await this.api.get<AppNotification[]>('/notifications')); } catch (e) { this.toasts.error(e); }
  }

  protected notifText(n: AppNotification): string {
    const p = n.params as Record<string, unknown>;
    return Object.entries(p).map(([k, v]) => `${k}: ${v}`).join(' · ');
  }

  protected async markRead(n: AppNotification): Promise<void> {
    try {
      await this.api.post(`/notifications/${n.id}/read`);
      this.items.update((items) => items.map((i) => (i.id === n.id ? { ...i, read: true } : i)));
    } catch (e) { this.toasts.error(e); }
  }

  protected async readAll(): Promise<void> {
    try {
      await this.api.post('/notifications/read-all');
      this.items.update((items) => items.map((i) => ({ ...i, read: true })));
      this.toasts.success('notifications.allRead');
    } catch (e) { this.toasts.error(e); }
  }
}
