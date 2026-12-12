import { Role } from '../api/models';

export interface NavItem {
  path: string;
  labelKey: string;
  icon: string;
  roles: Role[];
}

/** Role-based navigation (DESIGN_SYSTEM.md §6). Only entries for the session's role are rendered. */
export const NAV_ITEMS: NavItem[] = [
  { path: '/me', labelKey: 'nav.myLearning', icon: 'home', roles: ['EMPLOYEE'] },
  { path: '/team', labelKey: 'nav.myTeam', icon: 'home', roles: ['MANAGER'] },
  { path: '/company', labelKey: 'nav.company', icon: 'home', roles: ['TRAINING'] },
  { path: '/catalogue', labelKey: 'nav.catalogue', icon: 'book', roles: ['EMPLOYEE', 'MANAGER', 'TRAINING'] },
  { path: '/requests', labelKey: 'nav.myRequests', icon: 'send', roles: ['EMPLOYEE'] },
  { path: '/certifications', labelKey: 'nav.certifications', icon: 'badge', roles: ['EMPLOYEE', 'TRAINING'] },
  { path: '/paths', labelKey: 'nav.paths', icon: 'route', roles: ['EMPLOYEE', 'MANAGER', 'TRAINING'] },
  { path: '/approvals', labelKey: 'nav.approvals', icon: 'check', roles: ['MANAGER', 'TRAINING', 'FINANCE'] },
  { path: '/assignments', labelKey: 'nav.assignments', icon: 'assign', roles: ['MANAGER', 'TRAINING'] },
  { path: '/kpis', labelKey: 'nav.kpis', icon: 'chart', roles: ['MANAGER', 'TRAINING'] },
  { path: '/imports', labelKey: 'nav.imports', icon: 'upload', roles: ['TRAINING'] },
  { path: '/ifcam', labelKey: 'nav.ifcam', icon: 'sync', roles: ['TRAINING'] },
  { path: '/settings', labelKey: 'nav.settings', icon: 'settings', roles: ['TRAINING'] },
  { path: '/audit', labelKey: 'nav.audit', icon: 'history', roles: ['EMPLOYEE', 'MANAGER', 'TRAINING', 'FINANCE'] },
  { path: '/assistant', labelKey: 'nav.assistant', icon: 'spark', roles: ['EMPLOYEE', 'MANAGER', 'TRAINING'] },
];

export function navFor(role: Role | null): NavItem[] {
  return role ? NAV_ITEMS.filter((i) => i.roles.includes(role)) : [];
}
