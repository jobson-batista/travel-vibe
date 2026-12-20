import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { api, ApiError } from '../core/api';
import * as db from '../core/db';
import { Friendships } from '../core/models';
import { SessionService } from '../core/session.service';
import { UiService } from '../core/ui.service';
import { Avatar } from '../shared/avatar';
import { FriendRequestForm } from '../shared/friend-request-form';
import { ThemeSwitch } from '../shared/theme-switch';

@Component({
  selector: 'app-account',
  imports: [Avatar, FriendRequestForm, ThemeSwitch],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="profile">
      <app-avatar class="large" [name]="session.me()?.name" />
      <h1 class="title">{{ session.me()?.name }}</h1>
      <p class="muted">{{ session.me()?.email }}</p>
      <button type="button" class="button secondary" (click)="session.signOut()">Sair</button>
    </section>

    <section class="box">
      <h2>Aparência</h2>
      <app-theme-switch />
    </section>

    <app-friend-request-form />

    <section class="box">
      @if (data(); as d) {
        @if (d.receivedRequests.length) {
          <h2>Pedidos recebidos</h2>
          <ul class="people">
            @for (r of d.receivedRequests; track r.friendshipId) {
              <li>
                <app-avatar [name]="r.name" /><span class="person">{{ r.name }}</span>
                <span class="actions">
                  <button type="button" class="button small" (click)="act(accept(r.friendshipId), 'Pedido aceito.')">Aceitar</button>
                  <button type="button" class="button small secondary" (click)="act(remove(r.friendshipId), 'Pedido recusado.')">Recusar</button>
                </span>
              </li>
            }
          </ul>
        }
        <h2>Amigos ({{ d.friends.length }})</h2>
        @if (!d.friends.length) { <p class="muted">Você ainda não tem amigos adicionados.</p> }
        <ul class="people">
          @for (f of d.friends; track f.friendshipId) {
            <li>
              <app-avatar [name]="f.name" /><span class="person">{{ f.name }}</span>
              <button type="button" class="button small secondary" (click)="unfriend(f.friendshipId, f.name)">Desfazer</button>
            </li>
          }
        </ul>
      } @else if (offline()) {
        <p class="muted">Sem conexão. Os amigos aparecem quando houver internet.</p>
      } @else {
        <p class="muted" role="status">Carregando amigos…</p>
      }
    </section>`,
})
export class AccountPage {
  protected readonly session = inject(SessionService);
  private readonly ui = inject(UiService);
  protected readonly data = signal<Friendships | null>(null);
  protected readonly offline = signal(false);

  constructor() {
    this.load();
  }

  private async load(): Promise<void> {
    try {
      const d = await api.get<Friendships>('/api/friendships');
      await db.cachePut('friendships', d);
      this.data.set(d);
    } catch (e) {
      if (e instanceof ApiError && e.status === 401) {
        this.session.expire();
        return;
      }
      const cached = await db.cacheGet<Friendships>('friendships');
      this.data.set(cached ?? null);
      this.offline.set(!cached);
    }
  }

  protected accept = (id: string) => () => api.post(`/api/friendships/${id}/accept`);
  protected remove = (id: string) => () => api.delete(`/api/friendships/${id}`);

  protected async act(fn: () => Promise<unknown>, success: string): Promise<void> {
    try {
      await fn();
      this.ui.showToast(success, 'ok');
      await this.load();
    } catch (e) {
      const err = e as ApiError;
      this.ui.showToast(err.offline ? 'Sem conexão. Tente quando estiver online.' : err.message, 'error');
    }
  }

  protected async unfriend(id: string, name: string): Promise<void> {
    if (!(await this.ui.confirm(`Desfazer a amizade com ${name}? Vocês deixam de ver os lugares um do outro.`, 'Desfazer amizade'))) return;
    await this.act(this.remove(id), 'Amizade desfeita.');
  }
}
