import { Component } from '@angular/core';

import { Shell } from './core/layout/shell';

@Component({
  selector: 'klx-root',
  imports: [Shell],
  template: '<klx-shell />',
})
export class App {}
