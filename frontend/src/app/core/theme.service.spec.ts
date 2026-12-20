import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { ThemeService, applyTheme } from './theme.service';

describe('theme', () => {
  let systemLight: boolean;
  let listeners: ((e: { matches: boolean }) => void)[];

  beforeEach(() => {
    systemLight = false;
    listeners = [];
    localStorage.clear();
    delete document.documentElement.dataset['theme'];
    document.head.innerHTML = '<meta name="theme-color" content="">';
    vi.stubGlobal('matchMedia', () => ({ get matches() { return systemLight; },
      addEventListener: (_: string, l: (e: { matches: boolean }) => void) => listeners.push(l) }));
  });
  afterEach(() => { vi.unstubAllGlobals(); vi.restoreAllMocks(); });

  const meta = () => document.querySelector('meta[name="theme-color"]')!.getAttribute('content');

  it('follows the system when there is no choice', () => {
    applyTheme();
    expect(document.documentElement.dataset['theme']).toBeUndefined();
    expect(meta()).toBe('#000000');
    systemLight = true;
    applyTheme(null);
    expect(meta()).toBe('#ffffff');
  });

  it('applies a saved choice, ignoring anything else stored', () => {
    localStorage.setItem('theme', 'light');
    applyTheme();
    expect(document.documentElement.dataset['theme']).toBe('light');
    localStorage.setItem('theme', 'purple');
    applyTheme();
    expect(document.documentElement.dataset['theme']).toBeUndefined();
  });

  it('switches and remembers the choice', () => {
    const theme = TestBed.inject(ThemeService);
    expect(theme.theme()).toBe('dark');
    theme.toggle();
    expect(theme.theme()).toBe('light');
    expect(localStorage.getItem('theme')).toBe('light');
    expect(document.documentElement.dataset['theme']).toBe('light');
    theme.toggle();
    expect(theme.theme()).toBe('dark');
  });

  it('follows a change of the system setting while there is no choice', () => {
    const theme = TestBed.inject(ThemeService);
    systemLight = true;
    listeners.forEach((l) => l({ matches: true }));
    expect(theme.theme()).toBe('light');
    expect(meta()).toBe('#ffffff');
  });

  it('still works when the browser blocks storage', () => {
    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => { throw new Error('blocked'); });
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => { throw new Error('blocked'); });
    const theme = TestBed.inject(ThemeService);
    theme.set('light');
    expect(theme.theme()).toBe('light');
  });
});
