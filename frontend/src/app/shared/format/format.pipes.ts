import { Pipe, PipeTransform, inject } from '@angular/core';

import { Rate } from '../../core/api/models';
import { LANGUAGE_LOCALES, LanguageService } from '../../core/i18n/language.service';

/**
 * Display formatting only (DESIGN_SYSTEM.md §14.3): the frontend never computes business values.
 * Pipes are impure so they follow runtime language changes.
 */

function locale(i18n: LanguageService): string {
  return LANGUAGE_LOCALES[i18n.language()];
}

/** Rate as a percentage with 2 decimals, or "N/A" when the denominator is zero (FD §3.4). */
@Pipe({ name: 'rate', pure: false })
export class RatePipe implements PipeTransform {
  private readonly i18n = inject(LanguageService);

  transform(rate: Rate | null | undefined, na = 'N/A'): string {
    if (!rate || rate.denominator === 0) {
      return na;
    }
    const pct = (rate.numerator * 100) / rate.denominator;
    return new Intl.NumberFormat(locale(this.i18n), { minimumFractionDigits: 2, maximumFractionDigits: 2 }).format(pct) + ' %';
  }
}

/** Hours with up to 4 decimals (FD §3.4); null means unavailable, never zero. */
@Pipe({ name: 'hours', pure: false })
export class HoursPipe implements PipeTransform {
  private readonly i18n = inject(LanguageService);

  transform(value: number | null | undefined, na = '—'): string {
    if (value === null || value === undefined) {
      return na;
    }
    return new Intl.NumberFormat(locale(this.i18n), { maximumFractionDigits: 4 }).format(value);
  }
}

@Pipe({ name: 'num', pure: false })
export class NumPipe implements PipeTransform {
  private readonly i18n = inject(LanguageService);

  transform(value: number | null | undefined, digits = 0, na = '—'): string {
    if (value === null || value === undefined) {
      return na;
    }
    return new Intl.NumberFormat(locale(this.i18n), { maximumFractionDigits: digits, minimumFractionDigits: digits }).format(value);
  }
}

/** Dates in the official dd/MM/yyyy order (dates are ISO yyyy-MM-dd from the API). */
@Pipe({ name: 'day', pure: false })
export class DayPipe implements PipeTransform {
  transform(value: string | null | undefined, na = '—'): string {
    if (!value) {
      return na;
    }
    const m = /^(\d{4})-(\d{2})-(\d{2})/.exec(value);
    return m ? `${m[3]}/${m[2]}/${m[1]}` : value;
  }
}

@Pipe({ name: 'dateTime', pure: false })
export class DateTimePipe implements PipeTransform {
  private readonly i18n = inject(LanguageService);

  transform(value: string | null | undefined): string {
    if (!value) {
      return '—';
    }
    return new Intl.DateTimeFormat(locale(this.i18n), { dateStyle: 'short', timeStyle: 'short' }).format(new Date(value));
  }
}

@Pipe({ name: 'eur', pure: false })
export class EurPipe implements PipeTransform {
  private readonly i18n = inject(LanguageService);

  transform(value: number | null | undefined): string {
    if (value === null || value === undefined) {
      return '—';
    }
    return new Intl.NumberFormat(locale(this.i18n), { style: 'currency', currency: 'EUR' }).format(value);
  }
}

export const FORMAT_PIPES = [RatePipe, HoursPipe, NumPipe, DayPipe, DateTimePipe, EurPipe] as const;
