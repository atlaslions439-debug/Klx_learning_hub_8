import { LiveAnnouncer } from '@angular/cdk/a11y';
import { DOCUMENT, JsonPipe } from '@angular/common';
import { Component, OnDestroy, OnInit, inject, input, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';

import { ApiService } from '../../core/api/api.service';
import { AssistantAnswer, AssistantPageContext } from '../../core/api/models';
import { LANGUAGE_LOCALES, LanguageService } from '../../core/i18n/language.service';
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

interface RecognitionResult {
  readonly isFinal: boolean;
  readonly 0: { readonly transcript: string };
}

interface RecognitionEvent extends Event {
  readonly resultIndex: number;
  readonly results: ArrayLike<RecognitionResult>;
}

interface RecognitionErrorEvent extends Event {
  readonly error: string;
}

interface Recognition {
  lang: string;
  continuous: boolean;
  interimResults: boolean;
  onresult: ((event: RecognitionEvent) => void) | null;
  onerror: ((event: RecognitionErrorEvent) => void) | null;
  onend: (() => void) | null;
  start(): void;
  stop(): void;
  abort(): void;
}

type SpeechWindow = Window & {
  SpeechRecognition?: new () => Recognition;
  webkitSpeechRecognition?: new () => Recognition;
  SpeechSynthesisUtterance?: typeof SpeechSynthesisUtterance;
};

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
            <button type="button" class="btn btn--small voice-play" [disabled]="!playbackSupported"
                    [attr.aria-label]="(playing() === 'question-' + $index ? 'assistant.voice.stopQuestion' : 'assistant.voice.playQuestion') | transloco: { number: $index + 1 }"
                    (click)="togglePlayback('question-' + $index, t.question)">
              {{ (playing() === 'question-' + $index ? 'assistant.voice.stop' : 'assistant.voice.listen') | transloco }}
            </button>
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
                <button type="button" class="btn btn--small voice-play" [disabled]="!playbackSupported"
                        [attr.aria-label]="(playing() === 'answer-' + $index ? 'assistant.voice.stopAnswer' : 'assistant.voice.playAnswer') | transloco: { number: $index + 1 }"
                        (click)="togglePlayback('answer-' + $index, a.text)">
                  {{ (playing() === 'answer-' + $index ? 'assistant.voice.stop' : 'assistant.voice.listen') | transloco }}
                </button>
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
              <button type="button" class="btn btn--small voice-play" [disabled]="!playbackSupported"
                      [attr.aria-label]="(playing() === 'error-' + $index ? 'assistant.voice.stopAnswer' : 'assistant.voice.playAnswer') | transloco: { number: $index + 1 }"
                      (click)="togglePlayback('error-' + $index, t.error)">
                {{ (playing() === 'error-' + $index ? 'assistant.voice.stop' : 'assistant.voice.listen') | transloco }}
              </button>
            } @else {
              <p class="muted small" aria-busy="true">{{ 'assistant.thinking' | transloco }}</p>
            }
          </li>
        }
      </ol>

      @if (suggestions().length) {
        <div class="suggestions" role="group" [attr.aria-label]="'assistant.suggestions' | transloco">
          @for (s of suggestions(); track s) {
            <button type="button" class="btn btn--small" (click)="ask(s)" [disabled]="busy()">{{ s }}</button>
          }
        </div>
      }

      <div class="voice-controls">
        <p class="hint">{{ 'assistant.voice.privacy' | transloco }}</p>
        <button type="button" class="btn btn--small" [disabled]="!recognitionSupported || busy()"
                [attr.aria-pressed]="listening()" (click)="toggleDictation()">
          {{ (listening() ? 'assistant.voice.stopDictation' : 'assistant.voice.startDictation') | transloco }}
        </button>
        @if (!recognitionSupported) {
          <p class="hint">{{ 'assistant.voice.dictationUnsupported' | transloco }}</p>
        }
        @if (!playbackSupported) {
          <p class="hint">{{ 'assistant.voice.playbackUnsupported' | transloco }}</p>
        }
        @if (listening()) {
          <p role="status" class="hint">{{ 'assistant.voice.listening' | transloco }}</p>
        }
        @if (interimTranscript()) {
          <p class="hint">{{ 'assistant.voice.preview' | transloco }} {{ interimTranscript() }}</p>
        }
        @if (voiceError()) {
          <p role="alert" class="error">{{ voiceError() | transloco }}</p>
        }
      </div>
      <form class="ask" (submit)="$event.preventDefault(); submit()">
        <div class="field">
          <label [for]="inputId">{{ 'assistant.question' | transloco }}</label>
          <textarea [id]="inputId" class="textarea" rows="2" maxlength="1000" [formControl]="question"
                    (keydown.enter)="onEnter($event)" aria-describedby="assistant-hint"></textarea>
          <span id="assistant-hint" class="hint">{{ 'assistant.hint' | transloco }}</span>
        </div>
        <button type="submit" class="btn btn--primary" [disabled]="busy() || listening() || question.invalid" [attr.aria-busy]="busy()">{{ 'assistant.ask' | transloco }}</button>
      </form>
    </div>
  `,
  styles: `
    .panel { display: grid; gap: var(--space-4); }
    .turns { margin: 0; padding: 0; list-style: none; display: grid; gap: var(--space-4); }
    .q { margin: 0 0 var(--space-2); justify-self: end; max-width: 90%; padding: var(--space-3) var(--space-4); background: var(--color-primary-soft); border-radius: var(--radius-lg) var(--radius-lg) var(--radius-sm) var(--radius-lg); overflow-wrap: anywhere; }
    .turn { display: grid; }
    .voice-play { justify-self: start; margin-bottom: var(--space-2); }
    .voice-controls { padding: var(--space-3); border: 1px solid var(--color-border-subtle); border-radius: var(--radius-md); background: var(--color-surface); }
    .voice-controls p { margin: 0 0 var(--space-2); }
    .voice-controls .hint { color: var(--color-text-secondary); font-size: var(--fs-sm); }
    .voice-controls .error { color: var(--color-danger); font-size: var(--fs-sm); }
    .answer { padding: var(--space-4); border-left: 4px solid var(--color-border-control); background: var(--color-surface-subtle); border-radius: var(--radius-sm) var(--radius-lg) var(--radius-lg) var(--radius-lg); overflow-wrap: anywhere; }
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
export class AssistantPanel implements OnInit, OnDestroy {
  readonly preset = input<string | null>(null);
  readonly compact = input(false);
  readonly pageContext = input<AssistantPageContext>('GENERAL');

