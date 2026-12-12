import { TestBed } from '@angular/core/testing';

import { THEME_STORAGE_KEY, ThemeService } from './theme.service';

describe('ThemeService', () => {
  beforeEach(() => {
    localStorage.clear();
    document.documentElement.removeAttribute('data-theme');
  });

  it('defaults to system when nothing is stored', () => {
    const service = TestBed.inject(ThemeService);
    service.init();
    expect(service.mode()).toBe('system');
    expect(document.documentElement.getAttribute('data-theme')).toBe('system');
  });

  it('applies and persists an explicit choice', () => {
    const service = TestBed.inject(ThemeService);
    service.setMode('dark');
    expect(document.documentElement.getAttribute('data-theme')).toBe('dark');
    expect(localStorage.getItem(THEME_STORAGE_KEY)).toBe('dark');
  });

  it('ignores an unknown stored value', () => {
    localStorage.setItem(THEME_STORAGE_KEY, 'neon');
    const service = TestBed.inject(ThemeService);
    service.init();
    expect(service.mode()).toBe('system');
  });
});
