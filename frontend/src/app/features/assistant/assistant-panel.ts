import { LiveAnnouncer } from '@angular/cdk/a11y';
import { DOCUMENT, JsonPipe } from '@angular/common';
import { Component, OnDestroy, OnInit, computed, inject, input, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';

import { ApiService, problemOf } from '../../core/api/api.service';
import { AssistantAnswer, AssistantPageContext } from '../../core/api/models';
import { LANGUAGE_LOCALES, LanguageService } from '../../core/i18n/language.service';
import { errorMessage } from '../../core/notify/toast.service';
import { DayPipe } from '../../shared/format/format.pipes';

interface Turn {
  question: string;
  answer?: AssistantAnswer;
  onlineAnswer?: { text: string; model: string };
  answerSegments?: AnswerSegment[];
  error?: string;
}

interface Conversation {
  id: string;
  createdAt: string;
}

interface SavedTurn {
  question: string;
  answer: AssistantAnswer;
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
      <div class="agent-identity">
        <img src="agent-logo.svg" alt="" width="48" height="48" />
        <div><strong>Klx_agent</strong><span>{{ 'assistant.agentDescription' | transloco }}</span></div>
      </div>
      <div class="mode-switch" role="group" [attr.aria-label]="'assistant.mode.label' | transloco">
        <button type="button" [class.selected]="mode() === 'workspace'" [attr.aria-pressed]="mode() === 'workspace'"
                [disabled]="busy() || loadingHistory() || listening()" (click)="switchMode('workspace')">
          {{ 'assistant.mode.workspace' | transloco }}
        </button>
        <button type="button" [class.selected]="mode() === 'online'" [attr.aria-pressed]="mode() === 'online'"
                [disabled]="busy() || loadingHistory() || listening()" (click)="switchMode('online')">
          {{ 'assistant.mode.online' | transloco }}
        </button>
      </div>
      @if (mode() === 'online') {
        <div class="online-notice">
          <p>{{ 'assistant.mode.notice' | transloco }}</p>
          <label><input type="checkbox" [checked]="onlineConsent()" (change)="setOnlineConsent($event)" />
            {{ 'assistant.mode.consent' | transloco }}</label>
        </div>
      } @else {
      <div class="history">
        <div class="history__row">
          <div class="field history__select">
            <label [for]="historyId">{{ 'assistant.history.label' | transloco }}</label>
            <select [id]="historyId" class="select" [value]="activeConversation() ?? ''"
                    [disabled]="busy() || loadingHistory() || listening()" (change)="selectConversation($event)">
              <option value="">{{ 'assistant.history.new' | transloco }}</option>
              @for (conversation of conversations(); track conversation.id; let i = $index) {
                <option [value]="conversation.id">{{ 'assistant.history.item' | transloco: { number: i + 1 } }} · {{ conversation.createdAt | day }}</option>
              }
            </select>
          </div>
          <button type="button" class="btn btn--small" [disabled]="busy() || loadingHistory() || listening()"
                  (click)="newConversation()">{{ 'assistant.history.new' | transloco }}</button>
          @if (activeConversation()) {
            <button type="button" class="btn btn--small" [disabled]="busy() || loadingHistory() || listening()"
                    (click)="deleteConversation()">{{ 'assistant.history.delete' | transloco }}</button>
          }
        </div>
        <p class="history__note">{{ 'assistant.history.retention' | transloco }}</p>
        @if (historyError()) {
          <p role="alert" class="error">{{ historyError() }}</p>
        }
      </div>
      }

      <ol class="turns" tabindex="0" [attr.aria-label]="'assistant.conversation' | transloco">
        @if (!turns().length && !loadingHistory()) {
          <li class="empty-state">
            <img class="empty-state__icon" src="agent-logo.svg" alt="" width="56" height="56" />
            <strong>{{ 'assistant.history.welcome' | transloco }}</strong>
            <span>{{ (mode() === 'online' ? 'assistant.mode.welcome' : 'assistant.history.welcomeHint') | transloco }}</span>
          </li>
        }
        @if (loadingHistory()) {
          <li role="status" class="muted small">{{ 'assistant.history.loading' | transloco }}</li>
        }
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
            } @else if (t.onlineAnswer; as a) {
              <article class="answer answer--ai">
                <header class="answer__head"><span class="tag tag--ai">{{ 'assistant.mode.generated' | transloco }}</span>
                  <span class="muted small">{{ a.model }}</span></header>
                <p class="answer__text">{{ a.text }}</p>
                <button type="button" class="btn btn--small voice-play" [disabled]="!playbackSupported"
                        [attr.aria-label]="(playing() === 'answer-' + $index ? 'assistant.voice.stopAnswer' : 'assistant.voice.playAnswer') | transloco: { number: $index + 1 }"
                        (click)="togglePlayback('answer-' + $index, a.text)">
                  {{ (playing() === 'answer-' + $index ? 'assistant.voice.stop' : 'assistant.voice.listen') | transloco }}
                </button>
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

      @if (mode() === 'workspace' && suggestions().length) {
        <div class="suggestions" role="group" [attr.aria-label]="'assistant.suggestions' | transloco">
          @for (s of suggestions(); track s) {
            <button type="button" class="btn btn--small" (click)="ask(s)" [disabled]="busy() || loadingHistory() || listening()">{{ s }}</button>
          }
        </div>
      }

      <form class="ask" (submit)="$event.preventDefault(); submit()">
        <div class="field">
          <label [for]="inputId">{{ 'assistant.question' | transloco }}</label>
          <textarea [id]="inputId" class="textarea" rows="2" maxlength="1000" [formControl]="question"
                    [placeholder]="'assistant.placeholder' | transloco"
                    (keydown.enter)="onEnter($event)" [attr.aria-describedby]="hintId"></textarea>
          <span [id]="hintId" class="hint">{{ 'assistant.hint' | transloco }}</span>
        </div>
        <div class="composer-actions">
          <div class="voice-controls">
            <button type="button" class="btn btn--small" [disabled]="!recognitionSupported || busy() || loadingHistory()"
                    [attr.aria-pressed]="listening()" (click)="toggleDictation()">
              <span aria-hidden="true">🎙</span>
              {{ (listening() ? 'assistant.voice.stopDictation' : 'assistant.voice.startDictation') | transloco }}
            </button>
          </div>
          <button type="submit" class="btn btn--primary" [disabled]="busy() || loadingHistory() || listening() || question.invalid || (mode() === 'online' && !onlineConsent())" [attr.aria-busy]="busy()">{{ 'assistant.ask' | transloco }} <span aria-hidden="true">↑</span></button>
        </div>
        <p class="hint voice-privacy">{{ 'assistant.voice.privacy' | transloco }}</p>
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
      </form>
    </div>
  `,
  styles: `
    .panel { display: grid; gap: var(--space-4); }
    .agent-identity { display: flex; align-items: center; gap: var(--space-3); }
    .agent-identity img { border-radius: 16px; box-shadow: var(--shadow-1); }
    .agent-identity strong, .agent-identity span { display: block; }
    .agent-identity strong { font-size: var(--fs-lg); }
    .agent-identity span { color: var(--color-text-secondary); font-size: var(--fs-sm); }
    .mode-switch { display: flex; gap: 4px; padding: 4px; border-radius: var(--radius-lg); background: var(--color-surface-subtle); }
    .mode-switch button { flex: 1; padding: var(--space-2); border: 0; border-radius: var(--radius-md); background: transparent; color: var(--color-text-secondary); font: inherit; cursor: pointer; }
    .mode-switch button.selected { background: var(--color-surface); color: var(--color-primary); box-shadow: var(--shadow-1); font-weight: 600; }
    .mode-switch button:focus-visible { outline: 2px solid var(--color-primary); outline-offset: 2px; }
    .online-notice { padding: var(--space-3); border: 1px solid var(--color-border-control); border-radius: var(--radius-md); background: var(--color-primary-soft); font-size: var(--fs-sm); }
    .online-notice p { margin: 0 0 var(--space-2); }
    .online-notice label { display: flex; align-items: flex-start; gap: var(--space-2); }
    .history { display: grid; gap: var(--space-2); }
    .history__row { display: flex; flex-wrap: wrap; gap: var(--space-2); align-items: end; }
    .history__select { flex: 1 1 180px; min-width: 0; }
    .history__note, .voice-privacy { margin: 0; color: var(--color-text-secondary); font-size: var(--fs-xs); }
    .error { margin: 0; color: var(--color-danger); font-size: var(--fs-sm); }
    .turns { min-height: 200px; max-height: min(42dvh, 420px); margin: 0; padding: var(--space-3); overflow-y: auto; list-style: none; display: grid; align-content: start; gap: var(--space-4); background: var(--color-surface-subtle); border-radius: var(--radius-lg); }
    .empty-state { display: grid; justify-items: center; gap: var(--space-2); padding: var(--space-6) var(--space-3); text-align: center; color: var(--color-text-secondary); }
    .empty-state strong { color: var(--color-text-primary); }
    .empty-state__icon { border-radius: 18px; box-shadow: var(--shadow-2); }
    .q { margin: 0 0 var(--space-2); justify-self: end; max-width: 90%; padding: var(--space-3) var(--space-4); background: var(--color-primary-soft); border-radius: var(--radius-lg) var(--radius-lg) var(--radius-sm) var(--radius-lg); overflow-wrap: anywhere; }
    .turn { display: grid; }
    .voice-play { justify-self: start; margin-bottom: var(--space-2); }
    .answer { padding: var(--space-4); border-left: 4px solid var(--color-border-control); background: var(--color-surface); box-shadow: var(--shadow-1); border-radius: var(--radius-sm) var(--radius-lg) var(--radius-lg) var(--radius-lg); overflow-wrap: anywhere; }
    .answer--ai { border-left-color: var(--color-ai); }
    .answer--refused { border-left-color: var(--color-neutral); }
    .answer__head { display: flex; flex-wrap: wrap; gap: var(--space-2) var(--space-3); align-items: center; margin-bottom: var(--space-2); }
    .answer__text { white-space: pre-line; margin: 0 0 var(--space-2); }
    .answer__text a { text-decoration: underline; }
    .facts summary { cursor: pointer; font-size: var(--fs-sm); color: var(--color-primary); }
    .facts code { font-size: var(--fs-xs); white-space: pre-wrap; overflow-wrap: anywhere; }
    .suggestions { display: flex; flex-wrap: wrap; gap: var(--space-2); }
    .ask { display: grid; gap: var(--space-2); padding: var(--space-4); border: 1px solid var(--color-border-control); border-radius: var(--radius-lg); background: var(--color-surface); box-shadow: var(--shadow-2); }
    .ask textarea { resize: vertical; }
    .ask p { margin: 0; }
    .composer-actions { display: flex; justify-content: space-between; align-items: center; gap: var(--space-2); }
    @media (max-width: 360px) { .composer-actions { flex-wrap: wrap; } }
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
  private lastRecognition: Recognition | null = null;
  private provisionalTranscript: { before: string; after: string } | null = null;
  private utterance: SpeechSynthesisUtterance | null = null;
  protected readonly recognitionSupported = !!(this.speechWindow?.SpeechRecognition ?? this.speechWindow?.webkitSpeechRecognition);
  protected readonly playbackSupported = !!(this.speechWindow?.speechSynthesis && this.speechWindow?.SpeechSynthesisUtterance);
  protected readonly listening = signal(false);
  protected readonly interimTranscript = signal('');
  protected readonly voiceError = signal<string | null>(null);
  protected readonly playing = signal<string | null>(null);

  private static seq = 0;
  protected readonly inputId = `assistant-q-${++AssistantPanel.seq}`;
  protected readonly hintId = `${this.inputId}-hint`;
  protected readonly historyId = `${this.inputId}-history`;
  protected readonly mode = signal<'workspace' | 'online'>('workspace');
  protected readonly onlineConsent = signal(false);
  private readonly workspaceTurns = signal<Turn[]>([]);
  private readonly onlineTurns = signal<Turn[]>([]);
  protected readonly turns = computed(() => this.mode() === 'online' ? this.onlineTurns() : this.workspaceTurns());
  private readonly drafts = { workspace: '', online: '' };
  protected readonly conversations = signal<Conversation[]>([]);
  protected readonly activeConversation = signal<string | null>(null);
  protected readonly loadingHistory = signal(false);
  protected readonly historyError = signal<string | null>(null);
  protected readonly suggestions = signal<string[]>([]);
  protected readonly busy = signal(false);
  protected readonly question = new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(1000)] });

  ngOnInit(): void {
    void this.loadConversations();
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
      const interim = this.interimTranscript();
      if (interim.trim()) {
        const before = this.question.value;
        this.appendTranscript(interim);
        this.provisionalTranscript = { before, after: this.question.value };
        this.interimTranscript.set('');
      }
      this.recognition?.stop();
      return;
    }
    const Constructor = this.speechWindow?.SpeechRecognition ?? this.speechWindow?.webkitSpeechRecognition;
    if (!Constructor) return;
    this.voiceError.set(null);
    this.interimTranscript.set('');
    const recognition = new Constructor();
    this.recognition = recognition;
    this.lastRecognition = recognition;
    this.provisionalTranscript = null;
    let recognized = false;
    recognition.lang = LANGUAGE_LOCALES[this.i18n.language()];
    recognition.continuous = true;
    recognition.interimResults = true;
    recognition.onresult = (event) => {
      if (this.recognition !== recognition) return;
      let interim = '';
      for (let i = event.resultIndex; i < event.results.length; i++) {
        const result = event.results[i];
        if (result[0].transcript.trim()) recognized = true;
        if (result.isFinal) {
          this.commitTranscript(result[0].transcript);
        } else {
          interim += result[0].transcript;
        }
      }
      this.interimTranscript.set(interim);
    };
    recognition.onerror = (event) => {
      const key = event.error === 'not-allowed' || event.error === 'service-not-allowed' ? 'permissionDenied'
        : event.error === 'no-speech' ? 'noSpeech'
        : event.error === 'audio-capture' ? 'noMicrophone'
        : event.error === 'network' ? 'networkError' : 'recognitionError';
      this.voiceError.set(`assistant.voice.${key}`);
    };
    recognition.onend = () => {
      if (this.recognition === recognition) {
        if (this.interimTranscript()) {
          this.commitTranscript(this.interimTranscript());
        }
        if (!recognized && !this.voiceError()) this.voiceError.set('assistant.voice.noSpeech');
        this.provisionalTranscript = null;
        this.recognition = null;
        this.listening.set(false);
        this.interimTranscript.set('');
      }
    };
    try {
      this.listening.set(true);
      recognition.start();
      const permissions = this.speechWindow?.navigator.permissions;
      if (permissions) {
        void permissions.query({ name: 'microphone' }).then((status) => {
          if (status.state === 'denied' && this.lastRecognition === recognition) {
            this.voiceError.set('assistant.voice.permissionDenied');
          }
        }, () => {
          // Recognition reports permission and service errors if the permission query is unsupported.
        });
      }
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
    this.lastRecognition = null;
    this.provisionalTranscript = null;
    if (recognition) {
      recognition.onresult = null;
      recognition.onerror = null;
      recognition.onend = null;
      recognition.abort();
    }
    this.listening.set(false);
    this.interimTranscript.set('');
  }

  protected switchMode(mode: 'workspace' | 'online'): void {
    const previous = this.mode();
    if (mode === previous || this.busy() || this.loadingHistory() || this.listening()) return;
    this.drafts[previous] = this.question.value;
    this.question.setValue(this.drafts[mode]);
    this.stopPlayback();
    this.mode.set(mode);
  }

  protected setOnlineConsent(event: Event): void {
    const target = event.target;
    if (target instanceof HTMLInputElement) this.onlineConsent.set(target.checked);
  }

  private commitTranscript(transcript: string): void {
    const provisional = this.provisionalTranscript;
    this.provisionalTranscript = null;
    if (!provisional) {
      this.appendTranscript(transcript);
      return;
    }
    const current = this.question.value;
    if (current.startsWith(provisional.after)) {
      this.question.setValue(provisional.before);
      this.appendTranscript(transcript);
      this.question.setValue((this.question.value + current.slice(provisional.after.length)).slice(0, 1000));
    }
  }

  private appendTranscript(transcript: string): void {
    const current = this.question.value;
    const separator = current && !/\s$/.test(current) ? ' ' : '';
    const text = `${current}${separator}${transcript.trim()}`;
    if (text.length > 1000) this.voiceError.set('assistant.voice.limit');
    this.question.setValue(text.slice(0, 1000));
    this.question.markAsDirty();
  }

  protected submit(): void {
    if (this.question.valid && !this.listening() && (this.mode() !== 'online' || this.onlineConsent())) {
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
    if (!text || this.busy() || this.loadingHistory() || this.listening()
        || (this.mode() === 'online' && !this.onlineConsent())) {
      return;
    }
    this.abortDictation();
    this.busy.set(true);
    const online = this.mode() === 'online';
    const turns = online ? this.onlineTurns : this.workspaceTurns;
    const index = turns().length;
    turns.update((t) => [...t, { question: text }]);
    this.question.setValue('');
    try {
      if (online) {
        const answer = await this.api.post<{ text: string; model: string }>('/assistant/general-chat', {
          question: text, acknowledged: true,
        });
        turns.update((t) => t.map((turn, i) => i === index ? { ...turn, onlineAnswer: answer } : turn));
      } else {
        const id = this.activeConversation() ?? await this.createConversation();
        const answer = await this.api.post<AssistantAnswer>(`/assistant/conversations/${id}/questions`, {
          question: text,
          language: this.i18n.language(),
          pageContext: this.pageContext(),
        });
        turns.update((t) => t.map((turn, i) => (i === index
          ? { ...turn, answer, answerSegments: assistantAnswerSegments(answer.text) }
          : turn)));
        if (answer.suggestions.length) this.suggestions.set(answer.suggestions);
      }
      void this.announcer.announce(this.transloco.translate('assistant.answerReady'), 'polite');
    } catch (e) {
      const problem = problemOf(e);
      const error = online && (problem.status === 404 || problem.status === 405)
        ? this.transloco.translate('errors.assistant.onlineEndpointUnavailable')
        : online && problem.status === 500
          ? this.transloco.translate('errors.assistant.onlineBackendError')
          : errorMessage(this.transloco, e);
      turns.update((t) => t.map((turn, i) => (i === index ? { ...turn, error } : turn)));
      if (!this.question.value) this.question.setValue(text);
    } finally {
      this.busy.set(false);
    }
  }

  protected async selectConversation(event: Event): Promise<void> {
    const target = event.target;
    if (!(target instanceof HTMLSelectElement)) return;
    const id = target.value;
    if (!id) {
      this.newConversation();
      return;
    }
    this.stopPlayback();
    this.loadingHistory.set(true);
    this.historyError.set(null);
    try {
      const saved = await this.api.get<SavedTurn[]>(`/assistant/conversations/${id}`);
      this.workspaceTurns.set(saved.map((turn) => ({ ...turn, answerSegments: assistantAnswerSegments(turn.answer.text) })));
      this.activeConversation.set(id);
    } catch (e) {
      this.historyError.set(errorMessage(this.transloco, e));
      target.value = this.activeConversation() ?? '';
    } finally {
      this.loadingHistory.set(false);
    }
  }

  protected newConversation(): void {
    this.stopPlayback();
    this.workspaceTurns.set([]);
    this.activeConversation.set(null);
    this.historyError.set(null);
  }

  protected async deleteConversation(): Promise<void> {
    const id = this.activeConversation();
    if (!id || !this.speechWindow?.confirm(this.transloco.translate('assistant.history.confirmDelete'))) return;
    this.loadingHistory.set(true);
    this.historyError.set(null);
    try {
      await this.api.delete<void>(`/assistant/conversations/${id}`);
      this.conversations.update((items) => items.filter((item) => item.id !== id));
      this.newConversation();
    } catch (e) {
      this.historyError.set(errorMessage(this.transloco, e));
    } finally {
      this.loadingHistory.set(false);
    }
  }

  private async createConversation(): Promise<string> {
    const created = await this.api.post<Conversation>('/assistant/conversations');
    this.conversations.update((items) => [created, ...items]);
    this.activeConversation.set(created.id);
    return created.id;
  }

  private async loadConversations(): Promise<void> {
    this.loadingHistory.set(true);
    try {
      this.conversations.set(await this.api.get<Conversation[]>('/assistant/conversations'));
    } catch (e) {
      this.historyError.set(errorMessage(this.transloco, e));
    } finally {
      this.loadingHistory.set(false);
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
