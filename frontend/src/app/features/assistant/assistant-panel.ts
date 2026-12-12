import { LiveAnnouncer } from '@angular/cdk/a11y';
import { JsonPipe } from '@angular/common';
import { Component, OnInit, inject, input, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';

import { ApiService } from '../../core/api/api.service';
import { AssistantAnswer, AssistantPageContext } from '../../core/api/models';
import { LanguageService } from '../../core/i18n/language.service';
import { errorMessage } from '../../core/notify/toast.service';
import { DayPipe } from '../../shared/format/format.pipes';

interface Turn {
  question: string;
  answer?: AssistantAnswer;
  answerSegments?: AnswerSegment[];
  error?: string;
}

interface AnswerSegment {
  text: string;
  url?: string;
}

/**
 * Role-aware assistant (FD §2.12, AT12). Answers come from the deterministic services; an optional model only
 * rephrases them. Every answer states its source ("AI-generated" vs "Rule-based") and lists its verified figures.
 * Text is rendered as text, never as HTML.
 */
@Component({
  selector: 'klx-assistant-panel',
  imports: [ReactiveFormsModule, TranslocoPipe, DayPipe, JsonPipe],
  template: `
    <div class="panel">
      <ol class="turns" [attr.aria-label]="'assistant.conversation' | transloco">
        @for (t of turns(); track $index) {
          <li class="turn">
            <p class="q"><span class="visually-hidden">{{ 'assistant.you' | transloco }}: </span>{{ t.question }}</p>
            @if (t.answer; as a) {
              <article class="answer" [class.answer--refused]="a.refused" [class.answer--ai]="a.source === 'AI'">
                <header class="answer__head">
                  @if (a.refused) {
                    <span class="tag">🔒 {{ 'assistant.refused' | transloco }}</span>
                  } @else if (a.source === 'AI') {
                    <span class="tag tag--ai">{{ 'assistant.aiGenerated' | transloco }}</span>
                  } @else {
                    <span class="tag">{{ 'assistant.ruleBased' | transloco }}</span>
                  }
                  <span class="muted small">{{ 'context.referenceDate' | transloco }} {{ a.referenceDate | day }} · {{ 'assistant.scope.' + a.scope | transloco }}</span>
                </header>
                <p class="answer__text">
                  @for (segment of t.answerSegments ?? []; track $index) {
                    @if (segment.url) {
                      <a [href]="segment.url" target="_blank" rel="noopener noreferrer"
                         [attr.aria-label]="'assistant.openCourseLink' | transloco: { url: segment.text }">{{ segment.text }}</a>
                    } @else {
                      {{ segment.text }}
                    }
                  }
                </p>
                @if (a.injectionDetected) {
                  <p class="small muted">{{ 'assistant.injectionFlag' | transloco }}</p>
                }
                @if (!a.refused && a.source === 'RULES' && a.aiConfigured && a.aiRejectedReason) {
                  <p class="small muted">{{ 'assistant.aiFallback' | transloco }} ({{ a.aiRejectedReason }})</p>
                }
                @if (!a.refused && !a.aiConfigured && a.intent !== 'UNSUPPORTED') {
                  <p class="small muted">{{ 'assistant.noAiConfigured' | transloco }}</p>
                }
                @if (a.facts.length > 0) {
                  <details class="facts">
                    <summary>{{ 'assistant.verifiedFigures' | transloco: { count: a.facts.length } }}</summary>
                    <table class="data">
                      <thead><tr><th scope="col">{{ 'assistant.fact' | transloco }}</th><th scope="col">{{ 'assistant.value' | transloco }}</th></tr></thead>
                      <tbody>
                        @for (f of a.facts; track $index) {
                          <tr><td>{{ f.key }}</td><td><code>{{ f.value | json }}</code></td></tr>
                        }
                      </tbody>
                    </table>
                  </details>
                }
              </article>
            } @else if (t.error) {
              <div class="alert alert--danger" role="alert"><p>{{ t.error }}</p></div>
            } @else {
              <p class="muted small" aria-busy="true">{{ 'assistant.thinking' | transloco }}</p>
            }
          </li>
        }
      </ol>

      @if (!compact() && suggestions().length) {
        <div class="suggestions" role="group" [attr.aria-label]="'assistant.suggestions' | transloco">
          @for (s of suggestions(); track s) {
            <button type="button" class="btn btn--small" (click)="ask(s)" [disabled]="busy()">{{ s }}</button>
          }
        </div>
      }

      <form class="ask" (submit)="$event.preventDefault(); submit()">
        <div class="field">
          <label [for]="inputId">{{ 'assistant.question' | transloco }}</label>
          <textarea [id]="inputId" class="textarea" rows="2" maxlength="1000" [formControl]="question"
                    (keydown.enter)="onEnter($event)" aria-describedby="assistant-hint"></textarea>
          <span id="assistant-hint" class="hint">{{ 'assistant.hint' | transloco }}</span>
        </div>
        <button type="submit" class="btn btn--primary" [disabled]="busy() || question.invalid" [attr.aria-busy]="busy()">{{ 'assistant.ask' | transloco }}</button>
      </form>
    </div>
  `,
  styles: `
    .panel { display: grid; gap: var(--space-4); }
    .turns { margin: 0; padding: 0; list-style: none; display: grid; gap: var(--space-4); }
    .q { margin: 0 0 var(--space-2); justify-self: end; padding: var(--space-2) var(--space-3); background: var(--color-primary-soft); border-radius: var(--radius-md); }
    .turn { display: grid; }
    .answer { padding: var(--space-3) var(--space-4); border-left: 4px solid var(--color-border-control); background: var(--color-surface-subtle); border-radius: var(--radius-md); }
    .answer--ai { border-left-color: var(--color-ai); }
    .answer--refused { border-left-color: var(--color-neutral); }
    .answer__head { display: flex; flex-wrap: wrap; gap: var(--space-2) var(--space-3); align-items: center; margin-bottom: var(--space-2); }
    .answer__text { white-space: pre-line; margin: 0 0 var(--space-2); }
    .answer__text a { text-decoration: underline; }
    .facts summary { cursor: pointer; font-size: var(--fs-sm); color: var(--color-primary); }
    .facts code { font-size: var(--fs-xs); white-space: pre-wrap; overflow-wrap: anywhere; }
    .suggestions { display: flex; flex-wrap: wrap; gap: var(--space-2); }
    .ask { display: grid; grid-template-columns: 1fr auto; gap: var(--space-3); align-items: end; }
    @media (max-width: 600px) { .ask { grid-template-columns: 1fr; } }
  `,
})
export class AssistantPanel implements OnInit {
  readonly preset = input<string | null>(null);
  readonly compact = input(false);
  readonly pageContext = input<AssistantPageContext>('GENERAL');

  private readonly api = inject(ApiService);
  private readonly i18n = inject(LanguageService);
  private readonly transloco = inject(TranslocoService);
  private readonly announcer = inject(LiveAnnouncer);

  private static seq = 0;
  protected readonly inputId = `assistant-q-${++AssistantPanel.seq}`;
  protected readonly turns = signal<Turn[]>([]);
  protected readonly suggestions = signal<string[]>([]);
  protected readonly busy = signal(false);
  protected readonly question = new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(1000)] });

  ngOnInit(): void {
    const preset = this.preset();
    if (preset) {
      this.question.setValue(preset);
    } else {
      void this.loadSuggestions();
    }
  }

  protected submit(): void {
    if (this.question.valid) {
      void this.ask(this.question.value.trim());
    }
  }

  protected onEnter(event: Event): void {
    const e = event as KeyboardEvent;
    if (!e.shiftKey) {
      e.preventDefault();
      this.submit();
    }
  }

  async ask(text: string): Promise<void> {
    if (!text || this.busy()) {
      return;
    }
    this.busy.set(true);
    const index = this.turns().length;
    this.turns.update((t) => [...t, { question: text }]);
    this.question.setValue('');
    try {
      const answer = await this.api.post<AssistantAnswer>('/assistant/ask', {
        question: text,
        language: this.i18n.language(),
        pageContext: this.pageContext(),
      });
      this.turns.update((t) => t.map((turn, i) => (i === index
        ? { ...turn, answer, answerSegments: assistantAnswerSegments(answer.text) }
        : turn)));
      if (answer.suggestions.length) {
        this.suggestions.set(answer.suggestions);
      }
      void this.announcer.announce(this.transloco.translate('assistant.answerReady'), 'polite');
    } catch (e) {
      const error = errorMessage(this.transloco, e);
      this.turns.update((t) => t.map((turn, i) => (i === index ? { ...turn, error } : turn)));
    } finally {
      this.busy.set(false);
    }
  }

  private async loadSuggestions(): Promise<void> {
    try {
      this.suggestions.set(await this.api.get<string[]>('/assistant/suggestions', { language: this.i18n.language() }));
    } catch {
      // Suggestions are optional.
    }
  }
}

export function assistantAnswerSegments(text: string): AnswerSegment[] {
  const segments: AnswerSegment[] = [];
  const pattern = /https:\/\/[^\s<>\"']+/gi;
  let cursor = 0;
  for (const match of text.matchAll(pattern)) {
    const rawUrl = match[0];
    const url = rawUrl.replace(/[.,;!?)]*$/, '');
    const start = match.index ?? 0;
    if (!isSupportedProviderUrl(url)) {
      continue;
    }
    if (start > cursor) {
      segments.push({ text: text.slice(cursor, start) });
    }
    segments.push({ text: url, url });
    const trailingText = rawUrl.slice(url.length);
    if (trailingText) {
      segments.push({ text: trailingText });
    }
    cursor = start + rawUrl.length;
  }
  if (cursor < text.length) {
    segments.push({ text: text.slice(cursor) });
  }
  return segments;
}

function isSupportedProviderUrl(value: string): boolean {
  try {
    const host = new URL(value).hostname.toLowerCase();
    return ['linkedin.com', 'pluralsight.com', 'coursera.org']
      .some((domain) => host === domain || host.endsWith(`.${domain}`));
  } catch {
    return false;
  }
}
