import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, afterRenderEffect, computed, inject, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ExploreService } from '../core/explore.service';
import { plural } from '../core/format';
import { BRAZIL, L, createMap } from '../core/map';
import { Place } from '../core/models';

/** Every friend's place on one map, filtered by friend and minimum rating. */
@Component({
  selector: 'app-friends-map',
  imports: [FormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (stale()) { <p class="notice" role="status">Sem conexão: mostrando os lugares salvos neste aparelho.</p> }
    <div class="pills">
      <select aria-label="Amigo" [ngModel]="friend()" (ngModelChange)="friend.set($event)">
        <option value="">Todos os amigos</option>
        @for (f of friends(); track f) { <option [value]="f">{{ f }}</option> }
      </select>
      <select aria-label="Nota mínima" [ngModel]="minRating()" (ngModelChange)="minRating.set($event)">
        <option value="">Qualquer nota</option>
        @for (n of [5, 4, 3]; track n) { <option [value]="'' + n">{{ n }} estrelas ou mais</option> }
      </select>
    </div>
    <p class="count">{{ count() }}</p>
    <div class="map large" #mapArea></div>`,
})
export class FriendsMap {
  private readonly explore = inject(ExploreService);
  protected readonly all = signal<Place[]>([]);
  protected readonly stale = signal(false);
  protected readonly friend = signal('');
  protected readonly minRating = signal('');
  private readonly mapArea = viewChild<ElementRef<HTMLElement>>('mapArea');
  private map?: L.Map;

  protected readonly friends = computed(() =>
    [...new Set(this.all().map((p) => p.authorName || 'Amigo'))].sort((a, b) => a.localeCompare(b, 'pt-BR')));
  protected readonly list = computed(() => this.all().filter((p) =>
    (!this.friend() || p.authorName === this.friend()) && (!this.minRating() || p.rating >= Number(this.minRating()))));
  protected readonly count = computed(() => plural(this.list().length, 'lugar', 'lugares'));

  constructor() {
    this.explore.friendPlaces().then((r) => { this.all.set(r.items); this.stale.set(r.stale); });
    afterRenderEffect(() => {
      const area = this.mapArea()?.nativeElement;
      const list = this.list();
      this.map?.remove();
      this.map = undefined;
      if (!area) return;
      const map = createMap(area);
      const markers = list.map((p) => L.marker([p.latitude, p.longitude]).bindPopup(popup(p)).addTo(map));
      if (markers.length) map.fitBounds(L.featureGroup(markers).getBounds().pad(0.2), { maxZoom: 15 });
      else map.setView(BRAZIL, 4);
      this.map = map;
    });
    inject(DestroyRef).onDestroy(() => this.map?.remove());
  }
}

/** Popup built with DOM nodes and textContent (never HTML strings from user data). */
function popup(p: Place): HTMLElement {
  const box = document.createElement('div');
  box.className = 'popup';
  const name = document.createElement('strong');
  name.textContent = p.name;
  const who = document.createElement('span');
  who.textContent = `${p.authorName || 'Amigo'} · ${'★'.repeat(p.rating)}${'☆'.repeat(5 - p.rating)}`;
  const link = document.createElement('a');
  link.href = `#/place/${p.id}`;
  link.textContent = 'Ver detalhes';
  box.append(name, who, link);
  return box;
}
