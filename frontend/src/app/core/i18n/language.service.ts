import { LiveAnnouncer } from '@angular/cdk/a11y';
import { DOCUMENT } from '@angular/common';
import { Injectable, inject, signal } from '@angular/core';
import { TranslocoService } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

export type AppLanguage = 'en' | 'fr' | 'pt';

export const LANGUAGE_STORAGE_KEY = 'klx.lang';
export const SUPPORTED_LANGUAGES: readonly AppLanguage[] = ['en', 'fr', 'pt'];

/** Native names, shown in the selector whatever the current UI language. */
export const LANGUAGE_NAMES: Record<AppLanguage, string> = {
  en: 'English',
  fr: 'Français',
  pt: 'Português',
};

/** Locale used for dates/numbers; en-GB keeps the official dd/MM/yyyy order. */
export const LANGUAGE_LOCALES: Record<AppLanguage, string> = {
  en: 'en-GB',
  fr: 'fr-FR',
  pt: 'pt-PT',
};

/**
 * Runtime language switching (DESIGN_SYSTEM.md §11.1): immediate, persisted,
 * updates <html lang> and announces the change to screen readers.
 */
@Injectable({ providedIn: 'root' })
export class LanguageService {
  private readonly document = inject(DOCUMENT);
  private readonly transloco = inject(TranslocoService);
  private readonly announcer = inject(LiveAnnouncer);

  readonly language = signal<AppLanguage>('en');

  /** Picks the stored choice, else the browser language, else English. */
  async init(): Promise<void> {
    await this.apply(this.readStored() ?? this.fromBrowser() ?? 'en', false);
  }

  async setLanguage(lang: AppLanguage): Promise<void> {
    await this.apply(lang, true);
    const message = this.transloco.translate('shell.language.changed', { language: LANGUAGE_NAMES[lang] });
    void this.announcer.announce(message, 'polite');
  }

  private async apply(lang: AppLanguage, persist: boolean): Promise<void> {
    await firstValueFrom(this.transloco.load(lang));
    this.transloco.setActiveLang(lang);
    this.language.set(lang);
    this.document.documentElement.lang = lang;
    if (persist) {
      try {
        localStorage.setItem(LANGUAGE_STORAGE_KEY, lang);
      } catch {
        // Storage unavailable: keep the in-memory choice.
      }
    }
  }

  private readStored(): AppLanguage | null {
    try {
      return asLanguage(localStorage.getItem(LANGUAGE_STORAGE_KEY));
    } catch {
      return null;
    }
  }

  private fromBrowser(): AppLanguage | null {
    const nav = this.document.defaultView?.navigator;
    for (const tag of nav?.languages ?? [nav?.language ?? '']) {
      const lang = asLanguage(tag.slice(0, 2).toLowerCase());
      if (lang) {
        return lang;
      }
    }
    return null;
  }
}

function asLanguage(value: string | null): AppLanguage | null {
  return SUPPORTED_LANGUAGES.includes(value as AppLanguage) ? (value as AppLanguage) : null;
}
