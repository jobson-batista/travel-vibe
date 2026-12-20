import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { formatDate } from '../core/format';
import { Place } from '../core/models';
import { PlaceThumb } from './place-thumb';
import { Rating, TypeChip } from './rating';

/** One place in a list: thumbnail, name, rating and type, who registered it, and an optional note (distance). */
@Component({
  selector: 'app-place-row',
  imports: [RouterLink, PlaceThumb, Rating, TypeChip],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <a class="place-row" [routerLink]="['/place', place().id]">
      <app-place-thumb [place]="place()" />
      <span class="info">
        <strong class="name">{{ place().name }}</strong>
        <span class="line"><app-rating [value]="place().rating" [showLabel]="false" /><app-type-chip [type]="place().type" /></span>
        <span class="muted small">{{ meta() }}</span>
        @if (note() || place().saved) {
          <span class="line">
            @if (note()) { <span class="distance">{{ note() }}</span> }
            @if (place().saved) { <span class="badge">Quero ir</span> }
          </span>
        }
      </span>
    </a>`,
})
export class PlaceRow {
  readonly place = input.required<Place>();
  readonly note = input<string>('');
  protected readonly meta = computed(() => {
    const p = this.place();
    const who = p.mine ? 'Você' : p.authorName || 'Amigo';
    return [who, p.city, formatDate(p.visitedOn)].filter(Boolean).join(' · ');
  });
}
