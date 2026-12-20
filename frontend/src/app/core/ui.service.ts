import { Injectable, signal } from '@angular/core';

export type ToastKind = 'info' | 'ok' | 'error';

/** Toast messages and the confirmation dialog shown by the app shell. */
@Injectable({ providedIn: 'root' })
export class UiService {
  readonly toast = signal<{ text: string; kind: ToastKind } | null>(null);
  readonly confirmation = signal<{ text: string; label: string } | null>(null);
  private timer?: ReturnType<typeof setTimeout>;
  private answer?: (yes: boolean) => void;

  showToast(text: string, kind: ToastKind = 'info'): void {
    this.toast.set({ text, kind });
    clearTimeout(this.timer);
    this.timer = setTimeout(() => this.toast.set(null), 5000);
  }

  confirm(text: string, label: string): Promise<boolean> {
    this.answer?.(false);
    this.confirmation.set({ text, label });
    return new Promise((resolve) => (this.answer = resolve));
  }

  /** Called by the dialog when it closes. */
  answerConfirmation(yes: boolean): void {
    this.confirmation.set(null);
    this.answer?.(yes);
    this.answer = undefined;
  }
}
