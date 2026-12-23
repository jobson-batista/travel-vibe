import { ChangeDetectionStrategy, Component, computed, inject, input, output, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ApiError } from '../core/api';
import { ExploreService } from '../core/explore.service';
import { Place, Trip } from '../core/models';
import { AlongPlace, RoutePlan, alongRoute, formatKm, insertIndex } from '../core/route';
import { TripsService } from '../core/trips.service';
import { UiService } from '../core/ui.service';
import { Rating } from './rating';

const FIRST_PAGE = 8;

/**
 * "No caminho": friends' places and my "Quero ir" near the trip's route, in road order. Worked out on the phone
 * from the lists kept on the device, so it works without signal.
 */
@Component({
  selector: 'app-along-route',
  imports: [RouterLink, Rating],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="along" aria-labelledby="along-title">
      <h2 id="along-title">No caminho</h2>
      @if (!loaded()) {
        <p class="muted small">Procurando lugares dos amigos perto da rota…</p>
      } @else if (!found().length) {
        <p class="muted small">Nenhum lugar dos seus amigos nem do seu "Quero ir" a até 5 km desta rota.</p>
      } @else {
        <p class="muted small">{{ found().length === 1 ? '1 lugar' : found().length + ' lugares' }} dos amigos ou do seu "Quero ir" a até 5 km da rota, na ordem da estrada.</p>
        <ol class="along-list">
          @for (a of shown(); track a.place.id) {
            <li>
              <span class="along-km">km {{ km(a.alongKm) }}</span>
              <div class="along-what">
                <a [routerLink]="['/place', a.place.id]"><strong>{{ a.place.name }}</strong></a>
                <span class="line"><app-rating [value]="a.place.rating" [showLabel]="false" />
                  <span class="muted small">{{ a.place.authorName ? 'de ' + a.place.authorName : 'seu' }}{{ a.offKm >= 0.5 ? ' · ' + off(a.offKm) + ' da estrada' : '' }}</span></span>
                @if (a.place.tipOrder) { <span class="muted small">Peça: {{ a.place.tipOrder }}</span> }
              </div>
              @if (canPlan()) {
                <button type="button" class="button small secondary" [disabled]="busy()" (click)="add(a)">Parar aqui</button>
              }
            </li>
          }
        </ol>
        @if (found().length > shown().length) {
          <button type="button" class="link-button" (click)="all.set(true)">Mostrar os outros {{ found().length - shown().length }}</button>
        }
      }
    </section>`,
})
export class AlongRoute {
  readonly trip = input.required<Trip>();
  readonly plan = input.required<RoutePlan>();
  readonly canPlan = input(false);
  readonly changed = output<Trip>();
  private readonly explore = inject(ExploreService);
  private readonly trips = inject(TripsService);
  private readonly ui = inject(UiService);
  private readonly places = signal<Place[]>([]);
  protected readonly loaded = signal(false);
  protected readonly busy = signal(false);
  protected readonly all = signal(false);
  protected readonly found = computed<AlongPlace[]>(() => alongRoute(this.plan(), this.places(), this.trip().stops ?? []));
  protected readonly shown = computed(() => (this.all() ? this.found() : this.found().slice(0, FIRST_PAGE)));

  protected km = (v: number) => Math.round(v).toLocaleString('pt-BR');
  protected off = formatKm;

  constructor() {
    Promise.all([this.explore.friendPlaces(), this.explore.saved()]).then(([friends, saved]) => {
      this.places.set([...saved.items, ...friends.items]);
      this.loaded.set(true);
    });
  }

  protected async add(a: AlongPlace): Promise<void> {
    this.busy.set(true);
    try {
      const index = insertIndex(this.plan(), a.alongKm);
      const trip = await this.trips.insertStop(this.trip().id, {
        name: a.place.name, latitude: a.place.latitude, longitude: a.place.longitude, sourcePlaceId: a.place.id,
        day: this.trip().stops?.[Math.max(0, index - 1)]?.day ?? null,
      }, index);
      this.ui.showToast(`${a.place.name} entrou no roteiro.`, 'ok');
      this.changed.emit(trip);
    } catch (e) {
      const err = e as ApiError;
      this.ui.showToast(err.offline ? 'Sem conexão. Mudar o roteiro precisa de internet.' : err.message, 'error');
    } finally {
      this.busy.set(false);
    }
  }
}
