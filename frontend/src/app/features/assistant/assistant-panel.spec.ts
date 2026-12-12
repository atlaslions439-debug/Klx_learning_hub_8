import { LiveAnnouncer } from '@angular/cdk/a11y';
import { HttpErrorResponse } from '@angular/common/http';
import { JsonPipe } from '@angular/common';
import { Pipe, PipeTransform, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ReactiveFormsModule } from '@angular/forms';
import { TranslocoService } from '@jsverse/transloco';

import { ApiService } from '../../core/api/api.service';
import { LanguageService } from '../../core/i18n/language.service';
import { DayPipe } from '../../shared/format/format.pipes';
import { AssistantPanel, assistantAnswerSegments } from './assistant-panel';

@Pipe({ name: 'transloco', standalone: true })
class TestTranslocoPipe implements PipeTransform {
  transform(key: string): string { return key; }
}

class FakeRecognition {
  static current: FakeRecognition;
  lang = '';
  continuous = false;
  interimResults = false;
  onresult: ((event: Event & { resultIndex: number; results: ArrayLike<{ isFinal: boolean; 0: { transcript: string } }> }) => void) | null = null;
  onerror: ((event: Event & { error: string }) => void) | null = null;
  onend: (() => void) | null = null;
  start = vi.fn();
  stop = vi.fn(() => this.onend?.());
  abort = vi.fn();

  constructor() { FakeRecognition.current = this; }
}

class FakeUtterance {
  lang = '';
  onend: (() => void) | null = null;
  onerror: (() => void) | null = null;
  constructor(readonly text: string) {}
}

