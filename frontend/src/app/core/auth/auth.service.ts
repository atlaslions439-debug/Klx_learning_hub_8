import { HttpClient } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { firstValueFrom } from 'rxjs';

import { API_BASE } from '../api/api.service';
import { DemoSession, LoginResponse, Me, Role } from '../api/models';

/**
 * Demo-role session (FD §3.9, ADR-03): one selected role per session, never combined.
 * The token is kept in memory only (DESIGN_SYSTEM.md §14.3); a reload returns to the login page.
 * Showing or hiding UI by role is convenience only: the API enforces every permission.
 */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);

  private readonly tokenSignal = signal<string | null>(null);
  readonly me = signal<Me | null>(null);
  readonly expiresAt = signal<number | null>(null);
  readonly sessionExpired = signal(false);

  readonly isAuthenticated = computed(() => this.tokenSignal() !== null && this.me() !== null);
  readonly role = computed<Role | null>(() => this.me()?.role ?? null);

  token(): string | null {
    return this.tokenSignal();
  }

  demoSessions(): Promise<DemoSession[]> {
    return firstValueFrom(this.http.get<DemoSession[]>(`${API_BASE}/auth/demo-sessions`));
  }

  async login(email: string, role: Role): Promise<void> {
    const res = await firstValueFrom(this.http.post<LoginResponse>(`${API_BASE}/auth/login`, { email, role }));
    this.tokenSignal.set(res.token);
    this.expiresAt.set(Date.parse(res.expiresAt));
    this.sessionExpired.set(false);
    this.me.set(await firstValueFrom(this.http.get<Me>(`${API_BASE}/me`)));
  }

  async extend(): Promise<void> {
    const res = await firstValueFrom(this.http.post<LoginResponse>(`${API_BASE}/auth/extend`, {}));
    this.tokenSignal.set(res.token);
    this.expiresAt.set(Date.parse(res.expiresAt));
  }

  async logout(): Promise<void> {
    if (this.tokenSignal()) {
      try {
        await firstValueFrom(this.http.post(`${API_BASE}/auth/logout`, {}));
      } catch {
        // The token is dropped locally either way.
      }
    }
    this.clear();
    await this.router.navigateByUrl('/login');
  }

  /** Called on 401: the server no longer accepts the token. */
  expire(): void {
    if (this.tokenSignal()) {
      this.clear();
      this.sessionExpired.set(true);
      void this.router.navigateByUrl('/login');
    }
  }

  private clear(): void {
    this.tokenSignal.set(null);
    this.me.set(null);
    this.expiresAt.set(null);
  }
}
