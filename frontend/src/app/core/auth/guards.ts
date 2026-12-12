import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';

import { Role } from '../api/models';
import { AuthService } from './auth.service';

/** UX only: sends signed-out users to the login page. The API remains the authority. */
export const authGuard: CanActivateFn = () => {
  const auth = inject(AuthService);
  return auth.isAuthenticated() ? true : inject(Router).createUrlTree(['/login']);
};

/** UX only: hides routes that the session's single role cannot use (the API still returns 403). */
export function roleGuard(...roles: Role[]): CanActivateFn {
  return () => {
    const auth = inject(AuthService);
    const role = auth.role();
    if (!role) {
      return inject(Router).createUrlTree(['/login']);
    }
    return roles.includes(role) ? true : inject(Router).createUrlTree(['/forbidden']);
  };
}

/** Each role lands on its own home page (DESIGN_SYSTEM.md §6). */
export function homeFor(role: Role | null): string {
  switch (role) {
    case 'EMPLOYEE':
      return '/me';
    case 'MANAGER':
      return '/team';
    case 'TRAINING':
      return '/company';
    case 'FINANCE':
      return '/approvals';
    default:
      return '/login';
  }
}
