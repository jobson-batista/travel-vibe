import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { forgetToken } from './api';
import * as db from './db';
import { SyncEvent, SyncService } from './sync.service';
import { Call, empty, fakeServer, flush, json, place, setOnline } from '../../testing/helpers';

describe('SyncService (offline queue)', () => {
  let events: SyncEvent[];

  function service(): SyncService {
    const s = TestBed.inject(SyncService);
    events = [];
    s.events.subscribe((e) => events.push(e));
    return s;
  }

  /** The server: answers each change with {@code answer}, and GET /api/places with {@code list}. */
  function server(answer: (c: Call) => Response, list = [place({ name: 'Servidor' })]) {
    return fakeServer((c) => (c.method === 'GET' && c.url === '/api/places' ? json(list) : answer(c)));
  }

  beforeEach(async () => {
    forgetToken();
    setOnline(true);
    await db.clearAll();
  });
  afterEach(() => vi.unstubAllGlobals());

  it('sends a saved place with its tips and trip, then mirrors the server list', async () => {
    await db.savePlaceLocal(place({ tipOrder: 'Sopa', priceLevel: 2, otherNotes: 'Leve casaco' }));
    const calls = server((c) => json({ ...place(), ...(c.body as object), photos: [] }));
    const s = service();
    await s.sync();
    expect(calls[0]).toMatchObject({ method: 'PUT', url: '/api/places/p1' });
    expect(calls[0].body).toMatchObject({ name: 'Cantina', tipOrder: 'Sopa', priceLevel: 2, tipAvoid: null,
      bestTime: null, otherNotes: 'Leve casaco', tripId: null });
    expect(await db.fullQueue()).toEqual([]);
    expect((await db.myPlace('p1'))?.name).toBe('Servidor');
    expect(s.pending()).toBe(0);
    expect(s.syncing()).toBe(false);
    expect(events).toEqual([{ type: 'ok', sent: 1 }]);
  });

  it('keeps the newer local copy when the place changed while it was being sent', async () => {
    await db.savePlaceLocal(place());
    let release!: () => void;
    const gate = new Promise<void>((r) => (release = r));
    let sending!: () => void;
    const sent = new Promise<void>((r) => (sending = r));
    fakeServer(async (c) => {
      if (c.method === 'GET') return json({}, 500); // no refresh afterwards, so the kept copy is what remains
      sending(); // the place was read and is on its way: only now is the local edit "during the send"
      await gate;
      return json({ ...place(), name: 'Enviado' });
    });
    const s = service();
    const running = s.sync();
    await sent;
    await db.put('places', place({ name: 'Editado', updatedAt: '2026-01-11T00:00:00Z' }));
    release();
    await running;
    expect((await db.myPlace('p1'))?.name).toBe('Editado');
  });

  it('keeps only the photos the phone already has after saving', async () => {
    await db.savePlaceLocal(place({ photos: ['a'] }));
    // The server lists a photo still uploading from another step; the list refresh fails afterwards.
    fakeServer((c) => (c.method === 'PUT' ? json({ ...place(), photos: ['a', 'b'] }) : json({}, 500)));
    await service().sync();
    expect((await db.myPlace('p1'))?.photos).toEqual(['a']);
  });

  it('uploads a photo, deletes one and deletes a place', async () => {
    await db.savePlaceLocal(place(), [{ id: 'f1', placeId: 'p1', blob: new Blob(['x']) }], ['f0']);
    await db.removeOp((await db.firstOp())!.seq!); // only the photo work is left
    await db.put('queue', { type: 'deletePlace', placeId: 'p9' });
    const calls = server(() => empty(), [place({ photos: [] })]);
    await service().sync();
    expect(calls.slice(0, 3).map((c) => `${c.method} ${c.url}`)).toEqual([
      'PUT /api/places/p1/photos/f1', 'DELETE /api/photos/f0', 'DELETE /api/places/p9']);
    expect(calls[0].body).toBeInstanceOf(FormData);
    expect(await db.localPhoto('f1')).toBeUndefined();
  });

  it('skips work whose local data is gone', async () => {
    await db.put('queue', { type: 'savePlace', placeId: 'missing' });
    await db.put('queue', { type: 'uploadPhoto', placeId: 'p1', photoId: 'missing' });
    const calls = server(() => empty(), []);
    await service().sync();
    expect(calls.map((c) => c.method)).toEqual(['GET']);
    expect(await db.fullQueue()).toEqual([]);
  });

  it('stops and keeps the queue when the session expired', async () => {
    await db.savePlaceLocal(place());
    server(() => json({ error: 'Faça login.' }, 401));
    const s = service();
    await s.sync();
    expect(events).toEqual([{ type: 'session-expired' }]);
    expect(s.pending()).toBe(1);
  });

  it('keeps the queue for later on temporary failures', async () => {
    for (const status of [500, 429]) {
      await db.clearAll();
      await db.savePlaceLocal(place());
      server(() => json({}, status));
      const s = service();
      await s.sync();
      expect(s.pending()).toBe(1);
      expect(events).toEqual([]);
    }
    vi.stubGlobal('fetch', vi.fn(() => Promise.reject(new TypeError('offline'))));
    await service().sync();
    expect((await db.fullQueue()).length).toBe(1);
  });

  it('drops work the server rejects for good, so the queue does not get stuck', async () => {
    await db.savePlaceLocal(place());
    server(() => json({ error: 'Nome muito longo.' }, 400));
    const s = service();
    await s.sync();
    expect(events).toEqual([{ type: 'dropped', message: 'Nome muito longo.' }, { type: 'ok', sent: 0 }]);
    expect(s.pending()).toBe(0);
  });

  it('reports an expired session found while refreshing the list', async () => {
    fakeServer(() => json({}, 401));
    await service().sync();
    expect(events).toEqual([{ type: 'session-expired' }]);
  });

  it('ignores other failures while refreshing the list', async () => {
    fakeServer(() => json({}, 500));
    const s = service();
    await s.sync();
    expect(events).toEqual([]);
    expect(s.syncing()).toBe(false);
  });

  it('does nothing offline', async () => {
    setOnline(false);
    const calls = fakeServer();
    await service().sync();
    expect(calls).toEqual([]);
  });

  it('runs once more when asked while already running', async () => {
    let release!: () => void;
    const gate = new Promise<void>((r) => (release = r));
    let lists = 0;
    fakeServer(async () => { lists++; if (lists === 1) await gate; return json([]); });
    const s = service();
    const first = s.sync();
    await flush();
    await s.sync(); // returns at once, marked to run again
    release();
    await first;
    await new Promise((r) => setTimeout(r, 20));
    expect(lists).toBe(2);
  });

  it('follows the connection and syncs when it comes back', async () => {
    const calls = fakeServer(() => json([]));
    const s = service();
    window.dispatchEvent(new Event('offline'));
    expect(s.online()).toBe(false);
    window.dispatchEvent(new Event('online'));
    expect(s.online()).toBe(true);
    await new Promise((r) => setTimeout(r, 20));
    expect(calls.some((c) => c.url === '/api/places')).toBe(true);
  });
});
