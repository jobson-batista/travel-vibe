// Light/dark theme. With no choice saved, the app follows the system setting (CSS media query, works
// before the app boots). The choice is a display preference, not sensitive data, so it lives in localStorage.
import { Injectable, computed, signal } from '@angular/core';

export type Theme = 'light' | 'dark';

const KEY = 'theme';
const BG: Record<Theme, string> = { dark: '#000000', light: '#ffffff' };
const systemQuery = () => window.matchMedia('(prefers-color-scheme: light)');

function storedTheme(): Theme | null {
  try {
    const v = localStorage.getItem(KEY);
    return v === 'light' || v === 'dark' ? v : null;
  } catch {
    return null; // storage blocked: follow the system
  }
}

/** Sets <html data-theme> and the browser bar colour. Also called from main.ts before the app starts. */
export function applyTheme(choice: Theme | null = storedTheme()): void {
  const root = document.documentElement;
  if (choice) root.dataset['theme'] = choice;
  else delete root.dataset['theme'];
  const effective: Theme = choice ?? (systemQuery().matches ? 'light' : 'dark');
  document.querySelector('meta[name="theme-color"]')?.setAttribute('content', BG[effective]);
}

@Injectable({ providedIn: 'root' })
export class ThemeService {
  private readonly choice = signal<Theme | null>(storedTheme());
  private readonly systemLight = signal(systemQuery().matches);
  readonly theme = computed<Theme>(() => this.choice() ?? (this.systemLight() ? 'light' : 'dark'));

  constructor() {
    systemQuery().addEventListener('change', (e) => {
      this.systemLight.set(e.matches);
      applyTheme(this.choice());
    });
  }

  set(theme: Theme): void {
    this.choice.set(theme);
    try { localStorage.setItem(KEY, theme); } catch { /* keeps it for this visit only */ }
    applyTheme(theme);
  }

  toggle(): void {
    this.set(this.theme() === 'dark' ? 'light' : 'dark');
  }
}
