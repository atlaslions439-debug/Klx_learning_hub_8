import { Pipe, PipeTransform } from '@angular/core';
import { ReactiveFormsModule } from '@angular/forms';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { TranslocoService } from '@jsverse/transloco';

import { AuthService } from '../../core/auth/auth.service';
import { NavIcon } from '../../core/layout/nav-icon';
import { Login } from './login';

@Pipe({ name: 'transloco', standalone: true })
class TestTranslocoPipe implements PipeTransform {
  transform(key: string): string {
    return key;
  }
}

describe('Login', () => {
  const auth = {
    sessionExpired: () => false,
    isAuthenticated: () => false,
    role: () => null,
    demoSessions: vi.fn(),
    login: vi.fn(),
  };
  const router = { navigateByUrl: vi.fn() };

  beforeEach(async () => {
    auth.demoSessions.mockRejectedValue(new Error('Backend unavailable'));
    auth.login.mockResolvedValue(undefined);
    router.navigateByUrl.mockResolvedValue(true);

    await TestBed.configureTestingModule({ imports: [Login] })
      .overrideComponent(Login, { set: { imports: [ReactiveFormsModule, TestTranslocoPipe, NavIcon] } })
      .overrideProvider(AuthService, { useValue: auth })
      .overrideProvider(Router, { useValue: router })
      .overrideProvider(TranslocoService, { useValue: { translate: (key: string) => key } })
      .compileComponents();
  });

  afterEach(() => {
    vi.clearAllMocks();
  });

  it('shows all demo profiles when the backend profile list cannot be loaded', async () => {
    const fixture = TestBed.createComponent(Login);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const buttons = fixture.nativeElement.querySelectorAll('.session');
    expect(buttons).toHaveLength(4);
    expect(fixture.nativeElement.textContent).toContain('login.demoOffline');
  });

  it('signs in with the selected profile after one click', async () => {
    const fixture = TestBed.createComponent(Login);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const managerButton = fixture.nativeElement.querySelectorAll('.session').item(1);
    managerButton?.click();
    await fixture.whenStable();

    expect(auth.login).toHaveBeenCalledWith('adriana.ramos.01875@example.invalid', 'MANAGER');
    expect(router.navigateByUrl).toHaveBeenCalledWith('/team');
  });
});
