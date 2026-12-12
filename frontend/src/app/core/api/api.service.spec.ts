import { HttpErrorResponse } from '@angular/common/http';

import { problemOf } from './api.service';

describe('problemOf', () => {
  it.each([502, 503, 504])('identifies HTTP %s as an unavailable backend', (status) => {
    expect(problemOf(new HttpErrorResponse({ status })).code).toBe('error.backend_unavailable');
  });
});