describe('assistantAnswerSegments', () => {
  it('links only HTTPS URLs on supported learning-provider domains', () => {
    expect(assistantAnswerSegments('Course: https://www.linkedin.com/learning/example.')).toEqual([
      { text: 'Course: ' },
      { text: 'https://www.linkedin.com/learning/example', url: 'https://www.linkedin.com/learning/example' },
      { text: '.' },
    ]);
  });

  describe('assistant voice controls', () => {
    const get = vi.fn();
    const post = vi.fn();
    const remove = vi.fn();
    const speak = vi.fn();
    const cancel = vi.fn();

    beforeEach(async () => {
      Object.defineProperty(window, 'SpeechRecognition', { configurable: true, value: FakeRecognition });
      Object.defineProperty(window, 'speechSynthesis', { configurable: true, value: { speak, cancel } });
      Object.defineProperty(window, 'SpeechSynthesisUtterance', { configurable: true, value: FakeUtterance });
      get.mockResolvedValue([]);
      const answer = {
        text: 'Verified response', source: 'RULES', facts: [], suggestions: [], scope: 'SELF',
        referenceDate: '2026-01-01', refused: false, injectionDetected: false,
        aiConfigured: true, aiRejectedReason: null, intent: 'TEST',
      };
      post.mockImplementation((path: string) => Promise.resolve(path === '/assistant/conversations'
        ? { id: 'conversation-1', createdAt: '2026-01-01T00:00:00Z' } : answer));
      remove.mockResolvedValue(undefined);
      await TestBed.configureTestingModule({ imports: [AssistantPanel] })
        .overrideComponent(AssistantPanel, { set: { imports: [ReactiveFormsModule, TestTranslocoPipe, DayPipe, JsonPipe] } })
        .overrideProvider(ApiService, { useValue: { get, post, delete: remove } })
        .overrideProvider(LanguageService, { useValue: { language: signal('fr') } })
        .overrideProvider(TranslocoService, { useValue: { translate: (key: string) => key } })
        .overrideProvider(LiveAnnouncer, { useValue: { announce: vi.fn().mockResolvedValue(undefined) } })
        .compileComponents();
    });

    afterEach(() => {
      Reflect.deleteProperty(window, 'SpeechRecognition');
      Reflect.deleteProperty(window, 'speechSynthesis');
      Reflect.deleteProperty(window, 'SpeechSynthesisUtterance');
      vi.clearAllMocks();
    });

    it('dictates into the editable message without sending it and stops on destruction', async () => {
      const fixture = TestBed.createComponent(AssistantPanel);
      await fixture.whenStable();
      const root: HTMLElement = fixture.nativeElement;
      root.querySelector<HTMLButtonElement>('.voice-controls button')?.click();
      const recognition = FakeRecognition.current;
      expect(recognition.lang).toBe('fr-FR');
      recognition.onresult?.(Object.assign(new Event('result'), {
        resultIndex: 0, results: [{ isFinal: true, 0: { transcript: 'Bonjour' } }],
      }));
      await fixture.whenStable();
      expect(root.querySelector<HTMLTextAreaElement>('textarea')?.value).toBe('Bonjour');
      expect(post).not.toHaveBeenCalled();
      expect(root.querySelector<HTMLButtonElement>('button[type="submit"]')?.disabled).toBe(true);
      fixture.destroy();
      expect(recognition.abort).toHaveBeenCalledOnce();
    });

    it('reports microphone permission denial and leaves typing available', async () => {
      const fixture = TestBed.createComponent(AssistantPanel);
      await fixture.whenStable();
      const root: HTMLElement = fixture.nativeElement;
      root.querySelector<HTMLButtonElement>('.voice-controls button')?.click();
      FakeRecognition.current.onerror?.(Object.assign(new Event('error'), { error: 'not-allowed' }));
      FakeRecognition.current.onend?.();
      await fixture.whenStable();
      expect(root.textContent).toContain('assistant.voice.permissionDenied');
      expect(root.querySelector<HTMLTextAreaElement>('textarea')?.disabled).toBe(false);
      fixture.destroy();
    });

    it('keeps the stopped transcript editable until the user sends it', async () => {
      const fixture = TestBed.createComponent(AssistantPanel);
      await fixture.whenStable();
      const root: HTMLElement = fixture.nativeElement;
      root.querySelector<HTMLButtonElement>('.voice-controls button')?.click();
      FakeRecognition.current.onresult?.(Object.assign(new Event('result'), {
        resultIndex: 0, results: [{ isFinal: false, 0: { transcript: 'Review my learning' } }],
      }));
      root.querySelector<HTMLButtonElement>('.voice-controls button')?.click();
      await fixture.whenStable();
      const text = root.querySelector<HTMLTextAreaElement>('textarea');
      expect(text?.value).toBe('Review my learning');
      expect(post).not.toHaveBeenCalled();
      expect(root.querySelector<HTMLButtonElement>('button[type="submit"]')?.disabled).toBe(false);
      if (!text) throw new Error('Expected message input');
      text.value = 'Review my learning plan';
      text.dispatchEvent(new Event('input'));
      root.querySelector<HTMLFormElement>('form')?.dispatchEvent(new Event('submit', { cancelable: true }));
      await fixture.whenStable();
      expect(post).toHaveBeenCalledWith('/assistant/conversations/conversation-1/questions',
        expect.objectContaining({ question: 'Review my learning plan' }));
      fixture.destroy();
    });

    it('keeps interim speech when the browser ends dictation on its own', async () => {
      const fixture = TestBed.createComponent(AssistantPanel);
      await fixture.whenStable();
      const root: HTMLElement = fixture.nativeElement;
      const text = root.querySelector<HTMLTextAreaElement>('textarea');
      if (!text) throw new Error('Expected message input');
      text.value = 'Draft';
      text.dispatchEvent(new Event('input'));
      root.querySelector<HTMLButtonElement>('.voice-controls button')?.click();
      FakeRecognition.current.onresult?.(Object.assign(new Event('result'), {
        resultIndex: 0, results: [{ isFinal: false, 0: { transcript: 'continued' } }],
      }));
      FakeRecognition.current.onend?.();
      await fixture.whenStable();
      expect(text.value).toBe('Draft continued');
      expect(post).not.toHaveBeenCalled();
      expect(root.querySelector<HTMLButtonElement>('button[type="submit"]')?.disabled).toBe(false);
      fixture.destroy();
    });

    it('uses the final speech result that arrives after stop without duplicating interim text', async () => {
      const fixture = TestBed.createComponent(AssistantPanel);
      await fixture.whenStable();
      const root: HTMLElement = fixture.nativeElement;
      root.querySelector<HTMLButtonElement>('.voice-controls button')?.click();
      const recognition = FakeRecognition.current;
      recognition.stop.mockImplementation(() => {});
      recognition.onresult?.(Object.assign(new Event('result'), {
        resultIndex: 0, results: [{ isFinal: false, 0: { transcript: 'hel' } }],
      }));
      root.querySelector<HTMLButtonElement>('.voice-controls button')?.click();
      await fixture.whenStable();
      expect(root.querySelector<HTMLTextAreaElement>('textarea')?.value).toBe('hel');
      recognition.onresult?.(Object.assign(new Event('result'), {
        resultIndex: 0, results: [{ isFinal: true, 0: { transcript: 'hello' } }],
      }));
      recognition.onend?.();
      await fixture.whenStable();
      expect(root.querySelector<HTMLTextAreaElement>('textarea')?.value).toBe('hello');
      fixture.destroy();
    });

    it('replaces stopped interim speech if a newer interim result arrives before the session ends', async () => {
      const fixture = TestBed.createComponent(AssistantPanel);
      await fixture.whenStable();
      const root: HTMLElement = fixture.nativeElement;
      root.querySelector<HTMLButtonElement>('.voice-controls button')?.click();
      const recognition = FakeRecognition.current;
      recognition.stop.mockImplementation(() => {});
      recognition.onresult?.(Object.assign(new Event('result'), {
        resultIndex: 0, results: [{ isFinal: false, 0: { transcript: 'hel' } }],
      }));
      root.querySelector<HTMLButtonElement>('.voice-controls button')?.click();
      recognition.onresult?.(Object.assign(new Event('result'), {
        resultIndex: 0, results: [{ isFinal: false, 0: { transcript: 'hello' } }],
      }));
      recognition.onend?.();
      await fixture.whenStable();
      expect(root.querySelector<HTMLTextAreaElement>('textarea')?.value).toBe('hello');
      fixture.destroy();
    });

    it('does not overwrite edits made to stopped speech before a final result arrives', async () => {
      const fixture = TestBed.createComponent(AssistantPanel);
      await fixture.whenStable();
      const root: HTMLElement = fixture.nativeElement;
      root.querySelector<HTMLButtonElement>('.voice-controls button')?.click();
      const recognition = FakeRecognition.current;
      recognition.stop.mockImplementation(() => {});
      recognition.onresult?.(Object.assign(new Event('result'), {
        resultIndex: 0, results: [{ isFinal: false, 0: { transcript: 'hel' } }],
      }));
      root.querySelector<HTMLButtonElement>('.voice-controls button')?.click();
      await fixture.whenStable();
      const text = root.querySelector<HTMLTextAreaElement>('textarea');
      if (!text) throw new Error('Expected message input');
      text.value = 'My correction';
      text.dispatchEvent(new Event('input'));
      recognition.onresult?.(Object.assign(new Event('result'), {
        resultIndex: 0, results: [{ isFinal: true, 0: { transcript: 'hello' } }],
      }));
      recognition.onend?.();
      await fixture.whenStable();
      expect(text.value).toBe('My correction');
      fixture.destroy();
    });

    it('reports when the browser ends without recognizing any speech', async () => {
      const fixture = TestBed.createComponent(AssistantPanel);
      await fixture.whenStable();
      const root: HTMLElement = fixture.nativeElement;
      root.querySelector<HTMLButtonElement>('.voice-controls button')?.click();
      FakeRecognition.current.onend?.();
      await fixture.whenStable();
      expect(root.textContent).toContain('assistant.voice.noSpeech');
      expect(post).not.toHaveBeenCalled();
      fixture.destroy();
    });

    it('shows denied microphone permissions even if recognition does not emit an error', async () => {
      const original = Object.getOwnPropertyDescriptor(navigator, 'permissions');
      Object.defineProperty(navigator, 'permissions', {
        configurable: true, value: { query: vi.fn().mockResolvedValue({ state: 'denied' }) },
      });
      try {
        const fixture = TestBed.createComponent(AssistantPanel);
        await fixture.whenStable();
        const root: HTMLElement = fixture.nativeElement;
        root.querySelector<HTMLButtonElement>('.voice-controls button')?.click();
        await fixture.whenStable();
        expect(root.textContent).toContain('assistant.voice.permissionDenied');
        fixture.destroy();
      } finally {
        if (original) Object.defineProperty(navigator, 'permissions', original);
        else Reflect.deleteProperty(navigator, 'permissions');
      }
    });

    it('requires consent and keeps online messages and drafts separate from saved conversations', async () => {
      post.mockImplementation((path: string) => Promise.resolve(path === '/assistant/general-chat'
        ? { text: 'General answer', model: 'test-model' } : { id: 'conversation-1', createdAt: '2026-01-01' }));
      const fixture = TestBed.createComponent(AssistantPanel);
      await fixture.whenStable();
      const root: HTMLElement = fixture.nativeElement;
      const text = root.querySelector<HTMLTextAreaElement>('textarea');
      if (!text) throw new Error('Expected message input');
      text.value = 'Private workspace draft';
      text.dispatchEvent(new Event('input'));
      root.querySelectorAll<HTMLButtonElement>('.mode-switch button')[1].click();
      await fixture.whenStable();
      expect(text.value).toBe('');
      text.value = 'Explain Java';
      text.dispatchEvent(new Event('input'));
      await fixture.whenStable();
      expect(root.querySelector<HTMLButtonElement>('button[type="submit"]')?.disabled).toBe(true);
      const consent = root.querySelector<HTMLInputElement>('.online-notice input');
      if (!consent) throw new Error('Expected online consent');
      consent.checked = true;
      consent.dispatchEvent(new Event('change'));
      await fixture.whenStable();
      root.querySelector<HTMLFormElement>('form')?.dispatchEvent(new Event('submit', { cancelable: true }));
      await fixture.whenStable();
      expect(post).toHaveBeenCalledExactlyOnceWith('/assistant/general-chat', { question: 'Explain Java', acknowledged: true });
      expect(root.textContent).toContain('General answer');
      root.querySelectorAll<HTMLButtonElement>('.mode-switch button')[0].click();
      await fixture.whenStable();
      expect(text.value).toBe('Private workspace draft');
      expect(root.textContent).not.toContain('General answer');
      fixture.destroy();
    });

    it('shows online failures and preserves the message for retry', async () => {
      post.mockRejectedValue(new Error('offline'));
      const fixture = TestBed.createComponent(AssistantPanel);
      await fixture.whenStable();
      const root: HTMLElement = fixture.nativeElement;
      root.querySelectorAll<HTMLButtonElement>('.mode-switch button')[1].click();
      await fixture.whenStable();
      const consent = root.querySelector<HTMLInputElement>('.online-notice input');
      const text = root.querySelector<HTMLTextAreaElement>('textarea');
      if (!consent || !text) throw new Error('Expected online controls');
      consent.checked = true;
      consent.dispatchEvent(new Event('change'));
      text.value = 'Explain Java';
      text.dispatchEvent(new Event('input'));
      root.querySelector<HTMLFormElement>('form')?.dispatchEvent(new Event('submit', { cancelable: true }));
      await fixture.whenStable();
      expect(root.querySelector('[role="alert"]')).not.toBeNull();
      expect(text.value).toBe('Explain Java');
      fixture.destroy();
    });

    it.each([
      [404, 'errors.assistant.onlineEndpointUnavailable'],
      [500, 'errors.assistant.onlineBackendError'],
    ])('shows a useful online error for HTTP %s', async (status, key) => {
      post.mockRejectedValue(new HttpErrorResponse({ status }));
      const fixture = TestBed.createComponent(AssistantPanel);
      await fixture.whenStable();
      const root: HTMLElement = fixture.nativeElement;
      root.querySelectorAll<HTMLButtonElement>('.mode-switch button')[1].click();
      await fixture.whenStable();
      const consent = root.querySelector<HTMLInputElement>('.online-notice input');
      if (!consent) throw new Error('Expected online consent');
      consent.checked = true;
      consent.dispatchEvent(new Event('change'));
      await fixture.componentInstance.ask('Hello');
      await fixture.whenStable();
      expect(root.textContent).toContain(key);
      fixture.destroy();
    });

    it('shows a typing fallback when speech recognition is unavailable', async () => {
      Reflect.deleteProperty(window, 'SpeechRecognition');
      Reflect.deleteProperty(window, 'webkitSpeechRecognition');
      const fixture = TestBed.createComponent(AssistantPanel);
      await fixture.whenStable();
      const root: HTMLElement = fixture.nativeElement;
      expect(root.querySelector<HTMLButtonElement>('.voice-controls button')?.disabled).toBe(true);
      expect(root.textContent).toContain('assistant.voice.dictationUnsupported');
      fixture.destroy();
    });

    it('offers suggested questions in the compact assistant panel', async () => {
      get.mockImplementation((path: string) => Promise.resolve(path === '/assistant/suggestions'
        ? ['Show my next deadline'] : []));
      const fixture = TestBed.createComponent(AssistantPanel);
      fixture.componentRef.setInput('compact', true);
      await fixture.whenStable();
      const root: HTMLElement = fixture.nativeElement;
      root.querySelector<HTMLButtonElement>('.suggestions button')?.click();
      await fixture.whenStable();
      expect(post).toHaveBeenCalledWith('/assistant/conversations/conversation-1/questions',
        expect.objectContaining({ question: 'Show my next deadline' }));
      fixture.destroy();
    });

    it('switches between persistent conversations without mixing their messages', async () => {
      const answer = {
        text: 'Current answer', source: 'RULES', facts: [], suggestions: [], scope: 'SELF',
        referenceDate: '2026-01-01', refused: false, injectionDetected: false,
        aiConfigured: false, aiRejectedReason: null, intent: 'TEST',
      };
      get.mockImplementation((path: string) => Promise.resolve(
        path === '/assistant/conversations' ? [
          { id: 'first', createdAt: '2026-01-01T00:00:00Z' },
          { id: 'second', createdAt: '2026-01-02T00:00:00Z' },
        ] : path === '/assistant/conversations/first' ? [{ question: 'First question', answer }]
          : path === '/assistant/conversations/second' ? [{ question: 'Second question', answer }] : []));
      const fixture = TestBed.createComponent(AssistantPanel);
      await fixture.whenStable();
      const root: HTMLElement = fixture.nativeElement;
      const select = root.querySelector<HTMLSelectElement>('.history select')!;
      select.value = 'first';
      select.dispatchEvent(new Event('change'));
      await fixture.whenStable();
      expect(root.textContent).toContain('First question');
      select.value = 'second';
      select.dispatchEvent(new Event('change'));
      await fixture.whenStable();
      expect(root.textContent).toContain('Second question');
      expect(root.textContent).not.toContain('First question');
      fixture.destroy();
    });

    it('preserves the message for editing when saving fails', async () => {
      post.mockRejectedValue(new Error('offline'));
      const fixture = TestBed.createComponent(AssistantPanel);
      await fixture.whenStable();
      await fixture.componentInstance.ask('My question');
      await fixture.whenStable();
      const root: HTMLElement = fixture.nativeElement;
      expect(root.querySelector<HTMLTextAreaElement>('textarea')?.value).toBe('My question');
      expect(root.querySelector('[role="alert"]')).not.toBeNull();
      fixture.destroy();
    });

    it('limits dictated text and reports when it has been shortened', async () => {
      const fixture = TestBed.createComponent(AssistantPanel);
      await fixture.whenStable();
      const root: HTMLElement = fixture.nativeElement;
      root.querySelector<HTMLButtonElement>('.voice-controls button')?.click();
      FakeRecognition.current.onresult?.(Object.assign(new Event('result'), {
        resultIndex: 0, results: [{ isFinal: true, 0: { transcript: 'a'.repeat(1001) } }],
      }));
      await fixture.whenStable();
      expect(root.querySelector<HTMLTextAreaElement>('textarea')?.value).toHaveLength(1000);
      expect(root.textContent).toContain('assistant.voice.limit');
      fixture.destroy();
    });

    it('plays the chosen response and stops it when the panel is closed', async () => {
      const fixture = TestBed.createComponent(AssistantPanel);
      await fixture.whenStable();
      await fixture.componentInstance.ask('My question');
      await fixture.whenStable();
      const root: HTMLElement = fixture.nativeElement;
      root.querySelector<HTMLButtonElement>('.answer .voice-play')?.click();
      expect(speak).toHaveBeenCalledOnce();
      expect(speak.mock.calls[0][0]).toMatchObject({ text: 'Verified response', lang: 'fr-FR' });
      fixture.destroy();
      expect(cancel).toHaveBeenCalledOnce();
    });
  });

  it('leaves untrusted or non-HTTPS URLs as plain text', () => {
    expect(assistantAnswerSegments('https://linkedin.com.attacker.test/course and http://pluralsight.com/course'))
      .toEqual([{ text: 'https://linkedin.com.attacker.test/course and http://pluralsight.com/course' }]);
  });
});
