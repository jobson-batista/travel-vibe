import { Injectable, inject } from '@angular/core';
import { api, ApiError } from './api';
import * as db from './db';
import { Challenge, ChallengeRequest } from './models';
import { SessionService } from './session.service';

const CACHE_KEY = 'challenges';

/** Group challenges. Answers come from the server; the last list stays on the device for offline. */
@Injectable({ providedIn: 'root' })
export class ChallengesService {
  private readonly session = inject(SessionService);

  async list(): Promise<{ items: Challenge[]; stale: boolean }> {
    if (navigator.onLine) {
      try {
        const items = await api.get<Challenge[]>('/api/challenges');
        await db.cachePut(CACHE_KEY, items);
        return { items, stale: false };
      } catch (e) {
        if (e instanceof ApiError && e.status === 401) this.session.expire();
      }
    }
    return { items: (await db.cacheGet<Challenge[]>(CACHE_KEY)) ?? [], stale: true };
  }

  /** Null when it is not mine to see (or it is gone); the copy on the device when offline. */
  async get(id: string): Promise<Challenge | null> {
    if (navigator.onLine) {
      try {
        return await api.get<Challenge>(`/api/challenges/${id}`);
      } catch (e) {
        if (e instanceof ApiError && (e.status === 404 || e.status === 400)) return null;
      }
    }
    return (await db.cacheGet<Challenge[]>(CACHE_KEY))?.find((c) => c.id === id) ?? null;
  }

  create(r: ChallengeRequest): Promise<Challenge> {
    return api.post<Challenge>('/api/challenges', r);
  }

  join(id: string): Promise<Challenge> {
    return api.post<Challenge>(`/api/challenges/${id}/join`, {});
  }

  decline(id: string): Promise<void> {
    return api.post<void>(`/api/challenges/${id}/decline`, {});
  }

  leave(id: string): Promise<void> {
    return api.post<void>(`/api/challenges/${id}/leave`, {});
  }
}

/** "7 de 20 lugares". */
export function progressText(c: Challenge): string {
  return `${c.progress} de ${c.target} ${c.target === 1 ? 'lugar' : 'lugares'}`;
}

/** Where the challenge stands, in words, from the user's side. */
export function stateText(c: Challenge, today = new Date()): string {
  if (c.state === 'COMPLETED') return 'Meta batida pelo grupo.';
  if (c.state === 'ENDED') return 'O período acabou antes da meta.';
  const [y, m, d] = (c.state === 'UPCOMING' ? c.startsOn : c.endsOn).split('-').map(Number);
  const days = Math.round((new Date(y, m - 1, d).getTime() - new Date(today.getFullYear(), today.getMonth(), today.getDate()).getTime()) / 86400000);
  if (c.state === 'UPCOMING') return days === 1 ? 'Começa amanhã.' : `Começa em ${days} dias.`;
  if (days === 0) return 'Último dia.';
  return days === 1 ? 'Falta 1 dia.' : `Faltam ${days} dias.`;
}
