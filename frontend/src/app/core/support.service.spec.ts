import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiError, forgetToken } from './api';
import { buildVersion } from './build-info';
import * as db from './db';
import { SupportService } from './support.service';
import { fakeServer, json } from '../../testing/helpers';

describe('SupportService', () => {
  let support: SupportService;

  beforeEach(async () => {
    forgetToken();
    await db.clearAll();
    support = TestBed.inject(SupportService);
  });
  afterEach(() => vi.unstubAllGlobals());

  it('has no draft at first', async () => {
    expect(await support.loadDraft()).toBeUndefined();
  });

  it('keeps the draft on the device and forgets it when the text is emptied', async () => {
    await support.saveDraft({ category: 'PROBLEM', message: 'O mapa não abre' });
    expect(await support.loadDraft()).toEqual({ category: 'PROBLEM', message: 'O mapa não abre' });
    await support.saveDraft({ category: 'PROBLEM', message: '   ' });
    expect(await support.loadDraft()).toBeUndefined();
  });

  it('sends the trimmed text with the app version and then clears the draft', async () => {
    const calls = fakeServer(() => json({ id: 'm1' }, 201));
    await support.saveDraft({ category: 'SUGGESTION', message: '  Modo escuro no mapa  ' });
    await support.send({ category: 'SUGGESTION', message: '  Modo escuro no mapa  ' });
    expect(calls).toHaveLength(1);
    expect(calls[0].method).toBe('POST');
    expect(calls[0].url).toBe('/api/support-messages');
    expect(calls[0].body).toEqual({ category: 'SUGGESTION', message: 'Modo escuro no mapa', appVersion: buildVersion });
    expect(await support.loadDraft()).toBeUndefined();
  });

  it('keeps the draft when the server refuses the message', async () => {
    fakeServer(() => json({ error: 'Você enviou muitas mensagens seguidas.' }, 429));
    await support.saveDraft({ category: 'QUESTION', message: 'Como convido alguém?' });
    await expect(support.send({ category: 'QUESTION', message: 'Como convido alguém?' }))
      .rejects.toBeInstanceOf(ApiError);
    expect((await support.loadDraft())?.message).toBe('Como convido alguém?');
  });
});
