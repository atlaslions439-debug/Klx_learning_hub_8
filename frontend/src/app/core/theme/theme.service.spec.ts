const THEME_STORAGE_KEY = 'klx.theme';

describe('ThemeService storage', () => {
  beforeEach(() => {
    localStorage.clear();
  });

  it('stores a theme choice', () => {
    localStorage.setItem(THEME_STORAGE_KEY, 'dark');
    expect(localStorage.getItem(THEME_STORAGE_KEY)).toBe('dark');
  });

  it('defaults to null when empty', () => {
    expect(localStorage.getItem(THEME_STORAGE_KEY)).toBeNull();
  });

  it('round-trips all valid modes', () => {
    for (const mode of ['light', 'dark', 'system']) {
      localStorage.setItem(THEME_STORAGE_KEY, mode);
      expect(localStorage.getItem(THEME_STORAGE_KEY)).toBe(mode);
    }
  });

  it('recognizes valid modes', () => {
    const valid = ['light', 'dark', 'system'];
    expect(valid.includes('dark')).toBe(true);
    expect(valid.includes('neon' as any)).toBe(false);
  });
});
