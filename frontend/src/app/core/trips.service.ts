// My trips (kept on the device for offline use) and a friend's trip by id.
import { Injectable, inject } from '@angular/core';
import { api, ApiError } from './api';
import * as db from './db';
import { Loaded } from './explore.service';
import { Trip } from './models';
import { SessionService } from './session.service';

export interface TripInput {
  name: string;
  startedOn: string;
  endedOn: string | null;
}

@Injectable({ providedIn: 'root' })
export class TripsService {
  private readonly session = inject(SessionService);

  async mine(): Promise<Loaded<Trip[]>> {
    if (navigator.onLine) {
      try {
        const items = await api.get<Trip[]>('/api/trips');
        await db.cachePut('trips', items);
        return { items, stale: false };
      } catch (e) {
        if (e instanceof ApiError && e.status === 401) this.session.expire();
      }
    }
    return { items: (await db.cacheGet<Trip[]>('trips')) ?? [], stale: true };
  }

  /** Trip with its places; the server checks it is mine or a friend's. Cached per trip for offline. */
  async get(id: string): Promise<Trip | null> {
    try {
      const trip = await api.get<Trip>(`/api/trips/${id}`);
      await db.cachePut(`trip:${id}`, trip);
      return trip;
    } catch (e) {
      if (e instanceof ApiError && e.status === 401) { this.session.expire(); return null; }
      if (e instanceof ApiError && e.status === 404) return null;
      return (await db.cacheGet<Trip>(`trip:${id}`)) ?? null;
    }
  }

  create = (t: TripInput) => api.post<Trip>('/api/trips', t);
  update = (id: string, t: TripInput) => api.put<Trip>(`/api/trips/${id}`, t);
  remove = (id: string) => api.delete(`/api/trips/${id}`);
  /** {@code login}: the friend's email or username. Returns the trip with the new participant list. */
  addMember = (id: string, login: string) => api.post<Trip>(`/api/trips/${id}/members`, { login });
  removeMember = (id: string, userId: string) => api.delete(`/api/trips/${id}/members/${userId}`);
}
