import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { ExploreService, currentPosition, distanceKm, formatDistance, googleMapsUrl, normalize, wazeUrl } from '../core/explore.service';
import { plural } from '../core/format';
import { Place, PlaceType } from '../core/models';
import { Icon } from '../shared/icon';
import { PlaceRow } from '../shared/place-row';

type Tab = 'near' | 'saved' | 'cities';

/** Groups of the city guide, in the order a traveller asks: where to eat, where to sleep, what to do. */
const GROUPS: { title: string; types: PlaceType[] }[] = [
  { title: 'Comer e beber', types: ['RESTAURANT', 'BAR', 'CAFE'] },
  { title: 'Dormir', types: ['HOTEL'] },
  { title: 'Visitar e fazer', types: ['MUSEUM', 'BEACH', 'PARK', 'ATTRACTION', 'SHOPPING', 'OTHER'] },
];
const RADII = [5, 20, 50, 200];

/** UI state kept between visits (tab, radius, city). */
const memory = { tab: 'near' as Tab, radius: 20, onlySaved: false, city: '' };

@Component({
  selector: 'app-explore',
  imports: [FormsModule, RouterLink, Icon, PlaceRow],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h1 class="sr-only">Explorar</h1>
    <div class="audience" role="tablist" aria-label="Explorar">
      <button type="button" role="tab" [attr.aria-selected]="tab() === 'near'" (click)="setTab('near')">Perto</button>
      <button type="button" role="tab" [attr.aria-selected]="tab() === 'saved'" (click)="setTab('saved')">Quero ir</button>
      <button type="button" role="tab" [attr.aria-selected]="tab() === 'cities'" (click)="setTab('cities')">Cidades</button>
    </div>
    @if (stale() && loaded()) {
      <p class="notice" role="status">Sem conexão: usando os lugares salvos neste aparelho.</p>
    }

    @switch (tab()) {
      @case ('near') {
        <p class="context">Lugares seus e dos amigos perto de onde você está, do mais perto para o mais longe.</p>
        <div class="pills" role="group" aria-label="Distância máxima">
          @for (r of radii; track r) {
            <button type="button" class="pill" [attr.aria-pressed]="radius() === r" (click)="setRadius(r)">Até {{ r }} km</button>
          }
          <button type="button" class="pill" [attr.aria-pressed]="onlySaved()" (click)="toggleOnlySaved()">Só "Quero ir"</button>
        </div>
        @if (!position()) {
          <div class="empty">
            <p>{{ locating() ? 'Procurando sua localização…' : positionError() || 'Use sua localização para ver o que tem por perto.' }}</p>
            @if (!locating()) { <button type="button" class="button" (click)="locate()"><app-icon name="GPS" />Usar minha localização</button> }
          </div>
        } @else {
          <p class="count">{{ nearbyCount() }} <button type="button" class="link-button" (click)="locate()">Atualizar posição</button></p>
          @if (!nearby().length) {
            <p class="empty">Nada registrado até {{ radius() }} km daqui{{ onlySaved() ? ' na sua lista "Quero ir"' : '' }}.</p>
          } @else {
            <ul class="place-list">
              @for (n of nearby(); track n.place.id) {
                <li class="with-actions">
                  <app-place-row [place]="n.place" [note]="n.distance" />
                  <span class="route-actions">
                    <a class="button small secondary" target="_blank" rel="noopener" [href]="google(n.place)">Google Maps</a>
                    <a class="button small secondary" target="_blank" rel="noopener" [href]="waze(n.place)">Waze</a>
                  </span>
                </li>
              }
            </ul>
          }
        }
      }
      @case ('saved') {
        <p class="context">Lugares dos amigos que você quer conhecer. Quando passar perto, eles aparecem em "Perto".</p>
        @if (!loaded()) {
          <p class="muted" role="status">Carregando…</p>
        } @else if (!saved().length) {
          <div class="empty">
            <p>Sua lista está vazia. Abra um lugar de um amigo e toque em "Quero ir".</p>
            <a class="button" routerLink="/feed">Ver lugares dos amigos</a>
          </div>
        } @else {
          @for (g of savedByCity(); track g.city) {
            <h2 class="group-title">{{ g.city }}</h2>
            <ul class="place-list">
              @for (p of g.places; track p.id) { <li><app-place-row [place]="p" /></li> }
            </ul>
          }
        }
      }
      @case ('cities') {
        <p class="context">Escolha uma cidade e veja tudo o que você e seus amigos marcaram lá, dos mais bem avaliados para baixo.</p>
        <label class="search"><app-icon name="SEARCH" />
          <input type="search" list="known-cities" placeholder="Cidade, ex.: Gramado" aria-label="Cidade"
                 [ngModel]="city()" (ngModelChange)="setCity($event)" />
        </label>
        <datalist id="known-cities">
          @for (c of cities(); track c) { <option [value]="c"></option> }
        </datalist>
        @if (!city().trim()) {
          @if (cities().length) {
            <div class="city-chips">
              @for (c of cities(); track c) { <button type="button" class="pill" (click)="setCity(c)">{{ c }}</button> }
            </div>
          } @else if (loaded()) {
            <p class="empty">Ainda não há lugares com cidade registrada.</p>
          }
        } @else if (!guide().total) {
          <p class="empty">Ninguém registrou lugares em "{{ city() }}" ainda.</p>
        } @else {
          <p class="count">{{ guide().summary }}</p>
          @for (g of guide().groups; track g.title) {
            <h2 class="group-title">{{ g.title }}</h2>
            <ul class="place-list">
              @for (p of g.places; track p.id) { <li><app-place-row [place]="p" /></li> }
            </ul>
          }
        }
      }
    }`,
})
export class ExplorePage {
  private readonly explore = inject(ExploreService);
  protected readonly radii = RADII;
  protected readonly tab = signal<Tab>(memory.tab);
  protected readonly radius = signal(memory.radius);
  protected readonly onlySaved = signal(memory.onlySaved);
  protected readonly city = signal(memory.city);
  protected readonly all = signal<Place[]>([]);
  protected readonly saved = signal<Place[]>([]);
  protected readonly loaded = signal(false);
  protected readonly stale = signal(false);
  protected readonly position = signal<{ lat: number; lon: number } | null>(null);
  protected readonly locating = signal(false);
  protected readonly positionError = signal('');

  /** Everything, with the "Quero ir" flag taken from my saved list (which is the source of truth). */
  private readonly places = computed(() => {
    const savedIds = new Set(this.saved().map((p) => p.id));
    const seen = new Set<string>();
    return [...this.all(), ...this.saved()]
      .filter((p) => !seen.has(p.id) && !!seen.add(p.id))
      .map((p) => ({ ...p, saved: savedIds.has(p.id) }));
  });

  protected readonly nearby = computed(() => {
    const here = this.position();
    if (!here) return [];
    return this.places()
      .filter((p) => !this.onlySaved() || p.saved)
      .map((p) => ({ place: p, km: distanceKm(here.lat, here.lon, p.latitude, p.longitude) }))
      .filter((n) => n.km <= this.radius())
      .sort((a, b) => a.km - b.km)
      .map((n) => ({ place: n.place, distance: formatDistance(n.km) }));
  });

  protected readonly nearbyCount = computed(() => `${plural(this.nearby().length, 'lugar', 'lugares')} até ${this.radius()} km.`);

  protected readonly savedByCity = computed(() => groupBy(this.saved(), (p) => p.city || 'Sem cidade')
    .map(([city, places]) => ({ city, places })));

  protected readonly cities = computed(() => {
    const byKey = new Map<string, string>();
    this.places().forEach((p) => { if (p.city && !byKey.has(normalize(p.city))) byKey.set(normalize(p.city), p.city); });
    return [...byKey.values()].sort((a, b) => a.localeCompare(b, 'pt-BR'));
  });

  protected readonly guide = computed(() => {
    const key = normalize(this.city());
    const inCity = key ? this.places().filter((p) => normalize(p.city) === key) : [];
    const people = new Set(inCity.map((p) => (p.mine ? 'me' : p.authorName)));
    const groups = GROUPS
      .map((g) => ({
        title: g.title,
        places: inCity.filter((p) => g.types.includes(p.type))
          .sort((a, b) => b.rating - a.rating || b.visitedOn.localeCompare(a.visitedOn)),
      }))
      .filter((g) => g.places.length);
    const summary = `${plural(inCity.length, 'lugar', 'lugares')} de ${plural(people.size, 'pessoa', 'pessoas')}.`;
    return { total: inCity.length, groups, summary };
  });

  constructor() {
    this.load();
    if (this.tab() === 'near') this.locate();
  }

  private async load(): Promise<void> {
    const [all, saved] = await Promise.all([this.explore.everything(), this.explore.saved()]);
    this.all.set(all.items);
    this.saved.set(saved.items);
    this.stale.set(all.stale || saved.stale);
    this.loaded.set(true);
  }

  protected async locate(): Promise<void> {
    this.locating.set(true);
    this.positionError.set('');
    try {
      const pos = await currentPosition();
      this.position.set({ lat: pos.coords.latitude, lon: pos.coords.longitude });
    } catch (e) {
      this.positionError.set((e as Error).message);
    } finally {
      this.locating.set(false);
    }
  }

  protected setTab(t: Tab): void {
    memory.tab = t;
    this.tab.set(t);
    if (t === 'near' && !this.position() && !this.locating()) this.locate();
  }

  protected setRadius(r: number): void {
    memory.radius = r;
    this.radius.set(r);
  }

  protected toggleOnlySaved(): void {
    memory.onlySaved = !this.onlySaved();
    this.onlySaved.set(memory.onlySaved);
  }

  protected setCity(c: string): void {
    memory.city = c;
    this.city.set(c);
  }

  protected google = googleMapsUrl;
  protected waze = wazeUrl;
}

function groupBy<T>(list: T[], key: (item: T) => string): [string, T[]][] {
  const map = new Map<string, T[]>();
  list.forEach((item) => map.set(key(item), [...(map.get(key(item)) ?? []), item]));
  return [...map.entries()].sort((a, b) => a[0].localeCompare(b[0], 'pt-BR'));
}
