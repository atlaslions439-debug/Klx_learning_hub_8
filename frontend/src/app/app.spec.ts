import en from '../../public/i18n/en.json';
import fr from '../../public/i18n/fr.json';
import pt from '../../public/i18n/pt.json';

function flatEntries(obj: Record<string, unknown>, prefix = ''): [string, unknown][] {
  return Object.entries(obj).flatMap(([k, v]) => {
    const key = prefix ? `${prefix}.${k}` : k;
    return typeof v === 'object' && v !== null
      ? flatEntries(v as Record<string, unknown>, key)
      : [[key, v] as [string, unknown]];
  });
}

describe('i18n files', () => {
  const enEntries = flatEntries(en);
  const frEntries = flatEntries(fr);
  const ptEntries = flatEntries(pt);

  it('EN, FR and PT have the same number of keys', () => {
    expect(frEntries.length).toBe(enEntries.length);
    expect(ptEntries.length).toBe(enEntries.length);
  });

  it('no EN value is empty', () => {
    for (const [key, value] of enEntries) {
      expect(value, `${key} is empty`).toBeTruthy();
    }
  });

  it('no FR value is empty', () => {
    for (const [key, value] of frEntries) {
      expect(value, `${key} is empty`).toBeTruthy();
    }
  });

  it('no PT value is empty', () => {
    for (const [key, value] of ptEntries) {
      expect(value, `${key} is empty`).toBeTruthy();
    }
  });

  it('has the core app.name key', () => {
    expect(en.app.name).toBe('KLX Learning Hub');
    expect(fr.app.name).toBe('KLX Learning Hub');
    expect(pt.app.name).toBe('KLX Learning Hub');
  });

  it('has the 4 role keys', () => {
    expect(Object.keys(en.roles)).toEqual(['EMPLOYEE', 'MANAGER', 'TRAINING', 'FINANCE']);
    expect(Object.keys(fr.roles)).toEqual(['EMPLOYEE', 'MANAGER', 'TRAINING', 'FINANCE']);
    expect(Object.keys(pt.roles)).toEqual(['EMPLOYEE', 'MANAGER', 'TRAINING', 'FINANCE']);
  });
});
