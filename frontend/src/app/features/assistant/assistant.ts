import { Component } from '@angular/core';
import { TranslocoPipe } from '@jsverse/transloco';

import { AssistantPanel } from './assistant-panel';

@Component({
  selector: 'klx-assistant',
  imports: [TranslocoPipe, AssistantPanel],
  template: `
    <div class="page-header">
      <div>
        <h1>{{ 'assistant.title' | transloco }}</h1>
        <p>{{ 'assistant.subtitle' | transloco }}</p>
      </div>
    </div>
    <div class="alert alert--info"><p>{{ 'assistant.disclaimer' | transloco }}</p></div>
    <section class="card top">
      <klx-assistant-panel />
    </section>
  `,
  styles: `.top { margin-top: var(--space-6); max-width: 960px; }`,
})
export class Assistant {}
