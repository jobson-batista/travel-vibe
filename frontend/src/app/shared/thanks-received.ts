import { ChangeDetectionStrategy, Component, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { formatMoment } from '../core/format';
import { ReceivedThanks } from '../core/models';
import { markThanksSeen, reasonText, receivedThanks } from '../core/thanks';
import { Avatar } from './avatar';

/** In Account: friends who thanked the user's tips. Only the user sees it; no total is shown. Hidden when empty. */
@Component({
  selector: 'app-thanks-received',
  imports: [RouterLink, Avatar],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (items().length) {
      <section class="box" aria-labelledby="thanks-title">
        <h2 id="thanks-title">Valeu a dica</h2>
        <ul class="thanks-list">
          @for (t of items(); track t.placeId + t.giverName) {
            <li>
              <app-avatar [name]="t.giverName" [photo]="t.giverAvatarId" />
              <div>
                <p><strong>{{ t.giverName }}</strong> agradeceu sua dica de
                  <a [routerLink]="['/place', t.placeId]">{{ t.placeName }}</a>.@if (t.fresh) { <span class="achievement-new">Nova</span> }</p>
                <p class="muted small">{{ reason(t.reason) }} {{ when(t.createdAt) }}</p>
              </div>
            </li>
          }
        </ul>
      </section>
    }`,
})
export class ThanksReceived {
  protected readonly items = signal<ReceivedThanks[]>([]);
  protected readonly reason = reasonText;
  protected readonly when = (iso: string) => { const m = formatMoment(iso); return m.charAt(0).toUpperCase() + m.slice(1) + '.'; };

  constructor() {
    receivedThanks().then((list) => {
      this.items.set(list);
      if (list.some((t) => t.fresh)) markThanksSeen();
    });
  }
}
