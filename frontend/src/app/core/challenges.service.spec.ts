import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { ChallengesService, progressText, stateText } from './challenges.service';
import { forgetToken } from './api';
import * as db from './db';
import { Challenge } from './models';
import { SessionService } from './session.service';
import { empty, fakeServer, json, setOnline } from '../../testing/helpers';

function challenge(o: Partial<Challenge> = {}): Challenge {
  return { id: 'c1', title: 'Janeiro', target: 20, progress: 7, startsOn: '2026-12-01', endsOn: '2026-12-31',
    state: 'ACTIVE', completedAt: null, createdBy: 'Ana', createdByMe: false, joined: true, members: [], ...o };
}

describe('ChallengesService', () => {
  const expire = vi.fn();
  let service: ChallengesService;

  beforeEach(async () => {
    forgetToken();
    setOnline(true);
    expire.mockClear();
    await db.clearAll();
    TestBed.configureTestingModule({ providers: [{ provide: SessionService, useValue: { expire } }] });
    service = TestBed.inject(ChallengesService);
  });
  afterEach(() => vi.unstubAllGlobals());

  it('lists from the server and keeps a copy for offline', async () => {
    fakeServer(() => json([challenge()]));
    expect(await service.list()).toEqual({ items: [challenge()], stale: false });
    setOnline(false);
    expect(await service.list()).toEqual({ items: [challenge()], stale: true });
    expect(await service.get('c1')).toEqual(challenge());
    expect(await service.get('other')).toBeNull();
  });

  it('a lost session sends to login; a challenge that is not mine is null', async () => {
    fakeServer(() => json({ error: 'x' }, 401));
    expect(await service.list()).toEqual({ items: [], stale: true });
    expect(expire).toHaveBeenCalled();
    fakeServer(() => json({ error: 'x' }, 404));
    expect(await service.get('c1')).toBeNull();
    fakeServer(() => json({ error: 'x' }, 500));
    expect(await service.get('c1')).toBeNull();
  });

  it('creates, joins, declines and leaves through the API', async () => {
    const calls = fakeServer((c) => (c.url.endsWith('/decline') || c.url.endsWith('/leave') ? empty() : json(challenge())));
    await service.create({ title: 'J', target: 5, startsOn: '2026-12-01', endsOn: '2026-12-31', people: ['u2'], tripId: null });
    await service.join('c1');
    await service.decline('c1');
    await service.leave('c1');
    expect(calls.map((c) => `${c.method} ${c.url}`)).toEqual(['POST /api/challenges', 'POST /api/challenges/c1/join',
      'POST /api/challenges/c1/decline', 'POST /api/challenges/c1/leave']);
    expect(calls[0].body).toMatchObject({ people: ['u2'], target: 5 });
  });

  it("says where the group stands, never anyone's own count", () => {
    const today = new Date(2026, 11, 21);
    expect(progressText(challenge())).toBe('7 de 20 lugares');
    expect(progressText(challenge({ target: 1, progress: 0 }))).toBe('0 de 1 lugar');
    expect(stateText(challenge(), today)).toBe('Faltam 10 dias.');
    expect(stateText(challenge({ endsOn: '2026-12-22' }), today)).toBe('Falta 1 dia.');
    expect(stateText(challenge({ endsOn: '2026-12-21' }), today)).toBe('Último dia.');
    expect(stateText(challenge({ state: 'UPCOMING', startsOn: '2026-12-22' }), today)).toBe('Começa amanhã.');
    expect(stateText(challenge({ state: 'UPCOMING', startsOn: '2027-01-01' }), today)).toBe('Começa em 11 dias.');
    expect(stateText(challenge({ state: 'COMPLETED' }), today)).toBe('Meta batida pelo grupo.');
    expect(stateText(challenge({ state: 'ENDED' }), today)).toBe('O período acabou antes da meta.');
    expect(stateText(challenge())).toMatch(/^(Falta|Último|Faltam)/);
  });
});
