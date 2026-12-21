import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Subject } from 'rxjs';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { forgetToken } from './api';
import { Me } from './models';
import { NewsService } from './news.service';
import { SessionService } from './session.service';
import { SyncEvent, SyncService } from './sync.service';
import { fakeServer, flush, json, setOnline } from '../../testing/helpers';

const ana: Me = { id: 'u1', name: 'Ana', username: 'ana', email: 'ana@x.com' };

describe('NewsService', () => {
  const events = new Subject<SyncEvent>();
  const me = signal<Me | null>(ana);
  let news: NewsService;

  beforeEach(() => {
    forgetToken();
    setOnline(true);
    me.set(ana);
    TestBed.configureTestingModule({ providers: [
      { provide: SyncService, useValue: { events } }, { provide: SessionService, useValue: { me } }] });
    news = TestBed.inject(NewsService);
    TestBed.tick();
  });
  afterEach(() => vi.unstubAllGlobals());

  it('adds friend requests and new places after a sync', async () => {
    const calls = fakeServer(() => json({ requests: 1, places: 1 }));
    expect(news.label()).toBe('');
    events.next({ type: 'dropped', message: 'x' });
    expect(calls).toHaveLength(0);
    events.next({ type: 'ok', sent: 0 });
    await vi.waitFor(() => expect(news.label()).toBe('2'));
    expect(calls).toMatchObject([{ method: 'GET', url: '/api/friends/news' }]);
  });

  it('refreshes when the app comes back to the foreground', async () => {
    fakeServer(() => json({ requests: 0, places: 3 }));
    const state = vi.spyOn(document, 'visibilityState', 'get').mockReturnValue('hidden');
    document.dispatchEvent(new Event('visibilitychange'));
    await flush();
    expect(news.total()).toBe(0);
    state.mockReturnValue('visible');
    document.dispatchEvent(new Event('visibilitychange'));
    await vi.waitFor(() => expect(news.total()).toBe(3));
    state.mockRestore();
  });

  it('shortens a number that does not fit', async () => {
    fakeServer(() => json({ requests: 0, places: 99 }));
    await news.refresh();
    expect(news.label()).toBe('99');
    fakeServer(() => json({ requests: 1, places: 99 }));
    await news.refresh();
    expect(news.label()).toBe('99+');
  });

  it('marks the feed as seen and ignores a slower, older answer', async () => {
    let release!: () => void;
    const gate = new Promise<void>((r) => (release = r));
    const calls = fakeServer(async (c) => {
      if (c.method === 'PUT') return json({ requests: 1, places: 0 });
      await gate;
      return json({ requests: 1, places: 4 });
    });
    const slow = news.refresh();
    await news.feedSeen('2026-01-10T10:00:00Z');
    expect(calls[1]).toMatchObject({ method: 'PUT', url: '/api/feed/seen', body: { until: '2026-01-10T10:00:00Z' } });
    release();
    await slow;
    expect(news.total()).toBe(1);
  });

  it('keeps the number offline or on a server error, and clears it when the user leaves', async () => {
    fakeServer(() => json({ requests: 2, places: 0 }));
    await news.refresh();
    fakeServer(() => json({}, 500));
    await news.refresh();
    expect(news.total()).toBe(2);
    setOnline(false);
    const calls = fakeServer(() => json({ requests: 9, places: 9 }));
    await news.refresh();
    expect(news.total()).toBe(2);
    setOnline(true);
    me.set(null);
    TestBed.tick();
    await news.refresh();
    expect(news.total()).toBe(0);
    expect(calls).toHaveLength(0);
  });
});
