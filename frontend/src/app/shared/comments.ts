import { ChangeDetectionStrategy, Component, effect, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { api, ApiError } from '../core/api';
import { PlaceComment } from '../core/models';
import { SessionService } from '../core/session.service';
import { UiService } from '../core/ui.service';
import { formatDateTime, fullDateTime } from '../core/format';
import { Avatar } from './avatar';

/** Comments on a place: the owner and their accepted friends read and write; text is shown as text, never HTML. */
@Component({
  selector: 'app-comments',
  imports: [FormsModule, Avatar],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="comments" aria-labelledby="comments-title">
      <h2 id="comments-title">Comentários</h2>
      @if (offline()) {
        <p class="muted small">Sem conexão. Os comentários aparecem quando houver internet.</p>
      } @else if (loading()) {
        <p class="muted small" role="status">Carregando comentários…</p>
      } @else {
        @if (!items().length) { <p class="muted small">Ninguém comentou ainda.</p> }
        <ul class="comment-list">
          @for (c of items(); track c.id) {
            <li>
              <app-avatar [name]="c.authorName" [photo]="c.authorAvatar" />
              <div class="comment-body">
                <span class="comment-head">
                  <strong>{{ c.mine ? 'Você' : c.authorName }}</strong>
                  <time class="muted" [attr.datetime]="c.createdAt" [title]="full(c.createdAt)">{{ when(c.createdAt) }}</time>
                </span>
                <p>{{ c.text }}</p>
                @if (c.canDelete) { <button type="button" class="link-button small" (click)="remove(c)">Apagar</button> }
              </div>
            </li>
          }
        </ul>
        <form class="comment-form" (ngSubmit)="send()">
          <label class="sr-only" for="new-comment">Escreva um comentário</label>
          <textarea id="new-comment" name="text" rows="2" maxlength="500" placeholder="Escreva um comentário…" [(ngModel)]="text"></textarea>
          <button type="submit" class="button small" [disabled]="busy() || !text.trim()">Comentar</button>
        </form>
      }
    </section>`,
})
export class Comments {
  protected readonly when = formatDateTime;
  protected readonly full = fullDateTime;
  readonly placeId = input.required<string>();
  /** Emits the new number of comments. */
  readonly countChange = output<number>();
  private readonly ui = inject(UiService);
  private readonly session = inject(SessionService);
  protected readonly items = signal<PlaceComment[]>([]);
  protected readonly loading = signal(true);
  protected readonly offline = signal(false);
  protected readonly busy = signal(false);
  protected text = '';

  constructor() {
    effect(() => { this.load(this.placeId()); });
  }

  private async load(id: string): Promise<void> {
    if (!navigator.onLine) { this.offline.set(true); return; }
    try {
      this.items.set(await api.get<PlaceComment[]>(`/api/places/${id}/comments`));
      this.countChange.emit(this.items().length);
    } catch (e) {
      if (e instanceof ApiError && e.status === 401) this.session.expire();
      this.offline.set(e instanceof ApiError && e.offline);
    } finally {
      this.loading.set(false);
    }
  }

  protected async send(): Promise<void> {
    const text = this.text.trim();
    if (!text) return;
    this.busy.set(true);
    try {
      const c = await api.post<PlaceComment>(`/api/places/${this.placeId()}/comments`, { text });
      this.items.update((l) => [...l, c]);
      this.countChange.emit(this.items().length);
      this.text = '';
    } catch (e) {
      const err = e as ApiError;
      this.ui.showToast(err.offline ? 'Sem conexão. Tente quando estiver online.' : err.message, 'error');
    } finally {
      this.busy.set(false);
    }
  }

  protected async remove(c: PlaceComment): Promise<void> {
    if (!(await this.ui.confirm('Apagar este comentário?', 'Apagar'))) return;
    try {
      await api.delete(`/api/comments/${c.id}`);
      this.items.update((l) => l.filter((x) => x.id !== c.id));
      this.countChange.emit(this.items().length);
    } catch (e) {
      const err = e as ApiError;
      this.ui.showToast(err.offline ? 'Sem conexão. Tente quando estiver online.' : err.message, 'error');
    }
  }
}
