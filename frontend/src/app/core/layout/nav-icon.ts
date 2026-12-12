import { Component, computed, input } from '@angular/core';

const PATHS: Record<string, string> = {
  home: 'M4 11l8-7 8 7v9h-5v-6H9v6H4z',
  book: 'M5 4h9a3 3 0 0 1 3 3v13H8a3 3 0 0 1-3-3zM17 17H8a3 3 0 0 0-3 3',
  send: 'M4 12l16-8-6 16-3-7z',
  badge: 'M12 3l2.5 4.5L19 8l-3.5 3.5L16.5 17 12 14.5 7.5 17l1-5.5L5 8l4.5-.5z',
  route: 'M6 19a2 2 0 1 0 0-.1M18 5a2 2 0 1 0 0 .1M6 17V9a3 3 0 0 1 3-3h6M18 7v8a3 3 0 0 1-3 3H9',
  check: 'M5 12.5l4.5 4.5L19 7.5',
  assign: 'M9 11a3 3 0 1 0 0-6 3 3 0 0 0 0 6M3 20a6 6 0 0 1 12 0M17 8v6M14 11h6',
  chart: 'M4 20V10M10 20V4M16 20v-8M3 20h18',
  upload: 'M12 16V4M7 9l5-5 5 5M4 20h16',
  sync: 'M4 12a8 8 0 0 1 14-5l2 2M20 12a8 8 0 0 1-14 5l-2-2M20 4v5h-5M4 20v-5h5',
  settings: 'M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6M19 12l2-1-2-4-2 .5-1.5-1L15 4h-4l-.5 2.5-1.5 1L7 7 5 11l2 1v.5L5 14l2 4 2-.5 1.5 1L11 21h4l.5-2.5 1.5-1 2 .5 2-4-2-1.5z',
  history: 'M4 12a8 8 0 1 0 2.3-5.6L4 9M4 4v5h5M12 8v4l3 2',
  spark: 'M12 3l1.8 5.2L19 10l-5.2 1.8L12 17l-1.8-5.2L5 10l5.2-1.8zM19 16l.8 2.2L22 19l-2.2.8L19 22l-.8-2.2L16 19l2.2-.8z',
  bell: 'M6 16V11a6 6 0 0 1 12 0v5l2 2H4zM10 20a2 2 0 0 0 4 0',
  logout: 'M15 4h4v16h-4M10 8l-4 4 4 4M6 12h10',
};

/** Decorative 20-px line icons; the accessible name always comes from visible text. */
@Component({
  selector: 'klx-icon',
  template: `<svg viewBox="0 0 24 24" width="20" height="20" aria-hidden="true" focusable="false">
    <path [attr.d]="d()" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" />
  </svg>`,
  styles: `:host { display: inline-flex; flex: none; }`,
})
export class NavIcon {
  readonly name = input.required<string>();
  protected readonly d = computed(() => PATHS[this.name()] ?? PATHS['home']);
}
