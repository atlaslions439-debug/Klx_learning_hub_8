import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { TranslocoTestingModule } from '@jsverse/transloco';

import { App } from './app';
import en from '../../public/i18n/en.json';

describe('App shell', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [
        App,
        TranslocoTestingModule.forRoot({
          langs: { en },
          translocoConfig: { availableLangs: ['en', 'fr', 'pt'], defaultLang: 'en' },
        }),
      ],
      providers: [provideRouter([])],
    }).compileComponents();
  });

  async function render(): Promise<HTMLElement> {
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it('starts with a skip link to the main landmark', async () => {
    const el = await render();
    const first = el.querySelector('a');
    expect(first?.getAttribute('href')).toBe('#main-content');
    expect(first?.textContent?.trim()).toBe('Skip to main content');
    expect(el.querySelector('main#main-content')).not.toBeNull();
  });

  it('exposes banner, navigation, main and footer landmarks', async () => {
    const el = await render();
    expect(el.querySelector('header')).not.toBeNull();
    expect(el.querySelector('nav')?.getAttribute('aria-label')).toBe('Main');
    expect(el.querySelector('main')).not.toBeNull();
    expect(el.querySelector('footer')).not.toBeNull();
  });

  it('labels the language and theme selectors', async () => {
    const el = await render();
    for (const id of ['language-select', 'theme-select']) {
      expect(el.querySelector(`label[for="${id}"]`)?.textContent?.trim()).toBeTruthy();
      expect(el.querySelector(`select#${id}`)).not.toBeNull();
    }
  });
});
