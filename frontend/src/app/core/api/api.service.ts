import { HttpClient, HttpErrorResponse, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, firstValueFrom } from 'rxjs';

import { ProblemDetail } from './models';

export const API_BASE = '/api/v1';

type Query = Record<string, string | number | boolean | null | undefined>;

/** Thin typed wrapper over HttpClient; the auth interceptor adds the session token. */
@Injectable({ providedIn: 'root' })
export class ApiService {
  private readonly http = inject(HttpClient);

  get<T>(path: string, query?: Query): Promise<T> {
    return firstValueFrom(this.http.get<T>(API_BASE + path, { params: toParams(query) }));
  }

  get$<T>(path: string, query?: Query): Observable<T> {
    return this.http.get<T>(API_BASE + path, { params: toParams(query) });
  }

  post<T>(path: string, body: unknown = {}): Promise<T> {
    return firstValueFrom(this.http.post<T>(API_BASE + path, body));
  }

  put<T>(path: string, body: unknown): Promise<T> {
    return firstValueFrom(this.http.put<T>(API_BASE + path, body));
  }

  delete<T>(path: string): Promise<T> {
    return firstValueFrom(this.http.delete<T>(API_BASE + path));
  }

  upload<T>(path: string, file: File): Promise<T> {
    const form = new FormData();
    form.append('file', file, file.name);
    return firstValueFrom(this.http.post<T>(API_BASE + path, form));
  }

  /** Downloads an authenticated file (the browser cannot add the bearer token to a plain link). */
  async download(path: string, fallbackName: string): Promise<void> {
    const response = await firstValueFrom(this.http.get(API_BASE + path, { observe: 'response', responseType: 'blob' }));
    const disposition = response.headers.get('Content-Disposition') ?? '';
    const name = /filename="([^"]+)"/.exec(disposition)?.[1] ?? fallbackName;
    const url = URL.createObjectURL(response.body as Blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = name;
    a.rel = 'noopener';
    a.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  }
}

function toParams(query?: Query): HttpParams {
  let params = new HttpParams();
  for (const [k, v] of Object.entries(query ?? {})) {
    if (v !== null && v !== undefined && v !== '') {
      params = params.set(k, String(v));
    }
  }
  return params;
}

/** Extracts the stable problem code (e.g. "error.forbidden") used for translated messages. */
export function problemOf(error: unknown): ProblemDetail {
  if (error instanceof HttpErrorResponse) {
    const body = (error.error ?? {}) as ProblemDetail;
    const code = body.code
      ?? (error.status === 0
        ? 'error.network'
        : [502, 503, 504].includes(error.status)
          ? 'error.backend_unavailable'
          : 'error.unexpected');
    return { ...body, status: error.status, code };
  }
  return { status: 0, code: 'error.unexpected' };
}
