import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, afterRenderEffect, computed, effect, inject, input, output, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { ApiError } from '../core/api';
import { localToday } from '../core/format';
import { L, createMap } from '../core/map';
import { Trip, TripStop } from '../core/models';
import {
  FuelSettings, LONG_DAY_MINUTES, parseDecimal, appleMapsTo, buildPlan, dayLabel, dayTotals, formatKm, formatMinutes, fuelCost,
  googleLinks, googleRoute, money, tripDays, tripPhase, wazeTo,
} from '../core/route';
import { TripsService } from '../core/trips.service';
import { UiService } from '../core/ui.service';
import { AlongRoute } from './along-route';
import { Icon } from './icon';
import { StopForm } from './stop-form';

interface DayGroup {
  day: string | null;
  label: string;
  /** Index of each stop in the whole list. */
  items: { stop: TripStop; index: number }[];
  km: number;
  minutes: number;
  googleLinks: string[];
}

const FUEL_KEY = 'fuel';
/** Route failures that will not change by trying again in this visit (no key, quota). */
let routeBlockedMessage = '';

/**
 * The trip planner: stops by day on a road ladder, the route on the map, distance and time per leg and per day,
 * fuel, "No caminho" and the links that hand each stop to Waze, Google Maps or Apple Maps.
 */
