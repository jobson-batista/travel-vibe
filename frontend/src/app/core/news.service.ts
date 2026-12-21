import { Injectable, computed, effect, inject, signal } from '@angular/core';
import { Subject } from 'rxjs';
import { api } from './api';
import { FriendNews } from './models';
import { SessionService } from './session.service';
import { SyncService } from './sync.service';

const NONE: FriendNews = { requests: 0, places: 0 };

/**
 * The number on the "Amigos" tab: friend requests to answer plus friends' new places. Refreshed after every sync
 * (each minute, and when the connection returns) and when the app comes back to the foreground.
 */
@Injectable({ providedIn: 'root' })
export class NewsService {
  private readonly session = inject(SessionService);
  private readonly news = signal<FriendNews>(NONE);
  readonly total = computed(() => this.news().requests + this.news().places);
  /** What the badge shows; empty hides it. */
  readonly label = computed(() => (this.total() > 99 ? '99+' : this.total() ? String(this.total()) : ''));
  /** The "Amigos" tab was tapped: the feed, if already open, loads what the number announced. */
  readonly tabTapped = new Subject<void>();
  /** Only the newest answer counts, so a slow one never brings back a number already cleared. */
  private lastCall = 0;

  constructor() {
    inject(SyncService).events.subscribe((e) => { if (e.type === 'ok') this.refresh(); });
    document.addEventListener('visibilitychange', () => {
      if (document.visibilityState === 'visible') this.refresh();
    });
    effect(() => {
      if (this.session.me()) return;
      this.lastCall++;
      this.news.set(NONE);
    });
  }

  refresh(): Promise<void> {
    return this.load(() => api.get<FriendNews>('/api/friends/news'));
  }

  /** The feed was shown up to the place created at {@code until}. */
  feedSeen(until: string): Promise<void> {
    return this.load(() => api.put<FriendNews>('/api/feed/seen', { until }));
  }

  private async load(request: () => Promise<FriendNews>): Promise<void> {
    if (!this.session.me() || !navigator.onLine) return;
    const call = ++this.lastCall;
    try {
      const news = await request();
      if (call === this.lastCall) this.news.set(news);
    } catch { /* offline, server error or expired session (the sync handles it): keep the last number */ }
  }
}
