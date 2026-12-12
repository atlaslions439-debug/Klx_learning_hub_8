import { Component, OnInit, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';

import { DemoSession, Role } from '../../core/api/models';
import { AuthService } from '../../core/auth/auth.service';
import { homeFor } from '../../core/auth/guards';
import { NavIcon } from '../../core/layout/nav-icon';
import { errorMessage } from '../../core/notify/toast.service';

const DEMO_PROFILES: DemoSession[] = [
  { role: 'EMPLOYEE', email: 'adriana.esteves.00279@example.invalid' },
  { role: 'MANAGER', email: 'adriana.ramos.01875@example.invalid' },
  { role: 'TRAINING', email: 'pedro.almeida.luar.00030@example.invalid' },
  { role: 'FINANCE', email: 'pedro.almeida.luar.00030@example.invalid' },
];

/**
 * Demo-session sign-in (FD §3.9: demo sessions are not credentials). Each session carries exactly one role;
 * eligibility for that role is checked by the server.
 */
@Component({
  selector: 'klx-login',
  imports: [ReactiveFormsModule, TranslocoPipe, NavIcon],
  template: `
    <div class="login">
      <div class="login-hero">
        <div>
          <p class="login-hero__eyebrow">{{ 'login.eyebrow' | transloco }}</p>
          <h1>{{ 'login.title' | transloco }}</h1>
          <p>{{ 'login.intro' | transloco }}</p>
          <p class="login-hero__detail">{{ 'login.welcome' | transloco }}</p>
        </div>
        <div class="login-hero__icon" aria-hidden="true"><klx-icon name="spark" /></div>
      </div>

      @if (auth.sessionExpired()) {
        <div class="alert alert--warning" role="alert"><p>{{ 'login.expired' | transloco }}</p></div>
      }
      @if (error()) {
        <div class="alert alert--danger" role="alert" tabindex="-1" #errorBox><p>{{ error() }}</p></div>
      }

      <section class="card" aria-labelledby="demo-title">
        <h2 id="demo-title">{{ 'login.demoTitle' | transloco }}</h2>
        <p class="muted small">{{ 'login.demoNote' | transloco }}</p>
        @if (demoProfilesUnavailable()) {
          <p class="muted small" role="status">{{ 'login.demoOffline' | transloco }}</p>
        }
        <ul class="sessions">
          @for (s of sessions(); track s.role) {
            <li>
              <button type="button" class="session" (click)="signIn(s.email, s.role)" [disabled]="busy()">
                <span class="session__top"><span class="session__icon"><klx-icon [name]="roleIcons[s.role]" /></span><span class="session__arrow" aria-hidden="true">&#8599;</span></span>
                <span class="session__role">{{ 'roles.' + s.role | transloco }}</span>
                <span class="session__email">{{ s.email }}</span>
                <span class="session__desc">{{ 'login.roleDesc.' + s.role | transloco }}</span>
              </button>
            </li>
          }
        </ul>
      </section>

      <section class="card" aria-labelledby="other-title">
        <h2 id="other-title">{{ 'login.otherTitle' | transloco }}</h2>
        <form class="form-grid" [formGroup]="form" (ngSubmit)="submit()" novalidate>
          <div class="field">
            <label for="login-email">{{ 'login.email' | transloco }}</label>
            <input id="login-email" class="input" type="email" formControlName="email" autocomplete="username"
                   [attr.aria-invalid]="form.controls.email.invalid && form.controls.email.touched"
                   aria-describedby="login-email-error" />
            @if (form.controls.email.invalid && form.controls.email.touched) {
              <span id="login-email-error" class="error">{{ 'validation.email' | transloco }}</span>
            }
          </div>
          <div class="field">
            <label for="login-role">{{ 'login.role' | transloco }}</label>
            <select id="login-role" class="select" formControlName="role">
              @for (r of roles; track r) {
                <option [value]="r">{{ 'roles.' + r | transloco }}</option>
              }
            </select>
          </div>
          <div class="field">
            <span class="label" aria-hidden="true">&nbsp;</span>
            <button type="submit" class="btn btn--primary" [disabled]="busy()" [attr.aria-busy]="busy()">{{ 'login.submit' | transloco }}</button>
          </div>
        </form>
      </section>
    </div>
  `,
  styles: `
    .login { max-width: 1100px; display: grid; gap: var(--space-5); }
    .login-hero {
      display: flex; justify-content: space-between; align-items: center; gap: var(--space-4);
      padding: clamp(24px, 4vw, 40px); border: 1px solid var(--color-border-subtle);
      border-radius: var(--radius-lg); background: var(--color-surface);
      box-shadow: var(--shadow-1);
    }
    .login-hero h1 { margin: 0 0 var(--space-2); }
    .login-hero p { margin: 0; color: var(--color-text-secondary); }
    .login-hero .login-hero__eyebrow { margin-bottom: var(--space-2); color: var(--color-primary); font-size: var(--fs-xs); font-weight: var(--fw-bold); letter-spacing: 0.1em; text-transform: uppercase; }
    .login-hero .login-hero__detail { margin-top: var(--space-3); max-width: 55ch; }
    .login-hero__icon { display: grid; place-items: center; width: 72px; height: 72px; flex: none; border-radius: var(--radius-lg); background: var(--color-primary-soft); color: var(--color-primary); }
    .sessions { margin: 0; padding: 0; list-style: none; display: grid; gap: var(--space-3); grid-template-columns: repeat(auto-fit, minmax(min(100%, 200px), 1fr)); }
    .session {
      width: 100%; height: 100%; display: grid; align-content: start; gap: var(--space-2); text-align: left; padding: var(--space-4);
      font: inherit; color: var(--color-text-primary); background: var(--color-surface);
      border: 1px solid var(--color-border-control); border-radius: var(--radius-lg); cursor: pointer;
      transition: border-color var(--dur-fast) var(--ease-standard), box-shadow var(--dur-fast) var(--ease-standard), transform var(--dur-fast) var(--ease-standard);
      &:hover:not(:disabled) { border-color: var(--color-primary); box-shadow: var(--shadow-2); transform: translateY(-2px); }
      &:disabled { opacity: 0.65; cursor: not-allowed; }
    }
    .session__top { display: flex; align-items: start; justify-content: space-between; }
    .session__icon { display: grid; place-items: center; width: 40px; height: 40px; color: var(--color-primary); background: var(--color-primary-soft); border-radius: var(--radius-md); }
    .session__arrow { color: var(--color-text-secondary); font-size: var(--fs-lg); }
    .session__role { font-weight: var(--fw-semibold); font-size: var(--fs-lg); }
    .session__email { font-size: var(--fs-sm); color: var(--color-text-secondary); overflow-wrap: anywhere; }
    .session__desc { font-size: var(--fs-sm); color: var(--color-text-secondary); }
    @media (max-width: 600px) { .login-hero__icon { display: none; } }
    @media (prefers-reduced-motion: reduce) { .session:hover:not(:disabled) { transform: none; } }
  `,
})
export class Login implements OnInit {
  protected readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly transloco = inject(TranslocoService);

  protected readonly roles: Role[] = ['EMPLOYEE', 'MANAGER', 'TRAINING', 'FINANCE'];
  protected readonly roleIcons: Record<Role, string> = { EMPLOYEE: 'book', MANAGER: 'assign', TRAINING: 'chart', FINANCE: 'check' };
  protected readonly sessions = signal<DemoSession[]>(DEMO_PROFILES);
  protected readonly demoProfilesUnavailable = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly form = new FormGroup({
    email: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.email, Validators.maxLength(254)] }),
    role: new FormControl<Role>('EMPLOYEE', { nonNullable: true, validators: [Validators.required] }),
  });

  async ngOnInit(): Promise<void> {
    if (this.auth.isAuthenticated()) {
      await this.router.navigateByUrl(homeFor(this.auth.role()));
      return;
    }
    try {
      const profiles = await this.auth.demoSessions();
      this.sessions.set(profiles.length > 0 ? profiles : DEMO_PROFILES);
      this.demoProfilesUnavailable.set(profiles.length === 0);
    } catch {
      this.demoProfilesUnavailable.set(true);
    }
  }

  protected submit(): void {
    this.form.markAllAsTouched();
    if (this.form.valid) {
      void this.signIn(this.form.controls.email.value.trim(), this.form.controls.role.value);
    }
  }

  protected async signIn(email: string, role: Role): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await this.auth.login(email, role);
      await this.router.navigateByUrl(homeFor(role));
    } catch (e) {
      this.error.set(errorMessage(this.transloco, e));
      setTimeout(() => (document.querySelector('.alert--danger') as HTMLElement | null)?.focus());
    } finally {
      this.busy.set(false);
    }
  }
}
