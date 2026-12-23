import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { forgetToken } from './api';
import * as db from './db';
import { Trip } from './models';
import { SessionService } from './session.service';
import { TripsService } from './trips.service';
import { empty, fakeServer, json, setOnline } from '../../testing/helpers';

const trip = (id = 't1'): Trip => ({ id, name: 'Serra', startedOn: '2026-01-10', endedOn: null, placeCount: 0,
  mine: true, authorName: null, places: null });

describe('TripsService', () => {
  const session = { expire: vi.fn() };
  let trips: TripsService;

  beforeEach(async () => {
    forgetToken();
    setOnline(true);
    vi.clearAllMocks();
    await db.clearAll();
    TestBed.configureTestingModule({ providers: [{ provide: SessionService, useValue: session }] });
    trips = TestBed.inject(TripsService);
  });
  afterEach(() => vi.unstubAllGlobals());

  it('lists my trips and keeps them for offline', async () => {
    fakeServer(() => json([trip()]));
    expect(await trips.mine()).toEqual({ items: [trip()], stale: false });
    setOnline(false);
    expect(await trips.mine()).toEqual({ items: [trip()], stale: true });
  });

  it('uses the copy when the server fails and ends an expired session', async () => {
    fakeServer(() => json({}, 401));
    expect(await trips.mine()).toEqual({ items: [], stale: true });
    expect(session.expire).toHaveBeenCalled();
  });

  it('opens a trip, falling back to the copy only when there is no answer', async () => {
    fakeServer(() => json(trip()));
    expect(await trips.get('t1')).toEqual(trip());
    vi.stubGlobal('fetch', vi.fn(() => Promise.reject(new TypeError('offline'))));
    expect(await trips.get('t1')).toEqual(trip());
    expect(await trips.get('t2')).toBeNull();
    fakeServer(() => json({}, 404));
    expect(await trips.get('t1')).toBeNull();
    fakeServer(() => json({}, 401));
    expect(await trips.get('t1')).toBeNull();
    expect(session.expire).toHaveBeenCalled();
  });

  it('creates, edits, deletes and manages participants', async () => {
    const calls = fakeServer((c) => (c.method === 'DELETE' ? empty() : json(trip())));
    const input = { name: 'Serra', startedOn: '2026-01-10', endedOn: null };
    await trips.create(input);
    await trips.update('t1', input);
    await trips.remove('t1');
    await trips.addMember('t1', 'beto');
    await trips.removeMember('t1', 'u2');
    expect(calls.map((c) => `${c.method} ${c.url}`)).toEqual([
      'POST /api/trips', 'PUT /api/trips/t1', 'DELETE /api/trips/t1', 'POST /api/trips/t1/members',
      'DELETE /api/trips/t1/members/u2']);
    expect(calls[3].body).toEqual({ login: 'beto' });
  });

  it('plans stops, keeps each answer for offline and inserts a stop in road order', async () => {
    const stop = (id: string) => ({ id, day: null, name: id, latitude: 0, longitude: 0, note: null, sourcePlaceId: null, visitedPlaceId: null });
    let stops = [stop('a'), stop('b')];
    const calls = fakeServer((c) => {
      if (c.method === 'POST' && c.url.endsWith('/stops')) stops = [...stops, stop('new')];
      if (c.method === 'PUT' && c.url.endsWith('/stops')) stops = (c.body as { ids: string[] }).ids.map(stop);
      return json({ ...trip(), stops });
    });
    const s = { name: 'Posto', latitude: -3, longitude: -38 };
    await trips.updateStop('t1', 'a', { name: 'A', day: null, note: null });
    await trips.removeStop('t1', 'a');
    await trips.route('t1');
    const inserted = await trips.insertStop('t1', s, 1);
    expect(inserted.stops!.map((x) => x.id)).toEqual(['a', 'new', 'b']);
    expect(calls.map((c) => `${c.method} ${c.url}`)).toEqual([
      'PUT /api/trips/t1/stops/a', 'DELETE /api/trips/t1/stops/a', 'POST /api/trips/t1/route',
      'POST /api/trips/t1/stops', 'PUT /api/trips/t1/stops',
    ]);
    expect((await db.cacheGet<Trip>('trip:t1'))!.stops!.length).toBe(3);
    // At the end: no reordering.
    expect((await trips.insertStop('t1', s, 9)).stops!.at(-1)!.id).toBe('new');
    expect(calls.at(-1)!.method).toBe('POST');
  });
});
