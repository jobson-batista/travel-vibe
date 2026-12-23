import { ChangeDetectionStrategy, ChangeDetectorRef, Component, DestroyRef, ElementRef, afterRenderEffect, computed, inject, input, signal, viewChild, effect } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { api } from '../core/api';
import * as db from '../core/db';
import { PRICE_LABELS } from '../core/explore.service';
import { MAX_PHOTOS, RATING_LABELS, TYPE_ENTRIES, localToday, shrinkPhoto } from '../core/format';
import { TripsService } from '../core/trips.service';
import { BRAZIL, L, createMap } from '../core/map';
import { GeoResult, LocalPhoto, Place, PlaceType, Trip } from '../core/models';
import { SessionService } from '../core/session.service';
import { SyncService } from '../core/sync.service';
import { UiService } from '../core/ui.service';
import { Icon } from '../shared/icon';

interface Thumb { key: string; src: string; remove: () => void; }

@Component({
  selector: 'app-place-form',
  imports: [FormsModule, RouterLink, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (missing()) {
      <h1 class="title">Lugar não encontrado</h1>
      <a routerLink="/places">Voltar</a>
    } @else if (ready()) {
      <a class="back" [routerLink]="existing ? ['/place', base.id] : '/places'"><app-icon name="BACK" />Voltar</a>
      <h1 class="title">{{ existing ? 'Editar lugar' : 'Registrar lugar' }}</h1>
      <form class="form" novalidate (ngSubmit)="save()">
        <fieldset class="box">
          <legend>Onde fica</legend>
          <button type="button" class="button wide" [disabled]="locating()" (click)="useGps()"><app-icon name="GPS" />Usar minha localização atual</button>
          <div class="address-search">
            <input type="search" name="query" placeholder="Ex.: Marco Zero, Recife" aria-label="Buscar endereço" maxlength="200"
                   [(ngModel)]="query" (keydown.enter)="$event.preventDefault(); search()" />
            <button type="button" class="button secondary" (click)="search()">Buscar</button>
          </div>
          <p class="muted small" role="status">{{ locationStatus() }}</p>
          @if (results().length) {
            <ul class="search-results">
              @for (r of results(); track $index) {
                <li><button type="button" class="search-result" (click)="pick(r)"><strong>{{ r.name }}</strong><small>{{ r.address }}</small></button></li>
              }
            </ul>
          }
          <div class="map" #mapArea></div>
          <div class="field"><label for="address">Endereço</label><input id="address" name="address" maxlength="300" autocomplete="off" [(ngModel)]="address" /></div>
          <div class="field"><label for="city">Cidade</label><input id="city" name="city" maxlength="100" autocomplete="address-level2" [(ngModel)]="city" /></div>
        </fieldset>

        <fieldset class="box">
          <legend>O que é</legend>
          <div class="field"><label for="name">Nome do lugar</label><input id="name" name="name" required maxlength="120" autocomplete="off" [(ngModel)]="name" /></div>
          <div class="field">
            <span class="label" id="type-label">Tipo</span>
            <div class="type-picker" role="radiogroup" aria-labelledby="type-label">
              @for (t of types; track t[0]) {
                <button type="button" class="chip option" role="radio" [attr.aria-checked]="type() === t[0]" (click)="type.set(t[0])">
                  <app-icon [name]="t[0]" /><span>{{ t[1] }}</span>
                </button>
              }
            </div>
          </div>
        </fieldset>

        <fieldset class="box">
          <legend>O que você achou</legend>
          <div class="star-picker" role="group" aria-label="Nota de 1 a 5">
            @for (n of [1, 2, 3, 4, 5]; track n) {
              <button type="button" class="star" [class.active]="n <= rating()" [attr.aria-pressed]="n === rating()"
                      [attr.aria-label]="n + ' de 5: ' + labels[n]" (click)="rating.set(n)">★</button>
            }
            <span class="rating-label" aria-live="polite">{{ rating() ? labels[rating()] : 'Toque nas estrelas' }}</span>
          </div>
          <div class="field"><label for="comment">Comentário</label>
            <textarea id="comment" name="comment" maxlength="2000" rows="4" placeholder="O que você achou? O que pedir, o que evitar…" [(ngModel)]="comment"></textarea></div>
          <div class="field"><label for="visited">Data da visita</label>
            <input id="visited" name="visitedOn" type="date" required [max]="today" [(ngModel)]="visitedOn" /></div>
        </fieldset>

        <fieldset class="box">
          <legend>Dicas para quem for (opcional)</legend>
          <div class="field"><label for="tip-order">Peça / não deixe de</label>
            <input id="tip-order" name="tipOrder" maxlength="200" placeholder="Ex.: a sopa de capeletti" [(ngModel)]="tipOrder" /></div>
          <div class="field"><label for="tip-avoid">Evite</label>
            <input id="tip-avoid" name="tipAvoid" maxlength="200" placeholder="Ex.: fim de semana, lota" [(ngModel)]="tipAvoid" /></div>
          <div class="field">
            <span class="label" id="price-label">Preço</span>
            <div class="type-picker" role="radiogroup" aria-labelledby="price-label">
              @for (n of [1, 2, 3, 4]; track n) {
                <button type="button" class="chip option" role="radio" [attr.aria-checked]="priceLevel() === n"
                        [attr.aria-label]="priceNames[n]" (click)="priceLevel.set(priceLevel() === n ? null : n)">{{ prices[n] }}</button>
              }
            </div>
          </div>
          <div class="field"><label for="best-time">Melhor horário</label>
            <input id="best-time" name="bestTime" maxlength="100" placeholder="Ex.: pôr do sol, almoço em dia de semana" [(ngModel)]="bestTime" /></div>
          <div class="field"><label for="other-notes">Outras observações</label>
            <textarea id="other-notes" name="otherNotes" maxlength="2000" rows="4" placeholder="Ex.: tem estacionamento, aceita pet, leve casaco" [(ngModel)]="otherNotes"></textarea></div>
        </fieldset>

        <fieldset class="box">
          <legend>Viagem (opcional)</legend>
          @if (trips().length) {
            <div class="field"><label for="trip">Faz parte da viagem</label>
              <select id="trip" name="tripId" [(ngModel)]="tripId">
                <option [ngValue]="null">Nenhuma</option>
                @for (t of trips(); track t.id) { <option [ngValue]="t.id">{{ t.name }}</option> }
              </select></div>
          } @else {
            <p class="muted small">Agrupe lugares numa viagem, como "Serra Gaúcha, jan/2027". <a routerLink="/places" [queryParams]="{ view: 'trips' }">Criar uma viagem</a></p>
          }
        </fieldset>

        <fieldset class="box">
          <legend>Fotos (até {{ maxPhotos }})</legend>
          <div class="gallery">
            @for (t of thumbs(); track t.key) {
              <div class="gallery-item">
                <img [src]="t.src" alt="" />
                <button type="button" class="remove" aria-label="Remover foto" (click)="t.remove()"><app-icon name="CLOSE" /></button>
              </div>
            }
            @if (thumbs().length < maxPhotos) {
              <button type="button" class="add-photo" (click)="fileInput.click()"><app-icon name="PHOTO" /><span>Adicionar foto</span></button>
            }
          </div>
          <input #fileInput type="file" accept="image/*" multiple class="hidden-input" (change)="addPhotos(fileInput)" />
        </fieldset>

        @if (error()) { <p class="error" role="alert">{{ error() }}</p> }
        <button type="submit" class="button wide" [disabled]="saving()">{{ existing ? 'Salvar alterações' : 'Salvar lugar' }}</button>
      </form>
    }`,
})
export class PlaceFormPage {
  readonly id = input<string>();
  /** "Registrar lugar nesta viagem" opens the form with ?trip=<id>. */
  readonly requestedTrip = input<string | undefined>(undefined, { alias: 'trip' });
  /** "Cheguei" on a planned stop adds ?stop=<id>: name and position come from the stop (works offline). */
  readonly requestedStop = input<string | undefined>(undefined, { alias: 'stop' });
  protected readonly types = TYPE_ENTRIES;
  protected readonly labels = RATING_LABELS;
  protected readonly maxPhotos = MAX_PHOTOS;
  protected readonly today = localToday();

  protected existing = false;
  protected base!: Place;
  protected name = '';
  protected address = '';
  protected city = '';
  protected comment = '';
  protected visitedOn = this.today;
  protected query = '';
  protected tipOrder = '';
  protected tipAvoid = '';
  protected bestTime = '';
  protected otherNotes = '';
  protected tripId: string | null = null;
  protected readonly prices = PRICE_LABELS;
  protected readonly priceNames = ['', 'Barato', 'Preço médio', 'Caro', 'Muito caro'];
  protected readonly priceLevel = signal<number | null>(null);
  protected readonly trips = signal<Trip[]>([]);
  protected readonly type = signal<PlaceType>('RESTAURANT');
  protected readonly rating = signal(0);
  protected readonly ready = signal(false);
  protected readonly missing = signal(false);
  protected readonly saving = signal(false);
  protected readonly locating = signal(false);
  protected readonly error = signal('');
  protected readonly locationStatus = signal('Marque o local: use sua localização, busque o endereço ou toque no mapa.');
  protected readonly results = signal<GeoResult[]>([]);

  private readonly serverPhotos = signal<string[]>([]);
  private readonly pendingPhotos = signal<LocalPhoto[]>([]);
  private readonly newPhotos = signal<LocalPhoto[]>([]);
  private readonly deletedPhotos: string[] = [];
  private readonly urls = new Map<string, string>();
  private position: { lat: number; lon: number } | null = null;
  private map?: L.Map;
  private marker?: L.Marker;
  private readonly mapArea = viewChild<ElementRef<HTMLElement>>('mapArea');
  private readonly ui = inject(UiService);
  private readonly sync = inject(SyncService);
  private readonly session = inject(SessionService);
  private readonly router = inject(Router);
  private readonly cdr = inject(ChangeDetectorRef);
  private readonly tripService = inject(TripsService);

  protected readonly thumbs = computed<Thumb[]>(() => [
    ...this.serverPhotos().map((pid) => ({ key: pid, src: `/api/photos/${pid}`, remove: () => {
      this.serverPhotos.update((l) => l.filter((x) => x !== pid));
      this.deletedPhotos.push(pid);
    } })),
    ...this.pendingPhotos().map((ph) => ({ key: ph.id, src: this.url(ph), remove: async () => {
      await db.removePendingPhoto(ph.id);
      this.pendingPhotos.update((l) => l.filter((x) => x !== ph));
    } })),
    ...this.newPhotos().map((ph) => ({ key: ph.id, src: this.url(ph), remove: () => this.newPhotos.update((l) => l.filter((x) => x !== ph)) })),
  ]);

  constructor() {
    effect(() => { this.load(this.id()); });
    afterRenderEffect(() => {
      const area = this.mapArea()?.nativeElement;
      if (!area || this.map) return;
      this.map = createMap(area, { scrollWheelZoom: false });
      this.map.on('click', (e: L.LeafletMouseEvent) => this.setPosition(e.latlng.lat, e.latlng.lng, false));
      if (this.position) this.setPosition(this.position.lat, this.position.lon);
      else this.map.setView(BRAZIL, 4);
    });
    inject(DestroyRef).onDestroy(() => { this.map?.remove(); this.urls.forEach((u) => URL.revokeObjectURL(u)); });
  }

  private async load(id: string | undefined): Promise<void> {
    const found = id ? await db.myPlace(id) : undefined;
    if (id && !found) { this.missing.set(true); return; }
    this.existing = !!found;
    this.base = found ?? {
      id: crypto.randomUUID(), name: '', type: 'RESTAURANT', latitude: 0, longitude: 0, address: null, city: null,
      rating: 0, comment: null, visitedOn: this.today, updatedAt: '', mine: true, photos: [],
    };
    if (found) {
      this.name = found.name;
      this.address = found.address ?? '';
      this.city = found.city ?? '';
      this.comment = found.comment ?? '';
      this.visitedOn = found.visitedOn;
      this.type.set(found.type);
      this.rating.set(found.rating);
      this.position = { lat: found.latitude, lon: found.longitude };
      this.serverPhotos.set([...found.photos]);
      this.tipOrder = found.tipOrder ?? '';
      this.tipAvoid = found.tipAvoid ?? '';
      this.bestTime = found.bestTime ?? '';
      this.otherNotes = found.otherNotes ?? '';
      this.priceLevel.set(found.priceLevel ?? null);
      this.tripId = found.tripId ?? null;
      this.pendingPhotos.set(await db.placePhotos(found.id));
    }
    if (!found && this.requestedTrip()) {
      this.tripId = this.requestedTrip()!;
      const stop = this.requestedStop()
        ? (await this.tripService.get(this.tripId))?.stops?.find((s) => s.id === this.requestedStop())
        : undefined;
      if (stop) {
        this.name = stop.name;
        this.position = { lat: stop.latitude, lon: stop.longitude };
        this.locationStatus.set('Local da parada marcado. Use sua localização ou toque no mapa se estiver em outro ponto.');
        this.fillAddress(stop.latitude, stop.longitude);
      }
    }
    this.trips.set((await this.tripService.mine()).items);
    if (this.tripId && !this.trips().some((t) => t.id === this.tripId)) this.tripId = null;
    this.ready.set(true);
  }

  private url(ph: LocalPhoto): string {
    if (!this.urls.has(ph.id)) this.urls.set(ph.id, URL.createObjectURL(ph.blob));
    return this.urls.get(ph.id)!;
  }

  private setPosition(lat: number, lon: number, center = true): void {
    this.position = { lat, lon };
    if (!this.map) return;
    if (!this.marker) this.marker = L.marker([lat, lon]).addTo(this.map);
    else this.marker.setLatLng([lat, lon]);
    if (center) this.map.setView([lat, lon], 17);
    this.locationStatus.set(`Local marcado (${lat.toFixed(5)}, ${lon.toFixed(5)}). Toque no mapa para ajustar.`);
  }

  private async fillAddress(lat: number, lon: number): Promise<void> {
    if (!navigator.onLine) return;
    try {
      const r = await api.get<GeoResult>(`/api/geo/reverse?lat=${lat}&lon=${lon}`);
      if (!this.address) this.address = r.address || '';
      if (!this.city) this.city = r.city || '';
      this.cdr.markForCheck(); // plain fields changed outside a template event
    } catch { /* no address: the user can type it */ }
  }

  protected useGps(): void {
    if (!('geolocation' in navigator)) {
      this.locationStatus.set('Este aparelho não oferece localização.');
      return;
    }
    this.locationStatus.set('Obtendo sua localização…');
    this.locating.set(true);
    navigator.geolocation.getCurrentPosition((pos) => {
      this.locating.set(false);
      this.setPosition(pos.coords.latitude, pos.coords.longitude);
      this.fillAddress(pos.coords.latitude, pos.coords.longitude);
    }, (e) => {
      this.locating.set(false);
      this.locationStatus.set(e.code === 1
        ? 'Permissão de localização negada. Libere nas configurações ou busque o endereço.'
        : 'Não foi possível obter a localização. Tente de novo ou busque o endereço.');
    }, { enableHighAccuracy: true, timeout: 15000, maximumAge: 60000 });
  }

  protected async search(): Promise<void> {
    const q = this.query.trim();
    this.results.set([]);
    if (q.length < 3) { this.locationStatus.set('Digite pelo menos 3 letras.'); return; }
    if (!navigator.onLine) { this.locationStatus.set('A busca precisa de internet. Sem conexão, use sua localização.'); return; }
    this.locationStatus.set('Buscando…');
    try {
      const list = await api.get<GeoResult[]>(`/api/geo/search?q=${encodeURIComponent(q)}`);
      this.locationStatus.set(list.length ? 'Escolha um resultado:' : 'Nada encontrado. Tente outro termo.');
      this.results.set(list);
    } catch (e) {
      this.locationStatus.set((e as Error).message);
    }
  }

  protected pick(r: GeoResult): void {
    this.setPosition(r.latitude, r.longitude);
    if (!this.name) this.name = r.name || '';
    this.address = r.address || '';
    this.city = r.city || '';
    this.results.set([]);
  }

  protected async addPhotos(input: HTMLInputElement): Promise<void> {
    for (const file of Array.from(input.files ?? [])) {
      if (this.thumbs().length >= MAX_PHOTOS) {
        this.ui.showToast(`Cada lugar pode ter até ${MAX_PHOTOS} fotos.`, 'error');
        break;
      }
      try {
        const blob = await shrinkPhoto(file);
        this.newPhotos.update((l) => [...l, { id: crypto.randomUUID(), placeId: this.base.id, blob }]);
      } catch (e) {
        this.ui.showToast((e as Error).message, 'error');
      }
    }
    input.value = '';
  }

  protected async save(): Promise<void> {
    const missing: string[] = [];
    if (!this.name.trim()) missing.push('o nome');
    if (!this.position) missing.push('o local (use sua localização ou busque o endereço)');
    if (!this.rating()) missing.push('a nota');
    if (!this.visitedOn) missing.push('a data da visita');
    if (missing.length) {
      this.error.set(`Falta informar ${missing.join(', ')}.`);
      return;
    }
    this.error.set('');
    this.saving.set(true);
    const now = new Date().toISOString();
    const place: Place = {
      ...this.base,
      name: this.name.trim(), type: this.type(), latitude: this.position!.lat, longitude: this.position!.lon,
      address: this.address.trim() || null, city: this.city.trim() || null, rating: this.rating(),
      comment: this.comment.trim() || null, visitedOn: this.visitedOn, updatedAt: now,
      createdAt: this.base.createdAt || now, photos: this.serverPhotos(), mine: true, authorName: this.session.me()?.name,
      tipOrder: this.tipOrder.trim() || null, tipAvoid: this.tipAvoid.trim() || null, priceLevel: this.priceLevel(),
      bestTime: this.bestTime.trim() || null, otherNotes: this.otherNotes.trim() || null, tripId: this.tripId,
      tripName: this.trips().find((t) => t.id === this.tripId)?.name ?? null,
    };
    await db.savePlaceLocal(place, this.newPhotos(), this.deletedPhotos);
    await this.sync.refreshPending();
    this.ui.showToast(navigator.onLine ? 'Lugar salvo.' : 'Lugar salvo no aparelho. Será enviado quando houver internet.', 'ok');
    this.sync.sync();
    this.router.navigate(['/place', place.id]);
  }
}
