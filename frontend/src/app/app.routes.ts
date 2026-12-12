import { inject } from '@angular/core';
import { Router, Routes } from '@angular/router';

import { AuthService } from './core/auth/auth.service';
import { authGuard, homeFor, roleGuard } from './core/auth/guards';

/** Route guards are UX only; every endpoint enforces role and scope on the server. */
export const routes: Routes = [
  { path: 'login', loadComponent: () => import('./features/login/login').then((m) => m.Login), title: 'KLX Learning Hub' },
  {
    path: '',
    canActivate: [authGuard],
    children: [
      { path: '', pathMatch: 'full', redirectTo: () => inject(Router).parseUrl(homeFor(inject(AuthService).role())) },
      { path: 'me', canActivate: [roleGuard('EMPLOYEE')], loadComponent: () => import('./features/me/my-learning').then((m) => m.MyLearning) },
      { path: 'people/:id', canActivate: [roleGuard('MANAGER', 'TRAINING')], loadComponent: () => import('./features/me/person-profile').then((m) => m.PersonProfile) },
      { path: 'team', canActivate: [roleGuard('MANAGER')], loadComponent: () => import('./features/team/team').then((m) => m.Team) },
      { path: 'company', canActivate: [roleGuard('TRAINING')], loadComponent: () => import('./features/company/company').then((m) => m.Company) },
      { path: 'kpis', canActivate: [roleGuard('MANAGER', 'TRAINING')], loadComponent: () => import('./features/kpis/kpis').then((m) => m.KpisPage) },
      { path: 'catalogue', canActivate: [roleGuard('EMPLOYEE', 'MANAGER', 'TRAINING')], loadComponent: () => import('./features/catalogue/catalogue').then((m) => m.Catalogue) },
      { path: 'requests', canActivate: [roleGuard('EMPLOYEE')], loadComponent: () => import('./features/requests/my-requests').then((m) => m.MyRequests) },
      { path: 'approvals', canActivate: [roleGuard('MANAGER', 'TRAINING', 'FINANCE')], loadComponent: () => import('./features/requests/approvals').then((m) => m.Approvals) },
      { path: 'certifications', canActivate: [roleGuard('EMPLOYEE', 'TRAINING')], loadComponent: () => import('./features/certifications/certifications').then((m) => m.Certifications) },
      { path: 'assignments', canActivate: [roleGuard('MANAGER', 'TRAINING')], loadComponent: () => import('./features/assignments/assignments').then((m) => m.Assignments) },
      { path: 'paths', canActivate: [roleGuard('EMPLOYEE', 'MANAGER', 'TRAINING')], loadComponent: () => import('./features/paths/paths').then((m) => m.Paths) },
      { path: 'imports', canActivate: [roleGuard('TRAINING')], loadComponent: () => import('./features/imports/imports').then((m) => m.Imports) },
      { path: 'ifcam', canActivate: [roleGuard('TRAINING')], loadComponent: () => import('./features/ifcam/ifcam').then((m) => m.Ifcam) },
      { path: 'settings', canActivate: [roleGuard('TRAINING')], loadComponent: () => import('./features/settings/settings').then((m) => m.Settings) },
      { path: 'audit', loadComponent: () => import('./features/audit/audit').then((m) => m.Audit) },
      { path: 'notifications', loadComponent: () => import('./features/notifications/notifications').then((m) => m.Notifications) },
      { path: 'assistant', canActivate: [roleGuard('EMPLOYEE', 'MANAGER', 'TRAINING')], loadComponent: () => import('./features/assistant/assistant').then((m) => m.Assistant) },
      { path: 'forbidden', loadComponent: () => import('./features/errors/forbidden').then((m) => m.Forbidden) },
    ],
  },
  { path: '**', redirectTo: '' },
];
