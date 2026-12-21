import { Injectable, effect, inject, signal, untracked } from '@angular/core';
import { api, ApiError } from './api';
import { currentSubscription, keyBytes, pushSupported } from './push';
import { SessionService } from './session.service';

/**
 * What the Account screen shows about notifications on this device:
 * - `unsupported`: the browser has no Web Push;
 * - `install`: iPhone/iPad in Safari; notifications only work from the app on the Home Screen;
 * - `unavailable`: the server has notifications turned off;
 * - `denied`: blocked in the browser or phone settings;
 * - `off` / `on`; `busy` while asking or saving.
 */
export type PushState = 'unsupported' | 'install' | 'unavailable' | 'denied' | 'off' | 'on' | 'busy';

const isAppleMobile = () =>
  /iPhone|iPad|iPod/.test(navigator.userAgent) || (navigator.userAgent.includes('Macintosh') && navigator.maxTouchPoints > 1);
const isStandalone = () =>
  window.matchMedia?.('(display-mode: standalone)').matches || (navigator as { standalone?: boolean }).standalone === true;

const sameKey = (sub: PushSubscription, key: Uint8Array) => {
  const current = sub.options?.applicationServerKey;
  if (!current) return true; // the browser does not tell: assume it is the same
  const a = new Uint8Array(current);
  return a.length === key.length && a.every((v, i) => v === key[i]);
};

/** Notifications on this device: turn on, turn off and keep the server's list in step after each sign-in. */
@Injectable({ providedIn: 'root' })
export class PushService {
  private readonly session = inject(SessionService);
  readonly state = signal<PushState>('unsupported');
  private serverKey: string | null | undefined;

  constructor() {
    effect(() => {
      const me = this.session.me();
      untracked(() => { if (me) this.refresh(); });
    });
  }

  /** Works out the state and, if this device already has a subscription, saves it for the account in use. */
  async refresh(): Promise<void> {
    if (!pushSupported()) {
      this.state.set(isAppleMobile() && !isStandalone() ? 'install' : 'unsupported');
      return;
    }
    if (Notification.permission === 'denied') {
      this.state.set('denied');
      return;
    }
    const key = await this.key();
    if (key === undefined) {
      // Offline: show what the device knows.
      this.state.set(Notification.permission === 'granted' && (await currentSubscription()) ? 'on' : 'off');
      return;
    }
    if (key === null) {
      this.state.set('unavailable');
      return;
    }
    let sub = await currentSubscription();
    if (sub && !sameKey(sub, keyBytes(key))) {
      // The server's key changed: the old subscription would be refused by the push service.
      await sub.unsubscribe().catch(() => undefined);
      sub = null;
    }
    if (sub && Notification.permission === 'granted') {
      try {
        await this.save(sub);
      } catch { /* try again next time */ }
      this.state.set('on');
    } else {
      this.state.set('off');
    }
  }

  /** Must run from a tap: iPhone only shows the permission prompt then. Returns an error message, or null. */
  async enable(): Promise<string | null> {
    if (this.state() !== 'off') return null;
    this.state.set('busy');
    try {
      const key = await this.key();
      if (!key) {
        this.state.set(key === null ? 'unavailable' : 'off');
        return key === null ? null : 'Sem conexão. Tente de novo quando estiver online.';
      }
      const permission = await Notification.requestPermission();
      if (permission !== 'granted') {
        this.state.set(permission === 'denied' ? 'denied' : 'off');
        return null;
      }
      const reg = await navigator.serviceWorker.ready;
      const sub = await reg.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: keyBytes(key) });
      try {
        await this.save(sub);
      } catch (e) {
        await sub.unsubscribe().catch(() => undefined);
        throw e;
      }
      this.state.set('on');
      return null;
    } catch (e) {
      this.state.set(Notification.permission === 'denied' ? 'denied' : 'off');
      return e instanceof ApiError ? e.message : 'Não foi possível ativar as notificações neste aparelho.';
    }
  }

  async disable(): Promise<string | null> {
    if (this.state() !== 'on') return null;
    this.state.set('busy');
    const sub = await currentSubscription();
    try {
      if (sub) await api.post('/api/push/unsubscribe', { endpoint: sub.endpoint });
      await sub?.unsubscribe();
      this.state.set('off');
      return null;
    } catch (e) {
      this.state.set('on');
      return e instanceof ApiError ? e.message : 'Não foi possível desativar. Tente de novo.';
    }
  }

  /** The server's public key; null when the server has notifications off; undefined when it could not be asked. */
  private async key(): Promise<string | null | undefined> {
    if (this.serverKey !== undefined) return this.serverKey;
    try {
      this.serverKey = (await api.get<{ publicKey: string | null }>('/api/push/key')).publicKey ?? null;
    } catch {
      return undefined;
    }
    return this.serverKey;
  }

  private save(sub: PushSubscription): Promise<void> {
    const json = sub.toJSON();
    return api.put('/api/push/subscription', { endpoint: json.endpoint, keys: json.keys });
  }
}
