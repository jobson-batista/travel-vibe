import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, afterRenderEffect, computed, inject, input, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import * as db from '../core/db';
import { TYPE_ENTRIES, formatDate, plural } from '../core/format';
import { BRAZIL, L, createMap } from '../core/map';
import { Place } from '../core/models';
import { SyncService } from '../core/sync.service';
import { Icon } from '../shared/icon';
import { PlaceThumb } from '../shared/place-thumb';
import { Rating, TypeChip } from '../shared/rating';
import { TripList } from '../shared/trip-list';

/** UI state kept between visits to the screen (view and filters). */
type View = 'list' | 'map' | 'trips';
const memory = { view: 'list' as View, city: '', type: '', minRating: '', text: '' };

@Component({
  selector: 'app-places',
  imports: [FormsModule, RouterLink, Icon, Rating, TypeChip, PlaceThumb, TripList],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h1 class="sr-only">Meus lugares</h1>
    <div class="audience" role="tablist" aria-label="Visualização">
      <button type="button" role="tab" [attr.aria-selected]="view() === 'list'" (click)="setView('list')">Lista</button>
      <button type="button" role="tab" [attr.aria-selected]="view() === 'map'" (click)="setView('map')">Mapa</button>
      <button type="button" role="tab" [attr.aria-selected]="view() === 'trips'" (click)="setView('trips')">Viagens</button>
    </div>

    @if (view() === 'trips') {
      <app-trip-list />
    } @else if (loaded() && !all().length) {
      <div class="empty">
        <p>Você ainda não registrou nenhum lugar.</p>
        <a class="button" routerLink="/new">Registrar o primeiro lugar</a>
      </div>
    } @else if (loaded()) {
      <div class="filters">
        <label class="search"><app-icon name="SEARCH" />
          <input type="search" placeholder="Buscar por nome, cidade…" aria-label="Buscar" [ngModel]="text()" (ngModelChange)="set('text', $event)" />
        </label>
        <div class="pills">
          <select aria-label="Cidade" [ngModel]="city()" (ngModelChange)="set('city', $event)">
            <option value="">Todas as cidades</option>
            @for (c of cities(); track c) { <option [value]="c">{{ c }}</option> }
          </select>
          <select aria-label="Tipo" [ngModel]="type()" (ngModelChange)="set('type', $event)">
            <option value="">Todos os tipos</option>
            @for (t of types; track t[0]) { <option [value]="t[0]">{{ t[1] }}</option> }
          </select>
          <select aria-label="Nota mínima" [ngModel]="minRating()" (ngModelChange)="set('minRating', $event)">
            <option value="">Qualquer nota</option>
            @for (n of [5, 4, 3, 2]; track n) { <option [value]="'' + n">{{ n }} estrelas ou mais</option> }
          </select>
        </div>
      </div>
      <p class="count">{{ countText() }}</p>

      @if (view() === 'map') {
        <div class="map large" #mapArea></div>
      } @else if (!list().length) {
        <p class="empty">Nenhum lugar com esses filtros.</p>
      } @else {
        <ul class="place-list">
          @for (p of list(); track p.id) {
            <li>
              <a class="place-row" [routerLink]="['/place', p.id]">
                <app-place-thumb [place]="p" />
                <span class="info">
                  <strong class="name">{{ p.name }}</strong>
                  <span class="line"><app-rating [value]="p.rating" [showLabel]="false" /><app-type-chip [type]="p.type" /></span>
                  <span class="muted small">{{ p.city ? p.city + ', ' : '' }}{{ date(p.visitedOn) }}</span>
                  @if (pending().has(p.id)) { <span class="badge">Aguardando envio</span> }
                </span>
              </a>
            </li>
          }
        </ul>
      }
    }`,
})
export class PlacesPage {
  /** Query param ?view=trips (link from the place form). */
  readonly requestedView = input<string>('', { alias: 'view' });
  protected readonly types = TYPE_ENTRIES;
  protected readonly all = signal<Place[]>([]);
  protected readonly pending = signal<Set<string>>(new Set());
  protected readonly loaded = signal(false);
  protected readonly view = signal(memory.view);
  protected readonly text = signal(memory.text);
  protected readonly city = signal(memory.city);
  protected readonly type = signal(memory.type);
  protected readonly minRating = signal(memory.minRating);
  private readonly mapArea = viewChild<ElementRef<HTMLElement>>('mapArea');
  private map?: L.Map;

  protected readonly cities = computed(() =>
    [...new Set(this.all().map((p) => p.city).filter((c): c is string => !!c))].sort((a, b) => a.localeCompare(b, 'pt-BR')));

  protected readonly list = computed(() => {
    const text = this.text().trim().toLowerCase();
    return this.all()
      .filter((p) => (!this.city() || p.city === this.city())
        && (!this.type() || p.type === this.type())
        && (!this.minRating() || p.rating >= Number(this.minRating()))
        && (!text || `${p.name} ${p.city || ''} ${p.address || ''} ${p.comment || ''}`.toLowerCase().includes(text)))
      .sort((a, b) => b.visitedOn.localeCompare(a.visitedOn) || (b.createdAt || '').localeCompare(a.createdAt || ''));
  });

  protected readonly countText = computed(() => {
    const n = this.list().length;
    const total = this.all().length;
    return n === total ? plural(total, 'lugar', 'lugares') : `${plural(n, 'lugar', 'lugares')} de ${total}`;
  });

  constructor() {
    queueMicrotask(() => { if (this.requestedView() === 'trips') this.setView('trips'); });
    this.load();
    const sub = inject(SyncService).events.subscribe((e) => { if (e.type === 'ok') this.load(); });
    inject(DestroyRef).onDestroy(() => { sub.unsubscribe(); this.map?.remove(); });

    // Draws the map after the view renders, and again whenever the filtered list changes.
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
  }

  private async load(): Promise<void> {
    this.all.set(await db.myPlaces());
    this.pending.set(await db.pendingIds());
    this.loaded.set(true);
  }

  protected setView(v: View): void {
    memory.view = v;
    this.view.set(v);
  }

  protected set(key: 'text' | 'city' | 'type' | 'minRating', value: string): void {
    memory[key] = value;
    this[key].set(value);
  }

  protected date = formatDate;
}

/** Popup built with DOM nodes and textContent (never HTML strings from user data). */
function popup(p: Place): HTMLElement {
  const box = document.createElement('div');
  box.className = 'popup';
  const name = document.createElement('strong');
  name.textContent = p.name;
  const stars = document.createElement('span');
  stars.textContent = '★'.repeat(p.rating) + '☆'.repeat(5 - p.rating);
  const link = document.createElement('a');
  link.href = `#/place/${p.id}`;
  link.textContent = 'Ver detalhes';
  box.append(name, stars, link);
  return box;
}
