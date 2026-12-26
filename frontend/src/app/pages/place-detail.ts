import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, afterRenderEffect, inject, input, signal, viewChild, effect } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { api } from '../core/api';
import * as db from '../core/db';
import { formatDate, formatMoment, fullDateTime } from '../core/format';
import { L, createMap } from '../core/map';
import { Place } from '../core/models';
import { SyncService } from '../core/sync.service';
import { UiService } from '../core/ui.service';
import { ExploreService, PRICE_LABELS, googleMapsUrl, wazeUrl } from '../core/explore.service';
import { Comments } from '../shared/comments';
import { AddToTrip } from '../shared/add-to-trip';
import { Icon } from '../shared/icon';
import { Recommend } from '../shared/recommend';
import { TipThanks } from '../shared/tip-thanks';
import { PhotoCarousel, PhotoSource } from '../shared/photo-carousel';
import { PhotoViewer } from '../shared/photo-viewer';
import { Rating, TypeChip } from '../shared/rating';

/**
 * Mine from IndexedDB (fresh "Quero ir"/comment data from the API when online).
 * A friend's from the API when online (the server checks the friendship), else from the copies on the device.
 */
async function findPlace(id: string): Promise<Place | null> {
  const mine = await db.myPlace(id);
  if (navigator.onLine) {
    try {
      const fromServer = await api.get<Place>(`/api/places/${id}`);
      // My local copy may have edits not yet sent: keep its fields, take only the social counters.
      return mine ? { ...mine, mine: true, commentCount: fromServer.commentCount } : fromServer;
    } catch { /* fall back to the device copies */ }
  }
  if (mine) return { ...mine, mine: true };
  for (const key of ['feed', 'friendPlaces', 'saved']) {
    const found = ((await db.cacheGet<Place[]>(key)) || []).find((p) => p.id === id);
    if (found) return found;
  }
  return null;
}

