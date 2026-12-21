// Sends the operation queue to the server when online and refreshes the local mirror.
import { Injectable, signal } from '@angular/core';
import { Subject } from 'rxjs';
import { api, ApiError } from './api';
import * as db from './db';
import { Place, QueueOp } from './models';

export type SyncEvent =
  | { type: 'session-expired' }
  | { type: 'dropped'; message: string }
  /** {@code sent}: changes the server accepted in this round (0 when there was nothing to send). */
  | { type: 'ok'; sent: number };

function placeBody(p: Place) {
  const { name, type, latitude, longitude, address, city, rating, comment, visitedOn, updatedAt } = p;
  const { tipOrder = null, tipAvoid = null, priceLevel = null, bestTime = null, otherNotes = null, tripId = null } = p;
  return { name, type, latitude, longitude, address, city, rating, comment, visitedOn, updatedAt,
    tipOrder, tipAvoid, priceLevel, bestTime, otherNotes, tripId };
}

/** true when it is worth retrying later (no network, server down, rate limit, stale CSRF). */
const transient = (e: unknown) => !(e instanceof ApiError) || e.offline || e.status >= 500 || e.status === 429 || e.status === 403;

@Injectable({ providedIn: 'root' })
export class SyncService {
  readonly online = signal(navigator.onLine);
  readonly syncing = signal(false);
  readonly pending = signal(0);
  readonly events = new Subject<SyncEvent>();
  private runAgain = false;

  constructor() {
    window.addEventListener('online', () => { this.online.set(true); this.sync(); });
    window.addEventListener('offline', () => this.online.set(false));
    this.refreshPending();
  }

  async refreshPending(): Promise<void> {
    this.pending.set((await db.fullQueue()).length);
  }

  private async execute(op: QueueOp): Promise<void> {
    switch (op.type) {
      case 'savePlace': {
        const local = await db.myPlace(op.placeId);
        if (!local) return;
        const saved = await api.put<Place>(`/api/places/${op.placeId}`, placeBody(local));
        // Keeps the local version if it changed while the upload was in flight.
        const current = await db.myPlace(op.placeId);
        if (current && current.updatedAt === local.updatedAt) {
          const localPhotos = new Set(current.photos);
          await db.put('places', { ...saved, photos: saved.photos.filter((f) => localPhotos.has(f)) });
        }
        return;
      }
      case 'uploadPhoto': {
        const photo = await db.localPhoto(op.photoId);
        if (!photo) return;
        const form = new FormData();
        form.append('file', photo.blob, `${op.photoId}.jpg`);
        await api.put(`/api/places/${op.placeId}/photos/${op.photoId}`, form);
        await db.photoUploaded(op.photoId, op.placeId);
        return;
      }
      case 'deletePhoto':
        await api.delete(`/api/photos/${op.photoId}`);
        return;
      case 'deletePlace':
        await api.delete(`/api/places/${op.placeId}`);
        return;
    }
  }

  async sync(): Promise<void> {
    if (this.syncing()) {
      this.runAgain = true;
      return;
    }
    if (!navigator.onLine) return;
    this.syncing.set(true);
    try {
      let sent = 0;
      for (;;) {
        const op = await db.firstOp();
        if (!op) break;
        try {
          await this.execute(op);
          await db.removeOp(op.seq!);
          sent++;
        } catch (e) {
          if (e instanceof ApiError && e.status === 401) {
            this.events.next({ type: 'session-expired' }); // the queue stays for the next sign-in
            return;
          }
          if (transient(e)) return;
          // Permanent error (data rejected by the server): drop it so the queue does not get stuck.
          await db.removeOp(op.seq!);
          this.events.next({ type: 'dropped', message: (e as Error).message });
        } finally {
          await this.refreshPending();
        }
      }
      await db.replaceMyPlaces(await api.get<Place[]>('/api/places'));
      this.events.next({ type: 'ok', sent });
    } catch (e) {
      if (e instanceof ApiError && e.status === 401) this.events.next({ type: 'session-expired' });
    } finally {
      this.syncing.set(false);
      await this.refreshPending();
      if (this.runAgain) {
        this.runAgain = false;
        setTimeout(() => this.sync(), 0);
      }
    }
  }
}
