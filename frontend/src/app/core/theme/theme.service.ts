import { DOCUMENT } from '@angular/common';
import { Injectable, inject, signal } from '@angular/core';

export type ThemeMode = 'light' | 'dark' | 'system';

export const THEME_STORAGE_KEY = 'klx.theme';
const MODES: readonly ThemeMode[] = ['light', 'dark', 'system'];

/**
 * Light / dark / system theme (DESIGN_SYSTEM.md §11.2).
 * The choice is stored in localStorage (not sensitive) and applied as data-theme on <html>;
 * "system" lets the prefers-color-scheme media query in _tokens.scss decide.
 */
@Injectable({ providedIn: 'root' })
export class ThemeService {
  private readonly document = inject(DOCUMENT);
  readonly mode = signal<ThemeMode>('system');

  init(): void {
    this.apply(this.readStored() ?? 'system', false);
  }

  setMode(mode: ThemeMode): void {
    this.apply(mode, true);
  }

  private apply(mode: ThemeMode, persist: boolean): void {
    this.mode.set(mode);
    this.document.documentElement.setAttribute('data-theme', mode);
    if (persist) {
      try {
        localStorage.setItem(THEME_STORAGE_KEY, mode);
      } catch {
        // Storage unavailable (private mode): keep the in-memory choice.
      }
    }
  }

  private readStored(): ThemeMode | null {
    try {
      const value = localStorage.getItem(THEME_STORAGE_KEY);
      return MODES.includes(value as ThemeMode) ? (value as ThemeMode) : null;
    } catch {
      return null;
    }
  }
}