  private readonly api = inject(ApiService);
  private readonly i18n = inject(LanguageService);
  private readonly transloco = inject(TranslocoService);
  private readonly announcer = inject(LiveAnnouncer);
  private readonly speechWindow: SpeechWindow | null = inject(DOCUMENT).defaultView;
  private recognition: Recognition | null = null;
  private utterance: SpeechSynthesisUtterance | null = null;
  protected readonly recognitionSupported = !!(this.speechWindow?.SpeechRecognition ?? this.speechWindow?.webkitSpeechRecognition);
  protected readonly playbackSupported = !!(this.speechWindow?.speechSynthesis && this.speechWindow?.SpeechSynthesisUtterance);
  protected readonly listening = signal(false);
  protected readonly interimTranscript = signal('');
  protected readonly voiceError = signal<string | null>(null);
  protected readonly playing = signal<string | null>(null);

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

  ngOnDestroy(): void {
    this.abortDictation();
    this.stopPlayback();
  }

  protected toggleDictation(): void {
    if (this.listening()) {
      this.recognition?.stop();
      return;
    }
    const Constructor = this.speechWindow?.SpeechRecognition ?? this.speechWindow?.webkitSpeechRecognition;
    if (!Constructor) return;
    this.voiceError.set(null);
    this.interimTranscript.set('');
    const recognition = new Constructor();
    this.recognition = recognition;
    recognition.lang = LANGUAGE_LOCALES[this.i18n.language()];
    recognition.continuous = true;
    recognition.interimResults = true;
    recognition.onresult = (event) => {
      let interim = '';
      for (let i = event.resultIndex; i < event.results.length; i++) {
        const result = event.results[i];
        if (result.isFinal) {
          const current = this.question.value;
          const separator = current && !/\s$/.test(current) ? ' ' : '';
          const text = `${current}${separator}${result[0].transcript.trim()}`;
          if (text.length > 1000) this.voiceError.set('assistant.voice.limit');
          this.question.setValue(text.slice(0, 1000));
          this.question.markAsDirty();
        } else {
          interim += result[0].transcript;
        }
      }
      this.interimTranscript.set(interim);
    };
    recognition.onerror = (event) => {
      this.voiceError.set(event.error === 'not-allowed' || event.error === 'service-not-allowed'
        ? 'assistant.voice.permissionDenied' : 'assistant.voice.recognitionError');
    };
    recognition.onend = () => {
      if (this.recognition === recognition) {
        this.recognition = null;
        this.listening.set(false);
        this.interimTranscript.set('');
      }
    };
    try {
      this.listening.set(true);
      recognition.start();
    } catch {
      this.recognition = null;
      this.listening.set(false);
      this.voiceError.set('assistant.voice.recognitionError');
    }
  }

  protected togglePlayback(id: string, text: string): void {
    if (this.playing() === id) {
      this.stopPlayback();
      return;
    }
    const synth = this.speechWindow?.speechSynthesis;
    const Utterance = this.speechWindow?.SpeechSynthesisUtterance;
    if (!synth || !Utterance) return;
    this.stopPlayback();
    this.voiceError.set(null);
    const utterance = new Utterance(text);
    utterance.lang = LANGUAGE_LOCALES[this.i18n.language()];
    this.utterance = utterance;
    utterance.onend = () => {
      if (this.utterance === utterance) {
        this.utterance = null;
        this.playing.set(null);
      }
    };
    utterance.onerror = () => {
      if (this.utterance === utterance) {
        this.utterance = null;
        this.playing.set(null);
        this.voiceError.set('assistant.voice.playbackError');
      }
    };
    try {
      this.playing.set(id);
      synth.speak(utterance);
    } catch {
      this.utterance = null;
      this.playing.set(null);
      this.voiceError.set('assistant.voice.playbackError');
    }
  }

  private stopPlayback(): void {
    if (this.utterance) {
      this.utterance = null;
      this.speechWindow?.speechSynthesis.cancel();
    }
    this.playing.set(null);
  }

  private abortDictation(): void {
    const recognition = this.recognition;
    this.recognition = null;
    if (recognition) {
      recognition.onresult = null;
      recognition.onerror = null;
      recognition.onend = null;
      recognition.abort();
    }
    this.listening.set(false);
    this.interimTranscript.set('');
  }

  protected submit(): void {
    if (this.question.valid && !this.listening()) {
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
    this.abortDictation();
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
