import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, throwError } from 'rxjs';

import { API_BASE } from '../api/api.service';
import { AuthService } from './auth.service';

const PUBLIC = [`${API_BASE}/auth/login`, `${API_BASE}/auth/demo-sessions`, `${API_BASE}/system/status`];

/** Adds the bearer token to API calls and ends the session when the server answers 401. */
export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const auth = inject(AuthService);
  const token = auth.token();
  const isApi = req.url.startsWith(API_BASE);
  const authed = isApi && token && !PUBLIC.includes(req.url) ? req.clone({ setHeaders: { Authorization: `Bearer ${token}` } }) : req;
  return next(authed).pipe(
    catchError((error: unknown) => {
      if (error instanceof HttpErrorResponse && error.status === 401 && isApi && !PUBLIC.includes(req.url)) {
        auth.expire();
      }
      return throwError(() => error);
    }),
  );
};
