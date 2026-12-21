import { Injectable, computed, effect, inject, signal, untracked } from '@angular/core';
import { Router } from '@angular/router';
import { api } from './api';
import * as db from './db';
import { AchievementView, Progress } from './models';
import { SessionService } from './session.service';
import { SyncService } from './sync.service';
import { UiService } from './ui.service';

const CACHE_KEY = 'progress';
const ACHIEVEMENTS_URL = '/account/achievements';

/**
 * The user's collection and achievements. The server works them out; the device keeps the last copy for offline.
 * Refreshed after a sync that sent something (a new place or photo may unlock one) and when a screen asks.
 * A new achievement is celebrated once, quietly, then marked as seen.
 */
@Injectable({ providedIn: 'root' })
export class AchievementsService {
  private readonly session = inject(SessionService);
  private readonly ui = inject(UiService);
  private readonly router = inject(Router);
  readonly progress = signal<Progress | null>(null);
  /** The next milestone of each track still open, in catalog order. */
  readonly next = computed(() => nextMilestones(this.progress()?.achievements ?? []));
  readonly unlockedCount = computed(() => this.progress()?.achievements.filter((a) => a.unlocked).length ?? 0);
  private lastCall = 0;

  constructor() {
    inject(SyncService).events.subscribe((e) => { if (e.type === 'ok' && e.sent > 0) this.refresh(); });
    effect(() => {
      const me = this.session.me();
      untracked(() => {
        this.lastCall++;
        this.progress.set(null);
        if (me) this.load();
      });
    });
  }

  private async load(): Promise<void> {
    const cached = await db.cacheGet<Progress>(CACHE_KEY);
    if (cached && !this.progress()) this.progress.set(cached);
    await this.refresh();
  }

  /** Asks the server; offline or on error keeps the copy on the device. */
  async refresh(): Promise<void> {
    if (!this.session.me() || !navigator.onLine) return;
    const call = ++this.lastCall;
    try {
      const p = await api.get<Progress>('/api/me/progress');
      if (call !== this.lastCall) return;
      this.progress.set(p);
      await db.cachePut(CACHE_KEY, p);
      const fresh = p.achievements.filter((a) => a.fresh);
      // The achievements screen highlights them itself.
      if (fresh.length && !this.router.url.startsWith(ACHIEVEMENTS_URL)) {
        this.ui.showToast(fresh.length === 1 ? `Conquista nova: ${fresh[0].title}` : `${fresh.length} conquistas novas`, 'ok');
        await this.markSeen();
      }
    } catch { /* keep what is on the screen */ }
  }

  /** The new achievements were shown: they are not celebrated again. */
  async markSeen(): Promise<void> {
    const p = this.progress();
    if (!p?.achievements.some((a) => a.fresh)) return;
    try {
      await api.put('/api/me/achievements/seen', {});
    } catch {
      return; // try again next time
    }
    const seen = { ...p, achievements: p.achievements.map((a) => ({ ...a, fresh: false })) };
    this.progress.set(seen);
    await db.cachePut(CACHE_KEY, seen);
  }
}

export function nextMilestones(list: AchievementView[]): AchievementView[] {
  const tracks = new Set<string>();
  return list.filter((a) => {
    if (a.unlocked || tracks.has(a.track)) return false;
    tracks.add(a.track);
    return true;
  });
}
