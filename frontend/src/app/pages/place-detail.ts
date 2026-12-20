import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, afterRenderEffect, inject, input, signal, viewChild, effect } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { api } from '../core/api';
import * as db from '../core/db';
import { formatDate } from '../core/format';
import { L, createMap } from '../core/map';
import { Place } from '../core/models';
import { SyncService } from '../core/sync.service';
import { UiService } from '../core/ui.service';
import { Icon } from '../shared/icon';
import { PhotoCarousel, PhotoSource } from '../shared/photo-carousel';
import { Rating, TypeChip } from '../shared/rating';

/** Mine from IndexedDB; a friend's from the saved feed or the API (the server checks the friendship). */
async function findPlace(id: string): Promise<Place | null> {
  const mine = await db.myPlace(id);
  if (mine) return { ...mine, mine: true };
  const feed = (await db.cacheGet<Place[]>('feed')) || [];
  const fromFeed = feed.find((p) => p.id === id);
  if (fromFeed) return fromFeed;
  try {
    return await api.get<Place>(`/api/places/${id}`);
  } catch {
    return null;
  }
}

@Component({
  selector: 'app-place-detail',
  imports: [RouterLink, Icon, Rating, TypeChip, PhotoCarousel],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (place(); as p) {
      <a class="back" [routerLink]="p.mine ? '/places' : '/feed'"><app-icon name="BACK" />Voltar</a>
      @if (!p.mine) { <p class="byline">Registrado por <strong>{{ p.authorName }}</strong></p> }
      @if (photos().length) {
        <app-photo-carousel [photos]="photos()" [placeName]="p.name" [type]="p.type" [location]="p.city" />
      }
      <h1 class="title">{{ p.name }}</h1>
      <div class="line"><app-rating [value]="p.rating" /><app-type-chip [type]="p.type" /></div>
      <p class="muted">Visitado em {{ date(p.visitedOn) }}</p>
      @if (p.comment) { <p class="comment">{{ p.comment }}</p> }
      <div class="map" #mapArea></div>
      <p class="muted small">{{ address(p) }}</p>
      <div class="actions">
        <a class="button" target="_blank" rel="noopener" [href]="directions(p)"><app-icon name="ROUTE" />Como chegar</a>
        @if (p.mine) {
          <a class="button secondary" [routerLink]="['/edit', p.id]">Editar</a>
          <button type="button" class="button text-danger" (click)="remove(p)">Excluir</button>
        }
      </div>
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
  protected address = (p: Place) => [p.address, p.city].filter(Boolean).join(', ') || 'Sem endereço registrado';
  protected directions = (p: Place) => `https://www.google.com/maps/dir/?api=1&destination=${p.latitude},${p.longitude}`;

  protected async remove(p: Place): Promise<void> {
    if (!(await this.ui.confirm(`Excluir "${p.name}" e as fotos dele? Não dá para desfazer.`, 'Excluir lugar'))) return;
    await db.deletePlaceLocal(p.id);
    await this.sync.refreshPending();
    this.sync.sync();
    this.ui.showToast('Lugar excluído.');
    this.router.navigateByUrl('/places');
  }
}