@Component({
  selector: 'app-trip-planner',
  imports: [FormsModule, RouterLink, AlongRoute, Icon, StopForm],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @let t = trip();
    @let stops = t.stops ?? [];
    <section class="planner" aria-labelledby="planner-title">
      <div class="planner-head">
        <h2 id="planner-title">Roteiro</h2>
        <span class="phase">{{ phaseText() }}</span>
      </div>

      @if (stops.length) {
        <div class="map large-ish" #mapArea></div>
        @if (stops.length > 1) {
          <p class="route-total"><strong>{{ km(totalKm()) }}</strong> · {{ minutes(totalMinutes()) }} de direção</p>
          <p class="muted small" role="status">{{ routeNote() }}</p>
        }
        @if (stops.length > 0) {
          <a class="button wide" [routerLink]="['/trip', t.id, 'road']"><app-icon name="ROUTE" />Modo estrada</a>
        }

        @for (g of groups(); track g.day) {
          <div class="day">
            <div class="day-head">
              <h3>{{ g.label }}</h3>
              @if (g.km > 0) { <span class="muted small">{{ km(g.km) }} · {{ minutes(g.minutes) }}</span> }
            </div>
            @if (g.minutes > longDay) { <p class="notice">Mais de 8 horas de direção neste dia. Vale dividir o trecho.</p> }
            <ol class="ladder">
              @for (item of g.items; track item.stop.id) {
                @let s = item.stop;
                @if (item.index > 0) {
                  <li class="leg" aria-label="Trecho até {{ s.name }}">
                    <span>{{ km(plan().legs[item.index - 1].km) }} · {{ minutes(plan().legs[item.index - 1].minutes) }}</span>
                  </li>
                }
                <li class="stop" [class.visited]="s.visitedPlaceId">
                  <span class="stop-number" aria-hidden="true">{{ item.index + 1 }}</span>
                  <div class="stop-body">
                    <div class="stop-title">
                      @if (s.sourcePlaceId) { <a [routerLink]="['/place', s.sourcePlaceId]"><strong>{{ s.name }}</strong></a> }
                      @else { <strong>{{ s.name }}</strong> }
                      @if (s.visitedPlaceId) { <a class="badge" [routerLink]="['/place', s.visitedPlaceId]">Visitado</a> }
                    </div>
                    @if (s.note) { <p class="stop-note">{{ s.note }}</p> }
                    <p class="nav-links">
                      <a [href]="waze(s)" target="_blank" rel="noopener">Waze</a>
                      <a [href]="google(s)" target="_blank" rel="noopener">Google Maps</a>
                      @if (apple) { <a [href]="appleMaps(s)" target="_blank" rel="noopener">Mapas</a> }
                      @if (t.canPost && !s.visitedPlaceId && phase() !== 'planned') {
                        <a [routerLink]="['/new']" [queryParams]="{ trip: t.id, stop: s.id }">Cheguei</a>
                      }
                      @if (t.canPost) { <button type="button" class="link-button" (click)="startEdit(s)" [attr.aria-expanded]="editingId() === s.id">Editar</button> }
                    </p>
                    @if (editingId() === s.id) {
                      <form class="stop-edit form" (ngSubmit)="saveEdit(s)">
                        <div class="field"><label for="edit-name">Nome</label><input id="edit-name" name="name" required maxlength="120" [(ngModel)]="editName" /></div>
                        @if (days().length) {
                          <div class="field"><label for="edit-day">Dia</label>
                            <select id="edit-day" name="day" [(ngModel)]="editDay">
                              <option [ngValue]="null">Sem dia</option>
                              @for (d of days(); track d; let i = $index) { <option [ngValue]="d">Dia {{ i + 1 }} · {{ label(d) }}</option> }
                            </select></div>
                        }
                        <div class="field"><label for="edit-note">Observação</label>
                          <input id="edit-note" name="note" maxlength="200" placeholder="Ex.: abastecer, almoço, dormir" [(ngModel)]="editNote" /></div>
                        <div class="actions">
                          <button type="submit" class="button small" [disabled]="busy()">Salvar</button>
                          <button type="button" class="button small secondary" [disabled]="busy() || item.index === 0" (click)="move(item.index, -1)">Subir</button>
                          <button type="button" class="button small secondary" [disabled]="busy() || item.index === stops.length - 1" (click)="move(item.index, 1)">Descer</button>
                          <button type="button" class="button small text-danger" [disabled]="busy()" (click)="remove(s)">Tirar do roteiro</button>
                        </div>
                      </form>
                    }
                  </div>
                </li>
              }
            </ol>
            @if (g.googleLinks.length === 1) {
              <a class="day-link" [href]="g.googleLinks[0]" target="_blank" rel="noopener">Abrir o dia inteiro no Google Maps</a>
            } @else if (g.googleLinks.length > 1) {
              <p class="day-link">Dia no Google Maps:
                @for (link of g.googleLinks; track $index) { <a [href]="link" target="_blank" rel="noopener">parte {{ $index + 1 }}</a>{{ $last ? '' : ', ' }} }
              </p>
            }
          </div>
        }

        @if (stops.length > 1) {
          <details class="box fuel">
            <summary>Combustível: {{ fuelSummary() }}</summary>
            <div class="three-fields">
              <div class="field"><label for="fuel-km">Km por litro</label>
                <input id="fuel-km" name="km" type="text" inputmode="decimal" autocomplete="off" maxlength="5" [value]="fuelText().kmPerLiter" (input)="setFuel('kmPerLiter', $event)" /></div>
              <div class="field"><label for="fuel-price">Preço do litro</label>
                <input id="fuel-price" name="price" type="text" inputmode="decimal" autocomplete="off" maxlength="6" [value]="fuelText().pricePerLiter" (input)="setFuel('pricePerLiter', $event)" /></div>
              <div class="field"><label for="fuel-people">Dividir por</label>
                <input id="fuel-people" name="people" type="text" inputmode="numeric" autocomplete="off" maxlength="2" [value]="fuelText().people" (input)="setFuel('people', $event)" /></div>
            </div>
            <small class="muted">Ida só, pela distância do roteiro. Os valores ficam neste aparelho.</small>
          </details>
          <app-along-route [trip]="t" [plan]="plan()" [canPlan]="!!t.canPost" (changed)="changed.emit($event)" />
        }
      } @else if (t.canPost) {
        <p class="muted">Monte o caminho antes de sair: cidades, postos, onde dormir e os lugares que os amigos indicaram. O app soma a distância e o tempo de cada dia.</p>
      } @else {
        <p class="muted">Ainda sem paradas planejadas.</p>
      }

      @if (t.canPost) {
        @if (adding()) {
          <app-stop-form [trip]="t" (added)="changed.emit($event)" />
          <button type="button" class="button secondary wide" (click)="adding.set(false)">Fechar</button>
        } @else {
          <button type="button" class="button secondary wide" (click)="adding.set(true)"><app-icon name="PLUS" />Adicionar parada</button>
        }
      }
    </section>`,
})
export class TripPlanner {
  readonly trip = input.required<Trip>();
  readonly changed = output<Trip>();
  private readonly trips = inject(TripsService);
  private readonly ui = inject(UiService);
  protected readonly plan = computed(() => buildPlan(this.trip().stops ?? [], this.trip().route ?? null));
  protected readonly days = computed(() => tripDays(this.trip()));
  protected readonly adding = signal(false);
  protected readonly busy = signal(false);
  protected readonly editingId = signal<string | null>(null);
  protected readonly routing = signal(false);
  private readonly routeError = signal('');
  protected readonly fuel = signal<FuelSettings>(readFuel());
  /** What is typed in each fuel field, kept apart so "6," stays on screen while the number is 6. */
  protected readonly fuelText = signal<Record<keyof FuelSettings, string>>({
    kmPerLiter: decimalText(this.fuel().kmPerLiter),
    pricePerLiter: decimalText(this.fuel().pricePerLiter),
    people: String(this.fuel().people),
  });
  protected readonly longDay = LONG_DAY_MINUTES;
  protected readonly apple = /iPhone|iPad|Macintosh/.test(navigator.userAgent);
  protected editName = '';
  protected editDay: string | null = null;
  protected editNote = '';
  private readonly mapArea = viewChild<ElementRef<HTMLElement>>('mapArea');
  private map?: L.Map;
  private routeTimer?: ReturnType<typeof setTimeout>;
  private failedFor = '';

  protected readonly totalKm = computed(() => this.plan().legs.reduce((sum, l) => sum + l.km, 0));
  protected readonly totalMinutes = computed(() => this.plan().legs.reduce((sum, l) => sum + l.minutes, 0));

  protected readonly phase = computed(() => tripPhase(this.trip(), localToday()));
  protected readonly phaseText = computed(() => {
    const t = this.trip();
    const today = localToday();
    switch (this.phase()) {
      case 'planned': {
        const n = Math.round((Date.parse(t.startedOn) - Date.parse(today)) / 86_400_000);
        return n === 1 ? 'Sai amanhã' : `Faltam ${n} dias`;
      }
      case 'active': return 'Na estrada';
      default: return 'Feita';
    }
  });

  protected readonly routeNote = computed(() => {
    if (this.routing()) return 'Calculando a rota pelas estradas…';
    if (!this.plan().estimated) return 'Rota pelas estradas (sem trânsito).';
    const why = this.routeError() || routeBlockedMessage;
    return `Estimativa em linha reta.${why ? ' ' + why : ''}`;
  });

  protected readonly groups = computed<DayGroup[]>(() => {
    const stops = this.trip().stops ?? [];
    const plan = this.plan();
    const tripDayList = this.days();
    const out: DayGroup[] = [];
    stops.forEach((stop, index) => {
      let g = out.at(-1);
      if (!g || g.day !== stop.day) {
        const n = stop.day ? tripDayList.indexOf(stop.day) : -1;
        g = {
          day: stop.day,
          label: stop.day ? `${n >= 0 ? 'Dia ' + (n + 1) + ' · ' : ''}${dayLabel(stop.day)}` : (index === 0 ? 'Paradas' : 'Sem dia'),
          items: [], km: 0, minutes: 0, googleLinks: [],
        };
        out.push(g);
      }
      g.items.push({ stop, index });
      if (index > 0) { g.km += plan.legs[index - 1].km; g.minutes += plan.legs[index - 1].minutes; }
    });
    for (const g of out) {
      // The day starts where the previous one ended.
      const first = g.items[0].index;
      const chain = stops.slice(Math.max(0, first - 1), g.items.at(-1)!.index + 1);
      g.googleLinks = chain.length > 1 ? googleLinks(chain) : [];
    }
    return out;
  });

  protected readonly fuelSummary = computed(() => {
    const cost = fuelCost(this.totalKm(), this.fuel());
    if (!cost) return 'informe o consumo e o preço';
    const people = Math.max(1, Math.round(this.fuel().people) || 1);
    return `${Math.round(cost.liters)} L, ${money(cost.total)}${people > 1 ? ` (${money(cost.each)} por pessoa)` : ''}`;
  });

  constructor() {
    afterRenderEffect(() => {
      const area = this.mapArea()?.nativeElement;
      const stops = this.trip().stops ?? [];
      const plan = this.plan();
      this.map?.remove();
      this.map = undefined;
      if (!area || !stops.length) return;
      const map = createMap(area, { scrollWheelZoom: false });
      const line = L.polyline(plan.line, { color: '#1c1c1e', weight: 5, opacity: 0.9, dashArray: plan.estimated ? '2 10' : undefined, lineCap: 'round' }).addTo(map);
      stops.forEach((s, i) => L.marker([s.latitude, s.longitude], {
        title: `${i + 1}. ${s.name}`,
        icon: L.divIcon({ className: s.visitedPlaceId ? 'stop-pin visited' : 'stop-pin', html: String(i + 1), iconSize: [28, 28] }),
      }).addTo(map));
      if (stops.length === 1) map.setView([stops[0].latitude, stops[0].longitude], 12);
      else map.fitBounds(line.getBounds().pad(0.12), { maxZoom: 14 });
      this.map = map;
    });
    // Road route: asked once the stops settle, only by who plans, only online. The server keeps it.
    effect(() => {
      const t = this.trip();
      clearTimeout(this.routeTimer);
      const stops = t.stops ?? [];
      const key = stops.map((s) => `${s.latitude},${s.longitude}`).join(';');
      if (!t.canPost || stops.length < 2 || t.route || routeBlockedMessage || key === this.failedFor || !navigator.onLine) return;
      this.routeTimer = setTimeout(() => this.computeRoute(t.id, key), 1200);
    });
    inject(DestroyRef).onDestroy(() => { this.map?.remove(); clearTimeout(this.routeTimer); });
  }

  private async computeRoute(id: string, key: string): Promise<void> {
    this.routing.set(true);
    try {
      this.changed.emit(await this.trips.route(id));
      this.routeError.set('');
    } catch (e) {
      const err = e as ApiError;
      this.failedFor = key;
      if (err.status === 503) routeBlockedMessage = err.message;
      this.routeError.set(err.offline ? '' : err.message);
    } finally {
      this.routing.set(false);
    }
  }

  protected startEdit(s: TripStop): void {
    if (this.editingId() === s.id) { this.editingId.set(null); return; }
    this.editName = s.name;
    this.editDay = s.day;
    this.editNote = s.note ?? '';
    this.editingId.set(s.id);
  }

  protected async saveEdit(s: TripStop): Promise<void> {
    await this.run(() => this.trips.updateStop(this.trip().id, s.id, {
      name: this.editName.trim() || s.name, day: this.editDay, note: this.editNote.trim() || null,
    }), 'Parada salva.');
    this.editingId.set(null);
  }

  protected move(index: number, by: number): Promise<void> {
    const ids = (this.trip().stops ?? []).map((s) => s.id);
    const [id] = ids.splice(index, 1);
    ids.splice(index + by, 0, id);
    return this.run(() => this.trips.reorderStops(this.trip().id, ids));
  }

  protected async remove(s: TripStop): Promise<void> {
    await this.run(() => this.trips.removeStop(this.trip().id, s.id), `${s.name} saiu do roteiro.`);
    this.editingId.set(null);
  }

  private async run(call: () => Promise<Trip>, done?: string): Promise<void> {
    this.busy.set(true);
    try {
      this.changed.emit(await call());
      if (done) this.ui.showToast(done, 'ok');
    } catch (e) {
      const err = e as ApiError;
      this.ui.showToast(err.offline ? 'Sem conexão. Mudar o roteiro precisa de internet.' : err.message, 'error');
    } finally {
      this.busy.set(false);
    }
  }

  protected setFuel(key: keyof FuelSettings, event: Event): void {
    const text = (event.target as HTMLInputElement).value;
    this.fuelText.update((t) => ({ ...t, [key]: text }));
    const next = { ...this.fuel(), [key]: parseDecimal(text) };
    this.fuel.set(next);
    try { localStorage.setItem(FUEL_KEY, JSON.stringify(next)); } catch { /* private mode: keep it in memory */ }
  }

  protected km = formatKm;
  protected minutes = formatMinutes;
  protected label = dayLabel;
  protected waze = wazeTo;
  protected appleMaps = appleMapsTo;
  protected google = (s: TripStop) => googleRoute(s);
}

/** Shows a stored number the Brazilian way (6.29 → "6,29"); zero shows as an empty field. */
function decimalText(value: number): string {
  return value ? String(value).replace('.', ',') : '';
}

function readFuel(): FuelSettings {
  try {
    const saved = JSON.parse(localStorage.getItem(FUEL_KEY) ?? 'null') as Partial<FuelSettings> | null;
    if (saved) return { kmPerLiter: Number(saved.kmPerLiter) || 0, pricePerLiter: Number(saved.pricePerLiter) || 0, people: Number(saved.people) || 1 };
  } catch { /* broken value: start again */ }
  return { kmPerLiter: 12, pricePerLiter: 0, people: 1 };
}
