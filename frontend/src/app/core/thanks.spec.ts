import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { forgetToken } from './api';
import { markThanksSeen, reasonText, receivedThanks, sendThanks, thanksState } from './thanks';
import { empty, fakeServer, json, setOnline } from '../../testing/helpers';

describe('thanks', () => {
  beforeEach(() => {
    forgetToken();
    setOnline(true);
  });
  afterEach(() => vi.unstubAllGlobals());

  it('reads the state of a place and hides the button offline or on error', async () => {
    fakeServer(() => json({ canThank: true, thanked: false }));
    expect(await thanksState('p1')).toEqual({ canThank: true, thanked: false });
    fakeServer(() => json({ error: 'x' }, 500));
    expect(await thanksState('p1')).toEqual({ canThank: false, thanked: false });
    setOnline(false);
    expect(await thanksState('p1')).toEqual({ canThank: false, thanked: false });
  });

  it('sends a thanks and marks received ones as seen', async () => {
    const calls = fakeServer(() => empty());
    await sendThanks('p1');
    await markThanksSeen();
    expect(calls.map((c) => `${c.method} ${c.url}`)).toEqual(['POST /api/places/p1/thanks', 'PUT /api/me/thanks/seen']);
    fakeServer(() => json({ error: 'x' }, 500));
    await expect(markThanksSeen()).resolves.toBeUndefined();
  });

  it('lists received thanks; empty offline or on error', async () => {
    const t = { placeId: 'p1', placeName: 'Cantina', giverName: 'Bia', giverAvatarId: null, reason: 'SAVED' as const,
      createdAt: '2026-12-21T10:00:00Z', fresh: true };
    fakeServer(() => json([t]));
    expect(await receivedThanks()).toEqual([t]);
    fakeServer(() => json({ error: 'x' }, 500));
    expect(await receivedThanks()).toEqual([]);
    setOnline(false);
    expect(await receivedThanks()).toEqual([]);
  });

  it('says what the friend did with the tip', () => {
    expect(reasonText('REFERRAL')).toBe('Foi por indicação sua.');
    expect(reasonText('RECOMMENDED')).toBe('Recomendou a outra pessoa.');
    expect(reasonText('SAVED')).toBe('Guardou no "Quero ir".');
  });
});
