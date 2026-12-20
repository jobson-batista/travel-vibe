import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { formatDate } from '../core/format';
import { Place } from '../core/models';
import { Avatar } from './avatar';
import { PhotoCarousel } from './photo-carousel';
import { Rating, TypeChip } from './rating';

/** One friend's place: author → photo with location badge → place → rating and type → author's comment. */
@Component({
  selector: 'app-feed-entry',
  imports: [RouterLink, Avatar, PhotoCarousel, Rating, TypeChip],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <article class="post" [attr.aria-label]="place().name + ', registrado por ' + author()">
      <header class="post-author">
        <app-avatar [name]="author()" [photo]="place().authorAvatar" />
        <span class="who">
          <strong>{{ author() }}</strong>
          <span class="muted small">{{ where() }}<time [attr.datetime]="place().visitedOn">{{ date() }}</time></span>
        </span>
      </header>
      @if (photos().length) {
        <app-photo-carousel [photos]="photos()" [placeName]="place().name" [type]="place().type" [location]="place().city || place().address" />
      }
      <h2 class="post-title"><a [routerLink]="['/place', place().id]">{{ place().name }}</a></h2>
      <div class="line"><app-rating [value]="place().rating" /><app-type-chip [type]="place().type" /></div>
      @if (place().comment) { <p class="post-comment">{{ place().comment }}</p> }
      @if (place().commentCount || place().saved || place().tripName) {
        <p class="post-meta">
          @if (place().saved) { <span class="badge">Quero ir</span> }
          @if (place().commentCount; as n) { <a [routerLink]="['/place', place().id]">{{ n === 1 ? '1 comentário' : n + ' comentários' }}</a> }
          @if (place().tripId && place().tripName) { <a [routerLink]="['/trip', place().tripId]">Viagem: {{ place().tripName }}</a> }
        </p>
      }
    </article>`,
})
export class FeedEntry {
  readonly place = input.required<Place>();
  protected readonly author = computed(() => this.place().authorName || 'Amigo');
  protected readonly where = computed(() => (this.place().city ? `${this.place().city} · ` : ''));
  protected readonly date = computed(() => `visitou em ${formatDate(this.place().visitedOn)}`);
  protected readonly photos = computed(() => this.place().photos.map((id) => ({ id, src: `/api/photos/${id}` })));
}
