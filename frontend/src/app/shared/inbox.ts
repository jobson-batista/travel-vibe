import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { api, ApiError } from '../core/api';
import { Recommendation } from '../core/models';
import { UiService } from '../core/ui.service';
import { PlaceRow } from './place-row';

/** Places friends recommended to me. Hidden when there are none (or offline). */
@Component({
  selector: 'app-inbox',
  imports: [PlaceRow],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (items().length) {
      <section class="inbox" aria-labelledby="inbox-title">
        <h2 id="inbox-title">Recomendados para você</h2>
        <ul class="place-list">
          @for (r of items(); track r.id) {
            <li class="with-actions">
              <p class="recommendation-note"><strong>{{ r.senderName }}</strong> recomendou{{ r.message ? ':' : '' }} @if (r.message) { <span>“{{ r.message }}”</span> }</p>
              <app-place-row [place]="r.place" />
              <span class="route-actions"><button type="button" class="link-button small" (click)="dismiss(r)">Dispensar</button></span>
            </li>
          }
        </ul>
      </section>
    }`,
})
export class Inbox {
  private readonly ui = inject(UiService);
  protected readonly items = signal<Recommendation[]>([]);

  constructor() {
    if (navigator.onLine) api.get<Recommendation[]>('/api/recommendations').then((l) => this.items.set(l)).catch(() => {});
  }

  protected async dismiss(r: Recommendation): Promise<void> {
    try {
      await api.delete(`/api/recommendations/${r.id}`);
      this.items.update((l) => l.filter((x) => x.id !== r.id));
    } catch (e) {
      const err = e as ApiError;
      this.ui.showToast(err.offline ? 'Sem conexão. Tente quando estiver online.' : err.message, 'error');
    }
  }
}
