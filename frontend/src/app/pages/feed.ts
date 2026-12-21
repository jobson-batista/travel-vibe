import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { api, ApiError } from '../core/api';
import * as db from '../core/db';
import { Friendships, Place } from '../core/models';
import { NewsService } from '../core/news.service';
import { SessionService } from '../core/session.service';
import { SyncService } from '../core/sync.service';
import { UiService } from '../core/ui.service';
import { FeedEntry } from '../shared/feed-entry';
import { FriendRequestForm } from '../shared/friend-request-form';
import { FriendsMap } from '../shared/friends-map';
import { ChallengesSummary } from '../shared/challenges-summary';
import { Inbox } from '../shared/inbox';

const memory = { view: 'feed' as 'feed' | 'map' };

const PAGE = 20;

/** Friends' places (RF10): only accepted friends, filtered on the server; never my own places. */
@Component({
  selector: 'app-feed',
  imports: [RouterLink, ChallengesSummary, FeedEntry, FriendRequestForm, FriendsMap, Inbox],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h1 class="sr-only">Lugares dos amigos</h1>
    <div class="audience" role="tablist" aria-label="Amigos">
      <button type="button" role="tab" [attr.aria-selected]="view() === 'feed'" (click)="setView('feed')">Recentes</button>
      <button type="button" role="tab" [attr.aria-selected]="view() === 'map'" (click)="setView('map')">Mapa</button>
    </div>
    @if (view() === 'map') {
      <app-friends-map />
    } @else {
      <p class="context">{{ context() }}</p>
      <app-challenges-summary />
      <app-inbox />

      @if (stale()) {
        <p class="notice" role="status">
          {{ online ? 'Não foi possível atualizar. Mostrando a última cópia salva.' : 'Sem conexão: mostrando a última cópia salva. Fotos nunca abertas podem faltar.' }}
          @if (online) { <button type="button" class="link-button" (click)="load()">Tentar de novo</button> }
        </p>
      }
      @if (sync.pending(); as n) {
        <p class="notice" role="status">{{ n === 1 ? '1 alteração sua aguarda' : n + ' alterações suas aguardam' }} envio. <a routerLink="/places">Ver em Meus lugares</a></p>
      }
      @if (received(); as n) {
        <p class="notice" role="status">{{ n === 1 ? 'Você tem 1 pedido de amizade.' : 'Você tem ' + n + ' pedidos de amizade.' }} <a routerLink="/account">Responder em Conta</a></p>
      }

      @if (loading()) {
        <p class="muted" role="status">Carregando os lugares dos amigos…</p>
      } @else if (!items().length) {
        @if (friendCount() === 0) {
          <p class="empty-text">Você ainda não tem amigos aprovados. Quando alguém aceitar seu pedido, os lugares dessa pessoa aparecem aqui.</p>
          <app-friend-request-form />
        } @else if (friendCount()) {
          <p class="empty-text">{{ friendCount() === 1 ? 'Seu amigo ainda não registrou nenhum lugar.' : 'Seus amigos ainda não registraram nenhum lugar.' }}</p>
        } @else {
          <p class="empty-text">Nenhum lugar de amigos salvo neste aparelho. Eles aparecem quando houver conexão.</p>
        }
      } @else {
        <div class="feed">
          @for (p of items(); track p.id) { <app-feed-entry [place]="p" /> }
        </div>
        @if (hasMore()) {
          <div class="center"><button type="button" class="button secondary" [disabled]="loadingMore()" (click)="more()">Carregar mais</button></div>
        }
    }
    }`,
})
export class FeedPage {
  protected readonly sync = inject(SyncService);
  private readonly session = inject(SessionService);
  private readonly ui = inject(UiService);
  private readonly news = inject(NewsService);
  protected readonly online = navigator.onLine;
  protected readonly view = signal(memory.view);
  protected readonly items = signal<Place[]>([]);
  protected readonly friendships = signal<Friendships | null>(null);
  protected readonly loading = signal(true);
  protected readonly loadingMore = signal(false);
  protected readonly stale = signal(false);
  protected readonly hasMore = signal(false);
  protected readonly friendCount = computed(() => this.friendships()?.friends.length ?? null);
  protected readonly received = computed(() => this.friendships()?.receivedRequests.length ?? 0);
  protected readonly context = computed(() => {
    const n = this.friendCount();
    return n
      ? `Lugares registrados ${n === 1 ? 'pelo seu amigo aprovado' : `pelos seus ${n} amigos aprovados`}. Só vocês veem.`
      : 'Lugares registrados pelos seus amigos aprovados.';
  });

  constructor() {
    this.load();
    this.news.tabTapped.pipe(takeUntilDestroyed()).subscribe(() => {
      if (this.loading()) return;
      window.scrollTo(0, 0);
      this.load();
    });
  }

  protected async load(): Promise<void> {
    this.loading.set(true);
    let items: Place[] | null = null;
    let friendships: Friendships | null = null;
    let stale = !navigator.onLine;
    if (navigator.onLine) {
      try {
        [items, friendships] = await Promise.all([
          api.get<Place[]>(`/api/feed?limit=${PAGE}`),
          api.get<Friendships>('/api/friendships'),
        ]);
        await db.cachePut('feed', items);
        await db.cachePut('friendships', friendships);
      } catch (e) {
        if (e instanceof ApiError && e.status === 401) {
          // Expired session: the offline queue stays in IndexedDB and is sent after the next sign-in.
          this.session.expire();
          return;
        }
        stale = true;
        items = null;
      }
    }
    if (!items) {
      items = (await db.cacheGet<Place[]>('feed')) ?? [];
      friendships = (await db.cacheGet<Friendships>('friendships')) ?? null;
    }
    this.items.set(items);
    this.friendships.set(friendships);
    this.stale.set(stale);
    this.hasMore.set(!stale && items.length >= PAGE);
    this.loading.set(false);
    this.markSeen();
  }

  /** Clears the new places from the tab's number once the fresh list is on the screen (not a saved copy, not the map). */
  private markSeen(): void {
    const newest = this.items()[0]?.createdAt;
    if (newest && !this.loading() && !this.stale() && this.view() === 'feed') this.news.feedSeen(newest);
  }

  protected setView(v: 'feed' | 'map'): void {
    memory.view = v;
    this.view.set(v);
    this.markSeen();
  }

  protected async more(): Promise<void> {
    this.loadingMore.set(true);
    try {
      const last = this.items()[this.items().length - 1];
      const next = await api.get<Place[]>(`/api/feed?limit=${PAGE}&before=${encodeURIComponent(last.createdAt!)}`);
      this.items.update((l) => [...l, ...next]);
      await db.cachePut('feed', this.items());
      this.hasMore.set(next.length >= PAGE);
    } catch (e) {
      const err = e as ApiError;
      this.ui.showToast(err.offline ? 'Sem conexão. Tente quando estiver online.' : err.message, 'error');
    } finally {
      this.loadingMore.set(false);
    }
  }
}
