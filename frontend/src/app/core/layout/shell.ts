import { LiveAnnouncer } from '@angular/cdk/a11y';
import { Component, DestroyRef, ElementRef, computed, effect, inject, signal, viewChild } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';

import { ApiService } from '../api/api.service';
import { AssistantPageContext } from '../api/models';
import { AuthService } from '../auth/auth.service';
import {
  AppLanguage,
  LANGUAGE_NAMES,
  LanguageService,
  SUPPORTED_LANGUAGES,
} from '../i18n/language.service';
import { navFor } from '../nav/nav.config';
import { ToastService } from '../notify/toast.service';
import { ThemeMode, ThemeService } from '../theme/theme.service';
import { DayPipe } from '../../shared/format/format.pipes';
import { NavIcon } from './nav-icon';
import { AssistantPanel } from '../../features/assistant/assistant-panel';

const WARN_BEFORE_MS = 2 * 60 * 1000;

/**
 * Application shell (DESIGN_SYSTEM.md §6): skip link, landmarks, role navigation, context bar with the
 * reference date and scope, session-expiry warning (WCAG 2.2.1), notifications count and toasts.
 */
@Component({
  selector: 'klx-shell',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, TranslocoPipe, DayPipe, NavIcon, AssistantPanel],
  templateUrl: './shell.html',
  styleUrl: './shell.scss',
})
export class Shell {
  protected readonly theme = inject(ThemeService);
  protected readonly i18n = inject(LanguageService);
  protected readonly auth = inject(AuthService);
  protected readonly toasts = inject(ToastService);
  private readonly api = inject(ApiService);
  private readonly router = inject(Router);
  private readonly announcer = inject(LiveAnnouncer);
  private readonly transloco = inject(TranslocoService);

  protected readonly languages = SUPPORTED_LANGUAGES;
  protected readonly languageNames = LANGUAGE_NAMES;
  protected readonly themeModes: readonly ThemeMode[] = ['light', 'dark', 'system'];

  protected readonly nav = computed(() => navFor(this.auth.role()));
  protected readonly unread = signal(0);
  protected readonly assistantOpen = signal(false);
  protected readonly pageContext = signal<AssistantPageContext>('GENERAL');
  private readonly assistantDialog = viewChild.required<ElementRef<HTMLDialogElement>>('assistantDialog');
  protected readonly now = signal(Date.now());
  protected readonly expiringSoon = computed(() => {
    const exp = this.auth.expiresAt();
    return exp !== null && exp - this.now() < WARN_BEFORE_MS;
  });
  protected readonly minutesLeft = computed(() => {
    const exp = this.auth.expiresAt();
    return exp === null ? 0 : Math.max(0, Math.ceil((exp - this.now()) / 60000));
  });

  constructor() {
    const clock = setInterval(() => this.now.set(Date.now()), 15000);
    const poll = setInterval(() => void this.refreshUnread(), 60000);
    inject(DestroyRef).onDestroy(() => {
      clearInterval(clock);
      clearInterval(poll);
    });
    effect(() => {
      if (this.auth.isAuthenticated()) {
        void this.refreshUnread();
      } else {
        this.unread.set(0);
      }
    });
    effect(() => {
      if (this.expiringSoon()) {
        void this.announcer.announce(this.transloco.translate('session.expiring', { minutes: this.minutesLeft() }), 'assertive');
      }
    });
  }

  async refreshUnread(): Promise<void> {
    if (!this.auth.isAuthenticated()) {
      return;
    }
    try {
      const res = await this.api.get<{ unread: number }>('/notifications/unread-count');
      if (res.unread !== this.unread()) {
        this.unread.set(res.unread);
      }
    } catch {
      // Count stays as it was; the notifications page reports errors.
    }
  }

  protected async extend(): Promise<void> {
    try {
      await this.auth.extend();
      this.now.set(Date.now());
      this.toasts.success('session.extended');
    } catch (e) {
      this.toasts.error(e);
    }
  }

  protected scopeKey(): string {
    switch (this.auth.role()) {
      case 'EMPLOYEE':
        return 'context.scope.self';
      case 'MANAGER':
        return 'context.scope.team';
      case 'TRAINING':
        return 'context.scope.company';
      default:
        return 'context.scope.finance';
    }
  }

  protected onLanguage(value: string): void {
    void this.i18n.setLanguage(value as AppLanguage);
  }

  protected onTheme(value: string): void {
    this.theme.setMode(value as ThemeMode);
  }

  protected openAssistant(): void {
    const dialog = this.assistantDialog().nativeElement;
    this.pageContext.set(assistantContext(this.router.url));
    this.assistantOpen.set(true);
    if (!dialog.open) {
      dialog.showModal();
    }
  }

  protected closeAssistant(): void {
    const dialog = this.assistantDialog().nativeElement;
    if (dialog.open) {
      dialog.close();
    }
  }

  protected onAssistantClose(): void {
    this.assistantOpen.set(false);
  }

  protected skipToMain(event: Event, main: HTMLElement): void {
    event.preventDefault();
    main.focus();
  }
}

function assistantContext(url: string): AssistantPageContext {
  const path = url.split(/[?#]/, 1)[0] ?? '/';
  switch (path) {
    case '/team':
      return 'TEAM_DASHBOARD';
    case '/approvals':
      return 'APPROVALS';
    case '/paths':
      return 'LEARNING_PATHS';
    case '/kpis':
      return 'KPI_DASHBOARD';
    default:
      return 'GENERAL';
  }
}
