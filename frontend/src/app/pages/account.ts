import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { api, ApiError } from '../core/api';
import * as db from '../core/db';
import { squareAvatar } from '../core/format';
import { Friendships, Me } from '../core/models';
import { AchievementsService } from '../core/achievements.service';
import { NewsService } from '../core/news.service';
import { SessionService } from '../core/session.service';
import { UiService } from '../core/ui.service';
import { Avatar } from '../shared/avatar';
import { FriendRequestForm } from '../shared/friend-request-form';
import { Icon } from '../shared/icon';
import { NotificationSettings } from '../shared/notification-settings';
import { ProgressSummary } from '../shared/progress-summary';
import { ThanksReceived } from '../shared/thanks-received';
import { ThemeSwitch } from '../shared/theme-switch';

@Component({
  selector: 'app-account',
  imports: [RouterLink, Avatar, FriendRequestForm, Icon, NotificationSettings, ProgressSummary, ThanksReceived, ThemeSwitch],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="profile">
      <div class="avatar-edit" [class.busy]="busy()">
        <app-avatar class="large" [name]="session.me()?.name" [photo]="session.me()?.avatarId" />
        <button type="button" class="avatar-camera" [disabled]="busy()" (click)="file.click()"
                [attr.aria-label]="session.me()?.avatarId ? 'Trocar foto de perfil' : 'Adicionar foto de perfil'">
          <app-icon name="CAMERA" />
        </button>
        <input #file type="file" accept="image/jpeg,image/png,image/webp" hidden (change)="pick(file)" />
      </div>
      <h1 class="title">{{ session.me()?.name }}</h1>
      @if (session.me()?.username; as u) { <p class="handle">&#64;{{ u }}</p> }
      <p class="muted">{{ session.me()?.email }}</p>
      @if (busy()) {
        <p class="muted small" role="status">Enviando foto…</p>
      } @else if (session.me()?.avatarId) {
        <button type="button" class="link-button small" (click)="removePhoto()">Remover foto</button>
      }
      <div class="profile-actions">
        <a class="button secondary" routerLink="/account/edit">Editar perfil</a>
        <button type="button" class="button secondary" (click)="session.signOut()">Sair</button>
      </div>
    </section>

    <app-progress-summary />
    <app-thanks-received />

    <section class="box">
      <h2>Aparência</h2>
      <app-theme-switch />
    </section>

    <app-notification-settings />

    <a class="box help-link" routerLink="/help">
      <app-icon name="HELP" /><span>Ajuda e fale com a gente</span><app-icon name="BACK" class="chevron" />
    </a>

    <app-friend-request-form />

    <section class="box">
      @if (data(); as d) {
        @if (d.receivedRequests.length) {
          <h2>Pedidos recebidos</h2>
          <ul class="people">
            @for (r of d.receivedRequests; track r.friendshipId) {
              <li>
                <app-avatar [name]="r.name" [photo]="r.avatarId" /><span class="person">{{ r.name }}</span>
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
              <app-avatar [name]="f.name" [photo]="f.avatarId" /><span class="person">{{ f.name }}</span>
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
  private readonly news = inject(NewsService);
  protected readonly data = signal<Friendships | null>(null);
  protected readonly offline = signal(false);
  protected readonly busy = signal(false);

  constructor() {
    this.load();
    inject(AchievementsService).refresh();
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

  protected async pick(input: HTMLInputElement): Promise<void> {
    const file = input.files?.[0];
    input.value = '';
    if (!file) return;
    if (!navigator.onLine) {
      this.ui.showToast('Sem conexão. Troque a foto quando estiver online.', 'error');
      return;
    }
    this.busy.set(true);
    try {
      const form = new FormData();
      form.append('file', await squareAvatar(file), 'avatar.jpg');
      await this.session.update(await api.put<Me>('/api/me/avatar', form));
      this.ui.showToast('Foto de perfil atualizada.', 'ok');
    } catch (e) {
      this.ui.showToast(e instanceof ApiError && e.offline ? 'Sem conexão. Tente quando estiver online.' : (e as Error).message, 'error');
    } finally {
      this.busy.set(false);
    }
  }

  protected async removePhoto(): Promise<void> {
    if (!(await this.ui.confirm('Remover sua foto de perfil? Seus amigos voltam a ver a inicial do seu nome.', 'Remover foto'))) return;
    this.busy.set(true);
    try {
      await this.session.update(await api.delete<Me>('/api/me/avatar'));
      this.ui.showToast('Foto de perfil removida.', 'ok');
    } catch (e) {
      const err = e as ApiError;
      this.ui.showToast(err.offline ? 'Sem conexão. Tente quando estiver online.' : err.message, 'error');
    } finally {
      this.busy.set(false);
    }
  }

  protected accept = (id: string) => () => api.post(`/api/friendships/${id}/accept`);
  protected remove = (id: string) => () => api.delete(`/api/friendships/${id}`);

  protected async act(fn: () => Promise<unknown>, success: string): Promise<void> {
    try {
      await fn();
      this.ui.showToast(success, 'ok');
      this.news.refresh();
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
