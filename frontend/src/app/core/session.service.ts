import { Injectable, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { api, ApiError, forgetToken } from './api';
import * as db from './db';
import { Me } from './models';
import { forgetPushSubscription } from './push';
import { SyncService } from './sync.service';
import { UiService } from './ui.service';

/** Who is signed in. Shows the app right away with device data (offline), then checks the session. */
@Injectable({ providedIn: 'root' })
export class SessionService {
  readonly me = signal<Me | null>(null);
  /** The welcome screens are due: a new account that has not finished or skipped them yet. */
  readonly needsOnboarding = computed(() => this.me()?.onboarded === false);
  private readonly sync = inject(SyncService);
  private readonly ui = inject(UiService);
  private readonly router = inject(Router);

  constructor() {
    this.sync.events.subscribe((e) => {
      if (e.type === 'session-expired') this.expire();
      if (e.type === 'dropped') this.ui.showToast(`Uma alteração foi recusada pelo servidor: ${e.message}`, 'error');
    });
    setInterval(() => { if (this.me()) this.sync.sync(); }, 60000);
  }

  async start(): Promise<void> {
    this.me.set((await db.cacheGet<Me>('me')) ?? null);
    if (!navigator.onLine) return;
    try {
      await this.signIn(await api.get<Me>('/api/me'));
    } catch (e) {
      // Expired session: keep local data (and the queue) until sign-in, if it is the same user.
      if (e instanceof ApiError && e.status === 401) this.me.set(null);
    }
  }

  async signIn(me: Me): Promise<void> {
    const previous = await db.cacheGet<Me>('me');
    if (previous && previous.id !== me.id) {
      // Another user on the same device: do not mix data.
      await db.clearAll();
      await clearPhotoCache();
    }
    await db.cachePut('me', me);
    forgetToken();
    this.me.set(me);
    this.sync.sync();
  }

  /** Updates the signed-in user's data (e.g. a new profile photo), also on the device. */
  async update(me: Me): Promise<void> {
    await db.cachePut('me', me);
    this.me.set(me);
  }

  /**
   * The welcome screens were finished or skipped. Saved on the device first, so they do not come back here; the
   * server keeps it for the other devices. Offline, only the device knows, and the server asks again later.
   */
  async finishOnboarding(): Promise<void> {
    const me = this.me();
    if (!me || me.onboarded !== false) return;
    await this.update({ ...me, onboarded: true });
    try {
      await this.update(await api.put<Me>('/api/me/onboarding', {}));
    } catch { /* offline or server error: the device copy is enough for now */ }
  }

  /** Session ended on the server: go to the login without deleting the offline queue. */
  expire(): void {
    if (!this.me()) return;
    this.me.set(null);
    this.ui.showToast('Sua sessão expirou. Entre de novo; o que está na fila continua guardado.', 'error');
    this.router.navigateByUrl('/login');
  }

  async signOut(): Promise<void> {
    const pending = (await db.fullQueue()).length;
    const text = pending
      ? `Há ${pending} alteração(ões) ainda não enviada(s). Sair vai apagá-las deste aparelho. Sair mesmo assim?`
      : 'Sair da sua conta neste aparelho?';
    if (!(await this.ui.confirm(text, 'Sair'))) return;
    await forgetPushSubscription();
    try {
      await api.post('/api/auth/logout');
    } catch { /* offline: the session expires on its own on the server */ }
    await db.clearAll();
    await clearPhotoCache();
    await this.sync.refreshPending();
    forgetToken();
    this.me.set(null);
    this.router.navigateByUrl('/login');
  }
}

async function clearPhotoCache(): Promise<void> {
  if ('caches' in window) {
    const names = await caches.keys();
    await Promise.all(names.filter((n) => n.startsWith('photos-')).map((n) => caches.delete(n)));
  }
}
