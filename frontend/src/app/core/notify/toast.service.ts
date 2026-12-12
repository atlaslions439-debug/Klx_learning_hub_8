import { Injectable, inject, signal } from '@angular/core';
import { TranslocoService } from '@jsverse/transloco';

import { problemOf } from '../api/api.service';

export interface Toast {
  id: number;
  kind: 'success' | 'error' | 'info';
  text: string;
}

/** Non-blocking feedback (DESIGN_SYSTEM.md §5): success auto-dismisses after 8 s, errors persist. */
@Injectable({ providedIn: 'root' })
export class ToastService {
  private readonly transloco = inject(TranslocoService);
  private seq = 0;
  readonly toasts = signal<Toast[]>([]);

  success(key: string, params?: Record<string, unknown>): void {
    this.push('success', this.transloco.translate(key, params));
  }

  info(key: string, params?: Record<string, unknown>): void {
    this.push('info', this.transloco.translate(key, params));
  }

  /** Shows the translated message for the server's stable problem code. */
  error(err: unknown): void {
    this.push('error', errorMessage(this.transloco, err));
  }

  dismiss(id: number): void {
    this.toasts.update((list) => list.filter((t) => t.id !== id));
  }

  private push(kind: Toast['kind'], text: string): void {
    const id = ++this.seq;
    this.toasts.update((list) => [...list, { id, kind, text }]);
    if (kind !== 'error') {
      setTimeout(() => this.dismiss(id), 8000);
    }
  }
}

export function errorMessage(transloco: TranslocoService, err: unknown): string {
  const p = problemOf(err);
  const key = `errors.${p.code ?? 'error.unexpected'}`;
  const text = transloco.translate(key);
  return text === key ? (p.detail ?? transloco.translate('errors.error.unexpected')) : text;
}
