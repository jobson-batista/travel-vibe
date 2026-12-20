// Friends' places, "Quero ir" and helpers for "Perto de mim" and the city guide.
// Lists are kept in IndexedDB so they also work offline on the road.
import { Injectable, inject } from '@angular/core';
import { api, ApiError } from './api';
import * as db from './db';
import { Place } from './models';
import { SessionService } from './session.service';
import { UiService } from './ui.service';

export interface Loaded<T> {
  items: T;
  /** true when this is the copy saved on the device (offline or the server failed). */
  stale: boolean;
}

@Injectable({ providedIn: 'root' })
export class ExploreService {
  private readonly session = inject(SessionService);
  private readonly ui = inject(UiService);

  /** Every place of my accepted friends. */
  friendPlaces(): Promise<Loaded<Place[]>> {
    return this.load('friendPlaces', '/api/friends/places');
  }

  /** My "Quero ir" list. */
  saved(): Promise<Loaded<Place[]>> {
    return this.load('saved', '/api/saved');
  }

  /** My places (device mirror, always available) plus my friends' places. */
  async everything(): Promise<Loaded<Place[]>> {
    const [mine, friends] = await Promise.all([db.myPlaces(), this.friendPlaces()]);
    return { items: [...mine.map((p) => ({ ...p, mine: true })), ...friends.items], stale: friends.stale };
  }

  /** Adds or removes the place from "Quero ir". Needs a connection. Returns the new state, or null on failure. */
  async toggleSaved(place: Place): Promise<boolean | null> {
    const next = !place.saved;
    try {
      if (next) await api.put(`/api/saved/${place.id}`, {});
      else await api.delete(`/api/saved/${place.id}`);
    } catch (e) {
      if (e instanceof ApiError && e.status === 401) { this.session.expire(); return null; }
      const err = e as ApiError;
      this.ui.showToast(err.offline ? 'Sem conexão. Salvar em "Quero ir" precisa de internet.' : err.message, 'error');
      return null;
    }
    // Keeps the device copies in step, so the badge is right offline too.
    for (const key of ['friendPlaces', 'feed']) {
      const list = await db.cacheGet<Place[]>(key);
      if (list) await db.cachePut(key, list.map((p) => (p.id === place.id ? { ...p, saved: next } : p)));
    }
    const saved = (await db.cacheGet<Place[]>('saved')) ?? [];
    await db.cachePut('saved', next ? [{ ...place, saved: true }, ...saved.filter((p) => p.id !== place.id)]
      : saved.filter((p) => p.id !== place.id));
    this.ui.showToast(next ? 'Salvo em "Quero ir".' : 'Removido de "Quero ir".', 'ok');
    return next;
  }

  private async load(key: string, path: string): Promise<Loaded<Place[]>> {
    if (navigator.onLine) {
      try {
        const items = await api.get<Place[]>(path);
        await db.cachePut(key, items);
        return { items, stale: false };
      } catch (e) {
        if (e instanceof ApiError && e.status === 401) this.session.expire();
      }
    }
    return { items: (await db.cacheGet<Place[]>(key)) ?? [], stale: true };
  }
}

/** Distance in km between two points (haversine). */
export function distanceKm(lat1: number, lon1: number, lat2: number, lon2: number): number {
  const rad = Math.PI / 180;
  const dLat = (lat2 - lat1) * rad;
  const dLon = (lon2 - lon1) * rad;
  const a = Math.sin(dLat / 2) ** 2 + Math.cos(lat1 * rad) * Math.cos(lat2 * rad) * Math.sin(dLon / 2) ** 2;
  return 6371 * 2 * Math.asin(Math.sqrt(a));
}

export function formatDistance(km: number): string {
  if (km < 1) return `${Math.round(km * 1000 / 10) * 10} m`;
  return `${km < 10 ? km.toFixed(1).replace('.', ',') : Math.round(km)} km`;
}

/** City names compared without case or accents ("São Paulo" = "sao paulo"). */
export function normalize(text: string | null | undefined): string {
  return (text || '').normalize('NFD').replace(/\p{Diacritic}/gu, '').trim().toLowerCase();
}

export const googleMapsUrl = (p: Place) => `https://www.google.com/maps/dir/?api=1&destination=${p.latitude},${p.longitude}`;
export const wazeUrl = (p: Place) => `https://waze.com/ul?ll=${p.latitude},${p.longitude}&navigate=yes`;
export const PRICE_LABELS = ['', '$', '$$', '$$$', '$$$$'];

/** Current position, or an error message in Portuguese. */
export function currentPosition(): Promise<GeolocationPosition> {
  return new Promise((resolve, reject) => {
    if (!('geolocation' in navigator)) { reject(new Error('Este aparelho não oferece localização.')); return; }
    navigator.geolocation.getCurrentPosition(resolve, (e) => reject(new Error(e.code === 1
      ? 'Permissão de localização negada. Libere nas configurações do navegador.'
      : 'Não foi possível obter sua localização. Tente de novo.')), { enableHighAccuracy: true, timeout: 15000, maximumAge: 60000 });
  });
}