@Component({
  selector: 'app-place-detail',
  imports: [RouterLink, Icon, Rating, TypeChip, PhotoCarousel, PhotoViewer, Comments, Recommend, TipThanks, AddToTrip],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (place(); as p) {
      <a class="back" [routerLink]="p.mine ? '/places' : '/feed'"><app-icon name="BACK" />Voltar</a>
      @if (!p.mine) { <p class="byline">Registrado por <strong>{{ p.authorName }}</strong></p> }
      @if (photos().length) {
        <app-photo-carousel [photos]="photos()" [placeName]="p.name" [type]="p.type" [location]="p.city"
                            [expandable]="true" (expand)="viewer.show($event)" />
        <app-photo-viewer #viewer [photos]="photos()" [placeName]="p.name" [type]="p.type" />
      }
      <h1 class="title">{{ p.name }}</h1>
      <div class="line"><app-rating [value]="p.rating" /><app-type-chip [type]="p.type" />
        @if (complete(p)) { <span class="chip quality" title="Tem foto, nota e dica">Registro completo</span> }</div>
      <p class="muted">Visitado em {{ date(p.visitedOn) }}</p>
      @if (p.createdAt) {
        <p class="muted small stamps">
          <span>Registrado <time [attr.datetime]="p.createdAt" [title]="full(p.createdAt)">{{ at(p.createdAt) }}</time></span>
          @if (edited(p)) {
            <span>Atualizado <time [attr.datetime]="p.updatedAt" [title]="full(p.updatedAt)">{{ at(p.updatedAt) }}</time></span>
          }
        </p>
      }
      @if (p.tripId && p.tripName) {
        <p class="muted">Parte da viagem <a [routerLink]="['/trip', p.tripId]">{{ p.tripName }}</a></p>
      }
      @if (p.comment) { <p class="comment">{{ p.comment }}</p> }
      @if (p.tipOrder || p.tipAvoid || p.priceLevel || p.bestTime || p.otherNotes) {
        <dl class="tips">
          @if (p.tipOrder) { <div><dt>Peça</dt><dd>{{ p.tipOrder }}</dd></div> }
          @if (p.tipAvoid) { <div><dt>Evite</dt><dd>{{ p.tipAvoid }}</dd></div> }
          @if (p.priceLevel) { <div><dt>Preço</dt><dd>{{ prices[p.priceLevel] }}</dd></div> }
          @if (p.bestTime) { <div><dt>Melhor horário</dt><dd>{{ p.bestTime }}</dd></div> }
          @if (p.otherNotes) { <div class="stacked"><dt>Outras observações</dt><dd>{{ p.otherNotes }}</dd></div> }
        </dl>
      }
      <div class="map" #mapArea></div>
      <p class="muted small">{{ address(p) }}</p>
      <div class="actions">
        @if (!p.mine) {
          <button type="button" class="button" [class.secondary]="p.saved" [attr.aria-pressed]="!!p.saved" (click)="toggleSaved(p)">
            <app-icon name="BOOKMARK" />{{ p.saved ? 'Na sua lista "Quero ir"' : 'Quero ir' }}
          </button>
        }
        <a class="button" [class.secondary]="!p.mine" target="_blank" rel="noopener" [href]="directions(p)"><app-icon name="ROUTE" />Google Maps</a>
        <a class="button secondary" target="_blank" rel="noopener" [href]="waze(p)">Waze</a>
        @if (p.mine) {
          <a class="button secondary" [routerLink]="['/edit', p.id]">Editar</a>
          <button type="button" class="button text-danger" (click)="remove(p)">Excluir</button>
        }
      </div>
      <div class="add-to-trip-area"><app-add-to-trip [place]="p" /></div>
      @if (!p.mine) { <app-tip-thanks [placeId]="p.id" [owner]="p.authorName || 'quem registrou'" [saved]="p.saved" /> }
      <div class="recommend-area"><app-recommend [placeId]="p.id" /></div>
      <app-comments [placeId]="p.id" />
    } @else if (notFound()) {
      <h1 class="title">Lugar não encontrado</h1>
      <a routerLink="/places">Voltar</a>
    }`,
})
export class PlaceDetailPage {
  readonly id = input.required<string>();
  protected readonly place = signal<Place | null>(null);
  protected readonly photos = signal<PhotoSource[]>([]);
  protected readonly notFound = signal(false);
  private readonly mapArea = viewChild<ElementRef<HTMLElement>>('mapArea');
  private readonly ui = inject(UiService);
  private readonly sync = inject(SyncService);
  private readonly router = inject(Router);
  private urls: string[] = [];
  private map?: L.Map;

  constructor() {
    effect(() => { this.load(this.id()); });
    afterRenderEffect(() => {
      const area = this.mapArea()?.nativeElement;
      const p = this.place();
      if (!area || !p || this.map) return;
      this.map = createMap(area, { scrollWheelZoom: false }).setView([p.latitude, p.longitude], 16);
      L.marker([p.latitude, p.longitude]).addTo(this.map);
    });
    inject(DestroyRef).onDestroy(() => { this.map?.remove(); this.urls.forEach((u) => URL.revokeObjectURL(u)); });
  }

  private async load(id: string): Promise<void> {
    const p = await findPlace(id);
    if (!p) { this.notFound.set(true); return; }
    const local = p.mine ? await db.placePhotos(p.id) : [];
    this.urls = local.map((ph) => URL.createObjectURL(ph.blob));
    this.photos.set([
      ...p.photos.map((pid) => ({ id: pid, src: `/api/photos/${pid}` })),
      ...local.map((ph, i) => ({ id: ph.id, src: this.urls[i] })),
    ]);
    this.place.set(p);
  }

  protected date = formatDate;
  /** Photo, rating (always present) and at least one tip: a record that helps whoever goes next. */
  protected complete = (p: Place) => this.photos().length > 0
    && !!(p.tipOrder || p.tipAvoid || p.priceLevel || p.bestTime || p.otherNotes);
  protected at = formatMoment;
  protected full = fullDateTime;
  /** Changed after it was registered (a minute of margin: the first save also sets the edit time). */
  protected edited = (p: Place) =>
    !!p.createdAt && !!p.updatedAt && Date.parse(p.updatedAt) - Date.parse(p.createdAt) > 60_000;
  protected address = (p: Place) => [p.address, p.city].filter(Boolean).join(', ') || 'Sem endereço registrado';
  protected directions = googleMapsUrl;
  protected waze = wazeUrl;
  protected readonly prices = PRICE_LABELS;
  private readonly explore = inject(ExploreService);

  protected async toggleSaved(p: Place): Promise<void> {
    const saved = await this.explore.toggleSaved(p);
    if (saved !== null) this.place.set({ ...p, saved });
  }

  protected async remove(p: Place): Promise<void> {
    if (!(await this.ui.confirm(`Excluir "${p.name}" e as fotos dele? Não dá para desfazer.`, 'Excluir lugar'))) return;
    await db.deletePlaceLocal(p.id);
    await this.sync.refreshPending();
    this.sync.sync();
    this.ui.showToast('Lugar excluído.');
    this.router.navigateByUrl('/places');
  }
}
