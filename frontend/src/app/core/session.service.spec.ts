import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { Subject } from 'rxjs';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { forgetToken } from './api';
import * as db from './db';
import { Me } from './models';
import { SessionService } from './session.service';
import { SyncEvent, SyncService } from './sync.service';
import { UiService } from './ui.service';
import { empty, fakeServer, json, place, setOnline } from '../../testing/helpers';

const ana: Me = { id: 'u1', name: 'Ana', username: 'ana', email: 'ana@x.com' };

describe('SessionService', () => {
  const sync = { events: new Subject<SyncEvent>(), sync: vi.fn(), refreshPending: vi.fn() };
  const ui = { showToast: vi.fn(), confirm: vi.fn() };
  const router = { navigateByUrl: vi.fn(), navigate: vi.fn() };
  let session: SessionService;

  beforeEach(async () => {
    forgetToken();
    setOnline(true);
    vi.clearAllMocks();
    await db.clearAll();
    TestBed.configureTestingModule({ providers: [
      { provide: SyncService, useValue: sync }, { provide: UiService, useValue: ui }, { provide: Router, useValue: router }] });
    session = TestBed.inject(SessionService);
  });
  afterEach(() => { vi.unstubAllGlobals(); vi.useRealTimers(); });

  it('opens with the user saved on the device when offline', async () => {
    await db.cachePut('me', ana);
    setOnline(false);
    await session.start();
    expect(session.me()).toEqual(ana);
  });

  it('confirms the session with the server when online', async () => {
    fakeServer(() => json(ana));
    await session.start();
    expect(session.me()).toEqual(ana);
    expect(await db.cacheGet('me')).toEqual(ana);
    expect(sync.sync).toHaveBeenCalled();
  });

  it('forgets the user when the server says the session ended, but keeps it on other failures', async () => {
    await db.cachePut('me', ana);
    fakeServer(() => json({}, 500));
    await session.start();
    expect(session.me()).toEqual(ana);
    fakeServer(() => json({}, 401));
    await session.start();
    expect(session.me()).toBeNull();
  });

  it('clears the device when another person signs in on it', async () => {
    await db.cachePut('me', ana);
    await db.put('places', place());
    const removed: string[] = [];
    vi.stubGlobal('caches', { keys: async () => ['photos-v1', 'app-v1'], delete: async (n: string) => removed.push(n) });
    await session.signIn({ ...ana, id: 'u2' });
    expect(await db.myPlaces()).toEqual([]);
    expect(removed).toEqual(['photos-v1']);
    expect(session.me()?.id).toBe('u2');
  });

  it('keeps the device data when the same person signs in again', async () => {
    await db.cachePut('me', ana);
    await db.put('places', place());
    await session.signIn(ana);
    expect((await db.myPlaces()).length).toBe(1);
  });

  it('updates the user on the device', async () => {
    await session.update({ ...ana, name: 'Ana Souza' });
    expect(session.me()?.name).toBe('Ana Souza');
    expect((await db.cacheGet<Me>('me'))?.name).toBe('Ana Souza');
  });

  it('asks for the welcome screens only for an account that never finished them', async () => {
    expect(session.needsOnboarding()).toBe(false);
    await session.update(ana); // saved by an older version: no flag, nothing to show
    expect(session.needsOnboarding()).toBe(false);
    await session.update({ ...ana, onboarded: false });
    expect(session.needsOnboarding()).toBe(true);
  });

  it('marks the welcome screens as seen on the device and on the server', async () => {
    const calls = fakeServer(() => json({ ...ana, onboarded: true, name: 'Ana Souza' }));
    await session.update({ ...ana, onboarded: false });
    await session.finishOnboarding();
    expect(calls.map((c) => `${c.method} ${c.url}`)).toEqual(['PUT /api/me/onboarding']);
    expect(session.needsOnboarding()).toBe(false);
    expect(session.me()?.name).toBe('Ana Souza');
    expect((await db.cacheGet<Me>('me'))?.onboarded).toBe(true);
    await session.finishOnboarding(); // already seen: nothing more to send
    expect(calls).toHaveLength(1);
  });

  it('keeps the welcome screens as seen on the device when the server cannot be reached', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => { throw new TypeError('offline'); }));
    await session.update({ ...ana, onboarded: false });
    await session.finishOnboarding();
    expect(session.needsOnboarding()).toBe(false);
    expect((await db.cacheGet<Me>('me'))?.onboarded).toBe(true);
  });

  it('does nothing about the welcome screens when nobody is signed in', async () => {
    const calls = fakeServer();
    await session.finishOnboarding();
    expect(calls).toHaveLength(0);
  });

  it('sends to the login when the session expires, once, keeping the queue', async () => {
    session.expire(); // nobody signed in: nothing to do
    expect(ui.showToast).not.toHaveBeenCalled();
    session.me.set(ana);
    sync.events.next({ type: 'session-expired' });
    expect(session.me()).toBeNull();
    expect(router.navigateByUrl).toHaveBeenCalledWith('/login');
    expect(ui.showToast).toHaveBeenCalledWith(expect.stringContaining('continua guardado'), 'error');
  });

  it('tells when the server refused a change', () => {
    sync.events.next({ type: 'dropped', message: 'Nome muito longo.' });
    expect(ui.showToast).toHaveBeenCalledWith('Uma alteração foi recusada pelo servidor: Nome muito longo.', 'error');
  });

  it('signs out only after confirming, warning about changes not yet sent', async () => {
    session.me.set(ana);
    await db.savePlaceLocal(place());
    ui.confirm.mockResolvedValueOnce(false);
    await session.signOut();
    expect(ui.confirm).toHaveBeenCalledWith(expect.stringContaining('1 alteração(ões) ainda não enviada(s)'), 'Sair');
    expect(session.me()).toEqual(ana);

    const calls = fakeServer(() => empty());
    ui.confirm.mockResolvedValueOnce(true);
    await session.signOut();
    expect(calls[0]).toMatchObject({ method: 'POST', url: '/api/auth/logout' });
    expect(await db.fullQueue()).toEqual([]);
    expect(session.me()).toBeNull();
    expect(router.navigateByUrl).toHaveBeenCalledWith('/login');
  });

  it('signs out offline too', async () => {
    session.me.set(ana);
    vi.stubGlobal('fetch', vi.fn(() => Promise.reject(new TypeError('offline'))));
    ui.confirm.mockResolvedValueOnce(true);
    await session.signOut();
    expect(ui.confirm).toHaveBeenCalledWith('Sair da sua conta neste aparelho?', 'Sair');
    expect(session.me()).toBeNull();
  });

  it('syncs every minute while signed in', async () => {
    vi.useFakeTimers();
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({ providers: [
      { provide: SyncService, useValue: sync }, { provide: UiService, useValue: ui }, { provide: Router, useValue: router }] });
    const s = TestBed.inject(SessionService);
    vi.advanceTimersByTime(60000);
    expect(sync.sync).not.toHaveBeenCalled();
    s.me.set(ana);
    vi.advanceTimersByTime(60000);
    expect(sync.sync).toHaveBeenCalledTimes(1);
  });
});
