import { TestBed } from '@angular/core/testing';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { UiService } from './ui.service';

describe('UiService', () => {
  afterEach(() => vi.useRealTimers());

  it('shows a notice for 5 seconds, restarting the clock on a new one', () => {
    vi.useFakeTimers();
    const ui = TestBed.inject(UiService);
    ui.showToast('Oi');
    expect(ui.toast()).toEqual({ text: 'Oi', kind: 'info' });
    vi.advanceTimersByTime(4000);
    ui.showToast('Salvo.', 'ok');
    vi.advanceTimersByTime(4000);
    expect(ui.toast()?.text).toBe('Salvo.');
    vi.advanceTimersByTime(1000);
    expect(ui.toast()).toBeNull();
  });

  it('asks for confirmation and answers with the choice', async () => {
    const ui = TestBed.inject(UiService);
    const answer = ui.confirm('Excluir?', 'Excluir');
    expect(ui.confirmation()).toEqual({ text: 'Excluir?', label: 'Excluir' });
    ui.answerConfirmation(true);
    expect(await answer).toBe(true);
    expect(ui.confirmation()).toBeNull();
  });

  it('answers no to an older question when a new one opens', async () => {
    const ui = TestBed.inject(UiService);
    const first = ui.confirm('A?', 'A');
    const second = ui.confirm('B?', 'B');
    expect(await first).toBe(false);
    ui.answerConfirmation(false);
    expect(await second).toBe(false);
    ui.answerConfirmation(true); // nothing waiting: ignored
  });
});
