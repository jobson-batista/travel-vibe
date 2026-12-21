import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { Subject } from 'rxjs';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { AchievementsService, nextMilestones } from './achievements.service';
import { forgetToken } from './api';
import * as db from './db';
import { AchievementView, Me, Progress } from './models';
import { SessionService } from './session.service';
import { SyncEvent, SyncService } from './sync.service';
import { UiService } from './ui.service';
import { empty, fakeServer, json, setOnline } from '../../testing/helpers';

const ana: Me = { id: 'u1', name: 'Ana', username: 'ana', email: 'ana@x.com' };

function achievement(o: Partial<AchievementView>): AchievementView {
  return { code: 'X', track: 'x', title: 'X', description: '', unlocked: false, unlockedAt: null, fresh: false,
    progress: 0, target: 1, remaining: 'Falta 1 lugar', ...o };
}

const progress = (achievements: AchievementView[]): Progress => ({
  collection: { places: 3, cities: 2, types: 2, typesTotal: 10, trips: 1, photos: 4 }, achievements });

describe('AchievementsService', () => {
  const events = new Subject<SyncEvent>();
  const me = signal<Me | null>(null);
  const url = { value: '/places' };
  const showToast = vi.fn();
  let service: AchievementsService;

  beforeEach(async () => {
    forgetToken();
    setOnline(true);
    showToast.mockClear();
    url.value = '/places';
    me.set(null);
    await db.clearAll();
    TestBed.configureTestingModule({ providers: [
      { provide: SyncService, useValue: { events } }, { provide: SessionService, useValue: { me } },
      { provide: UiService, useValue: { showToast } },
      { provide: Router, useValue: { get url() { return url.value; } } }] });
    service = TestBed.inject(AchievementsService);
    TestBed.tick();
  });
  afterEach(() => vi.unstubAllGlobals());

  it('loads after sign-in and celebrates a new achievement once', async () => {
    const calls = fakeServer((c) => (c.method === 'GET'
      ? json(progress([achievement({ code: 'FIRST_PLACE', title: 'Primeira parada', unlocked: true, fresh: true })]))
      : empty()));
    me.set(ana);
    TestBed.tick();
    await vi.waitFor(() => expect(showToast).toHaveBeenCalledWith('Conquista nova: Primeira parada', 'ok'));
    await vi.waitFor(() => expect(calls.at(-1)).toMatchObject({ method: 'PUT', url: '/api/me/achievements/seen' }));
    expect(service.progress()?.achievements[0].fresh).toBe(false);
    expect((await db.cacheGet<Progress>('progress'))?.achievements[0].fresh).toBe(false);
    expect(service.unlockedCount()).toBe(1);
  });

  it('refreshes only after a sync that sent something, and not on the achievements screen', async () => {
    me.set(ana);
    const calls = fakeServer(() => json(progress([
      achievement({ title: 'A', unlocked: true, fresh: true }), achievement({ title: 'B', unlocked: true, fresh: true })])));
    TestBed.tick();
    await vi.waitFor(() => expect(showToast).toHaveBeenCalledWith('2 conquistas novas', 'ok'));
    const before = calls.length;
    events.next({ type: 'ok', sent: 0 });
    expect(calls.length).toBe(before);

    url.value = '/account/achievements';
    showToast.mockClear();
    events.next({ type: 'ok', sent: 2 });
    await vi.waitFor(() => expect(calls.length).toBeGreaterThan(before));
    expect(showToast).not.toHaveBeenCalled();
  });

  it('offline keeps the copy on the device; a failed "seen" is tried again later', async () => {
    await db.cachePut('progress', progress([achievement({ unlocked: true })]));
    setOnline(false);
    me.set(ana);
    TestBed.tick();
    await vi.waitFor(() => expect(service.progress()?.collection.places).toBe(3));

    setOnline(true);
    url.value = '/account/achievements';
    fakeServer((c) => (c.method === 'GET' ? json(progress([achievement({ unlocked: true, fresh: true })]))
      : json({ error: 'x' }, 500)));
    await service.refresh();
    await service.markSeen();
    expect(service.progress()?.achievements[0].fresh).toBe(true);

    fakeServer(() => { throw new TypeError('offline'); });
    await service.refresh();
    expect(service.progress()?.achievements[0].fresh).toBe(true);
    me.set(null);
    TestBed.tick();
    expect(service.progress()).toBeNull();
  });

  it('picks the next milestone of each open track', () => {
    const list = [
      achievement({ code: 'FIRST_PLACE', track: 'places', unlocked: true }),
      achievement({ code: 'PLACES_10', track: 'places' }),
      achievement({ code: 'PLACES_50', track: 'places' }),
      achievement({ code: 'CITIES_5', track: 'cities' }),
    ];
    expect(nextMilestones(list).map((a) => a.code)).toEqual(['PLACES_10', 'CITIES_5']);
  });
});
