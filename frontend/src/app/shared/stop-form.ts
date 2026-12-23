import { ChangeDetectionStrategy, Component, computed, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { api, ApiError } from '../core/api';
import { ExploreService, currentPosition } from '../core/explore.service';
import { GeoResult, Place, Trip } from '../core/models';
import { dayLabel, tripDays } from '../core/route';
import { TripsService } from '../core/trips.service';
import { UiService } from '../core/ui.service';

type Source = 'search' | 'saved' | 'here';

/** Adds a stop to a trip: from an address search, from "Quero ir", or where I am now. Needs a connection. */
@Component({
  selector: 'app-stop-form',
  imports: [FormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="box stop-form" aria-labelledby="stop-form-title">
      <h2 id="stop-form-title">Adicionar parada</h2>
      <div class="segmented" role="tablist" aria-label="De onde vem a parada">
        <button type="button" role="tab" [attr.aria-selected]="source() === 'search'" (click)="source.set('search')">Endereço</button>
        <button type="button" role="tab" [attr.aria-selected]="source() === 'saved'" (click)="openSaved()">Quero ir</button>
        <button type="button" role="tab" [attr.aria-selected]="source() === 'here'" (click)="source.set('here')">Onde estou</button>
      </div>
      @if (days().length) {
        <div class="field">
          <label for="stop-day">Dia</label>
          <select id="stop-day" name="day" [(ngModel)]="day">
            <option [ngValue]="null">Sem dia</option>
            @for (d of days(); track d; let i = $index) { <option [ngValue]="d">Dia {{ i + 1 }} · {{ label(d) }}</option> }
          </select>
        </div>
      }
      @switch (source()) {
        @case ('search') {
          <div class="address-search">
            <input type="search" name="query" placeholder="Ex.: Canoa Quebrada, Aracati" aria-label="Buscar endereço" maxlength="200"
                   [(ngModel)]="query" (keydown.enter)="$event.preventDefault(); search()" />
            <button type="button" class="button secondary" [disabled]="busy()" (click)="search()">Buscar</button>
          </div>
          <p class="muted small" role="status">{{ status() }}</p>
          @if (results().length) {
            <ul class="search-results">
              @for (r of results(); track $index) {
                <li><button type="button" class="search-result" [disabled]="busy()" (click)="addResult(r)"><strong>{{ r.name }}</strong><small>{{ r.address }}</small></button></li>
              }
            </ul>
          }
        }
        @case ('saved') {
          @if (saved().length) {
            <ul class="search-results">
              @for (p of saved(); track p.id) {
                <li><button type="button" class="search-result" [disabled]="busy()" (click)="addPlace(p)">
                  <strong>{{ p.name }}</strong><small>{{ p.city || p.address }}{{ p.authorName ? ' · de ' + p.authorName : '' }}</small>
                </button></li>
              }
            </ul>
          } @else {
            <p class="muted small">{{ savedLoaded() ? 'Sua lista "Quero ir" está vazia. Guarde lugares dos amigos para usar aqui.' : 'Carregando…' }}</p>
          }
        }
        @case ('here') {
          <div class="field"><label for="stop-name">Nome da parada</label>
            <input id="stop-name" name="name" maxlength="120" placeholder="Ex.: Posto na BR-116" [(ngModel)]="hereName" /></div>
          <button type="button" class="button" [disabled]="busy() || !hereName.trim()" (click)="addHere()">Adicionar onde estou</button>
        }
      }
    </section>`,
})
export class StopForm {
  readonly trip = input.required<Trip>();
  /** The trip with the new stop, at the end of the list. */
  readonly added = output<Trip>();
  private readonly trips = inject(TripsService);
  private readonly explore = inject(ExploreService);
  private readonly ui = inject(UiService);
  protected readonly source = signal<Source>('search');
  protected readonly busy = signal(false);
  protected readonly status = signal('Busque uma cidade, um posto, uma praia…');
  protected readonly results = signal<GeoResult[]>([]);
  protected readonly saved = signal<Place[]>([]);
  protected readonly savedLoaded = signal(false);
  protected readonly days = computed(() => tripDays(this.trip()));
  protected query = '';
  protected hereName = '';
  protected day: string | null = null;
  private dayPicked = false;

  protected label = dayLabel;

  constructor() {
    // Starts on the day of the last stop, so a list is built day by day.
    queueMicrotask(() => {
      if (!this.dayPicked) this.day = this.trip().stops?.at(-1)?.day ?? this.days()[0] ?? null;
    });
  }

  protected async openSaved(): Promise<void> {
    this.source.set('saved');
    if (this.savedLoaded()) return;
    this.saved.set((await this.explore.saved()).items);
    this.savedLoaded.set(true);
  }

  protected async search(): Promise<void> {
    const q = this.query.trim();
    this.results.set([]);
    if (q.length < 3) { this.status.set('Digite pelo menos 3 letras.'); return; }
    if (!navigator.onLine) { this.status.set('A busca precisa de internet.'); return; }
    this.status.set('Buscando…');
    try {
      const list = await api.get<GeoResult[]>(`/api/geo/search?q=${encodeURIComponent(q)}`);
      this.status.set(list.length ? 'Toque no resultado para adicionar:' : 'Nada encontrado. Tente outro termo.');
      this.results.set(list);
    } catch (e) {
      this.status.set((e as Error).message);
    }
  }

  protected addResult(r: GeoResult): Promise<void> {
    return this.add({ name: r.name || r.city || 'Parada', latitude: r.latitude, longitude: r.longitude });
  }

  protected addPlace(p: Place): Promise<void> {
    return this.add({ name: p.name, latitude: p.latitude, longitude: p.longitude, sourcePlaceId: p.id });
  }

  protected async addHere(): Promise<void> {
    this.busy.set(true);
    try {
      const pos = await currentPosition();
      await this.add({ name: this.hereName.trim(), latitude: pos.coords.latitude, longitude: pos.coords.longitude });
      this.hereName = '';
    } catch (e) {
      this.ui.showToast((e as Error).message, 'error'); // no position
    } finally {
      this.busy.set(false);
    }
  }

  private async add(s: { name: string; latitude: number; longitude: number; sourcePlaceId?: string }): Promise<void> {
    this.busy.set(true);
    this.dayPicked = true;
    try {
      const trip = await this.trips.addStop(this.trip().id, { ...s, name: s.name.slice(0, 120), day: this.day });
      this.results.set([]);
      this.query = '';
      this.ui.showToast(`${s.name} entrou no roteiro.`, 'ok');
      this.added.emit(trip);
    } catch (e) {
      const err = e as ApiError;
      this.ui.showToast(err.offline ? 'Sem conexão. Mudar o roteiro precisa de internet.' : err.message, 'error');
    } finally {
      this.busy.set(false);
    }
  }
}
