import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, afterRenderEffect, computed, effect, inject, input, signal, untracked, viewChild } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ExploreService, distanceKm } from '../core/explore.service';
import { L, createMap } from '../core/map';
import { Place, Trip, TripStop } from '../core/models';
import {
  AlongPlace, alongRoute, appleMapsTo, buildPlan, formatKm, formatMinutes, googleRoute, minutesAhead, pointAt, project, wazeTo,
} from '../core/route';
import { TripsService } from '../core/trips.service';
import { Icon } from '../shared/icon';

interface Fix { lat: number; lon: number; accuracy: number; }

/** A friend's place is announced this far ahead on the road, if it is at most ALERT_OFF_KM from it. */
const ALERT_AHEAD_KM = 3;
const ALERT_OFF_KM = 2;
/** Closer than this to the next stop counts as arrived. */
const ARRIVED_KM = 0.15;
/** Within this distance of the first stop the trip is starting. */
const START_KM = 1;
/** Farther than this from the line: off the planned route. */
const OFF_ROUTE_KM = 1;
const VOICE_KEY = 'road-voice';
/** Simulation (?simulate=1): this many km per second along the route, to test at home. */
const SIMULATED_KM_PER_TICK = 0.4;

/**
 * Road mode: the map follows the phone, with the next stop, the distance and time left, and a spoken heads-up
 * before friends' places on the way. No turn-by-turn: that is what Waze or Google Maps are for. The position never
 * leaves the phone.
 */
@Component({
  selector: 'app-road',
  imports: [RouterLink, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="road">
      <div class="road-map" #mapArea></div>
      @if (trip(); as t) {
        <header class="road-top">
          <div class="road-bar">
            <a class="road-icon" [routerLink]="['/trip', t.id]" aria-label="Sair do modo estrada"><app-icon name="CLOSE" /></a>
            <span class="road-trip">{{ t.name }}{{ simulate() ? ' · simulação' : '' }}</span>
            <button type="button" class="road-icon" (click)="toggleVoice()" [attr.aria-pressed]="voice()"
                    [attr.aria-label]="voice() ? 'Desligar avisos por voz' : 'Ligar avisos por voz'">
              <app-icon [name]="voice() ? 'SOUND' : 'MUTE'" />
            </button>
          </div>
          @if (next(); as n) {
            <p class="road-label">Próxima parada</p>
            <p class="road-next">{{ n.stop.name }}</p>
            @if (fix()) {
              <p class="road-distance"><strong>{{ distanceText() }}</strong><span>{{ timeText() }}</span></p>
            } @else {
              <p class="road-wait">{{ gpsMessage() }}</p>
            }
            @if (offRoute()) { <p class="road-off">Fora da rota planejada. A distância é em linha reta.</p> }
          } @else {
            <p class="road-label">Roteiro</p>
            <p class="road-next">{{ (t.stops?.length ?? 0) ? 'Você passou por todas as paradas.' : 'Esta viagem ainda não tem paradas.' }}</p>
          }
        </header>

        @if (arrivedAt(); as a) {
          <div class="road-card" role="status">
            <p><strong>Você chegou em {{ a.name }}.</strong></p>
            <div class="actions">
              <a class="button" [routerLink]="['/new']" [queryParams]="{ trip: t.id, stop: a.id }">Cheguei: registrar</a>
              <button type="button" class="button secondary" (click)="skip(a)">Seguir viagem</button>
            </div>
          </div>
        } @else if (alertShown(); as al) {
          <div class="road-card" role="status">
            <p>{{ al.alongKm - progress().alongKm <= 0.1 ? 'Aqui' : 'Em ' + km(al.alongKm - progress().alongKm) }}: <a [routerLink]="['/place', al.place.id]"><strong>{{ al.place.name }}</strong></a></p>
            <p class="muted small">{{ stars(al.place.rating) }}{{ al.place.authorName ? ' · dica de ' + al.place.authorName : '' }}{{ al.place.tipOrder ? ' · peça ' + al.place.tipOrder : '' }}</p>
          </div>
        }

        @if (next(); as n) {
          <footer class="road-bottom">
            <a class="button" [href]="waze(n.stop)" target="_blank" rel="noopener">Waze</a>
            <a class="button secondary" [href]="google(n.stop)" target="_blank" rel="noopener">Google Maps</a>
            @if (apple) { <a class="button secondary" [href]="appleMaps(n.stop)" target="_blank" rel="noopener">Mapas</a> }
            @if (!following()) { <button type="button" class="button secondary" (click)="follow()"><app-icon name="GPS" />Centralizar</button> }
          </footer>
        }

        @if (!started()) {
          <div class="road-start">
            <div class="road-start-box">
              <h1>Modo estrada</h1>
              <p>O mapa segue você até a próxima parada e avisa, por voz, quando um lugar dos seus amigos estiver a {{ alertKm }} km.</p>
              <p class="muted small">A tela fica acesa enquanto este modo estiver aberto. Sua posição não sai do celular. Para as curvas, use o Waze ou o Google Maps.</p>
              <button type="button" class="button wide" (click)="start()">Começar</button>
              <a class="button secondary wide" [routerLink]="['/trip', t.id]">Voltar</a>
              @if ((t.stops?.length ?? 0) > 1) {
                <button type="button" class="link-button" (click)="start(true)">Ver uma simulação do trajeto</button>
              }
            </div>
          </div>
        }
      } @else if (missing()) {
        <div class="road-start"><div class="road-start-box">
          <h1>Viagem não encontrada</h1>
          <a class="button wide" routerLink="/places" [queryParams]="{ view: 'trips' }">Voltar</a>
        </div></div>
      }
    </div>`,
})
export class RoadPage {
  readonly id = input.required<string>();
  /** ?simulate=1 drives along the route by itself (for testing at home). */
  readonly simulateParam = input<string | undefined>(undefined, { alias: 'simulate' });
  private readonly trips = inject(TripsService);
  private readonly explore = inject(ExploreService);
  protected readonly trip = signal<Trip | null>(null);
  protected readonly missing = signal(false);
  protected readonly started = signal(false);
  protected readonly fix = signal<Fix | null>(null);
  protected readonly gpsMessage = signal('Procurando o sinal do GPS…');
  protected readonly voice = signal(readVoice());
  protected readonly following = signal(true);
  protected readonly alert = signal<AlongPlace | null>(null);
  /** The heads-up, while the place is still ahead (or just reached). */
  protected readonly alertShown = computed(() => {
    const a = this.alert();
    return a && a.alongKm - this.progress().alongKm > -0.2 ? a : null;
  });
  private readonly places = signal<Place[]>([]);
  private readonly skipped = signal<Set<string>>(new Set());
  private readonly announced = new Set<string>();
  private readonly simulateTap = signal(false);
  protected readonly simulate = computed(() => this.simulateParam() === '1' || this.simulateTap());
  protected readonly apple = /iPhone|iPad|Macintosh/.test(navigator.userAgent);
  protected readonly alertKm = ALERT_AHEAD_KM;

  protected readonly plan = computed(() => buildPlan(this.trip()?.stops ?? [], this.trip()?.route ?? null));
  private readonly along = computed(() => alongRoute(this.plan(), this.places(), this.trip()?.stops ?? [], ALERT_OFF_KM));

  protected readonly progress = computed(() => {
    const f = this.fix();
    const plan = this.plan();
    if (!f || plan.line.length === 0) return { alongKm: 0, offKm: 0, segment: 0 };
    return project(plan.line, plan.along, [f.lat, f.lon]);
  });

  protected readonly offRoute = computed(() => !!this.fix() && this.plan().line.length > 1 && this.progress().offKm > OFF_ROUTE_KM);

  protected readonly next = computed<{ stop: TripStop; index: number } | null>(() => {
    const stops = this.trip()?.stops ?? [];
    const plan = this.plan();
    const f = this.fix();
    const at = f ? this.progress().alongKm : -1;
    const skipped = this.skipped();
    // The first stop is where the trip leaves from: standing near it means the trip is starting, not arriving.
    const leaving = !!f && stops.length > 1 && distanceKm(f.lat, f.lon, stops[0].latitude, stops[0].longitude) <= START_KM;
    const i = stops.findIndex((s, idx) => !s.visitedPlaceId && !skipped.has(s.id) && !(idx === 0 && leaving)
      && plan.stopsAlong[idx] >= at - 0.3);
    return i < 0 ? null : { stop: stops[i], index: i };
  });

  private readonly remainingKm = computed(() => {
    const n = this.next();
    const f = this.fix();
    if (!n || !f) return 0;
    if (this.offRoute() || this.plan().line.length < 2) return distanceKm(f.lat, f.lon, n.stop.latitude, n.stop.longitude);
    return Math.max(0, this.plan().stopsAlong[n.index] - this.progress().alongKm);
  });

  protected readonly arrivedAt = computed(() => {
    const n = this.next();
    const f = this.fix();
    return n && f && distanceKm(f.lat, f.lon, n.stop.latitude, n.stop.longitude) <= ARRIVED_KM ? n.stop : null;
  });

  protected readonly distanceText = computed(() => formatKm(this.remainingKm()));
  protected readonly timeText = computed(() => {
    const n = this.next();
    if (!n) return '';
    const plan = this.plan();
    const minutes = this.offRoute() || plan.line.length < 2
      ? (this.remainingKm() / 70) * 60
      : minutesAhead(plan, this.progress().alongKm, plan.stopsAlong[n.index]);
    const eta = new Date(Date.now() + minutes * 60_000);
    return `${formatMinutes(minutes)} · chega ${eta.getHours()}:${String(eta.getMinutes()).padStart(2, '0')}`;
  });

  private readonly mapArea = viewChild<ElementRef<HTMLElement>>('mapArea');
  private map?: L.Map;
  private me?: L.CircleMarker;
  private watchId?: number;
  private simTimer?: ReturnType<typeof setInterval>;
  private alertTimer?: ReturnType<typeof setTimeout>;
  private wakeLock: { release(): Promise<void> } | null = null;
  private readonly onVisible = () => { if (document.visibilityState === 'visible' && this.started()) this.keepAwake(); };

  constructor() {
    effect(() => { this.load(this.id()); });
    afterRenderEffect(() => {
      const area = this.mapArea()?.nativeElement;
      const t = this.trip();
      if (!area || !t) return;
      this.map?.remove();
      const plan = this.plan();
      const map = createMap(area, { zoomControl: false });
      if (plan.line.length > 1) {
        L.polyline(plan.line, { color: '#1c1c1e', weight: 7, opacity: 0.85, dashArray: plan.estimated ? '2 12' : undefined, lineCap: 'round' }).addTo(map);
      }
      (t.stops ?? []).forEach((s, i) => L.marker([s.latitude, s.longitude], {
        title: `${i + 1}. ${s.name}`,
        icon: L.divIcon({ className: s.visitedPlaceId ? 'stop-pin visited' : 'stop-pin', html: String(i + 1), iconSize: [28, 28] }),
      }).addTo(map));
      this.along().forEach((a) => L.circleMarker([a.place.latitude, a.place.longitude], { radius: 6, color: '#ffffff', weight: 2, fillColor: '#1c1c1e', fillOpacity: 1 })
        .bindTooltip(a.place.name).addTo(map));
      if (plan.line.length > 1) map.fitBounds(L.latLngBounds(plan.line).pad(0.1));
      else if (plan.line.length === 1) map.setView(plan.line[0], 13);
      map.on('dragstart', () => this.following.set(false));
      this.me = undefined;
      this.map = map;
      untracked(() => this.draw()); // the map is built once; each GPS fix only moves the marker
    });
    effect(() => { this.fix(); this.draw(); });
    // A friend's place coming up on the road: shown and spoken once.
    effect(() => {
      if (!this.fix() || !this.started()) return;
      const at = this.progress().alongKm;
      const next = this.along().find((a) => !this.announced.has(a.place.id) && a.alongKm - at >= 0 && a.alongKm - at <= ALERT_AHEAD_KM);
      if (!next) return;
      this.announced.add(next.place.id);
      this.alert.set(next);
      clearTimeout(this.alertTimer);
      this.alertTimer = setTimeout(() => this.alert.set(null), 20_000);
      const who = next.place.authorName ? `, dica de ${next.place.authorName}` : '';
      this.speak(`Em ${spokenKm(next.alongKm - at)}, ${next.place.name}, nota ${next.place.rating}${who}.`);
    });
    effect(() => {
      const a = this.arrivedAt();
      if (a && this.started()) this.speak(`Você chegou em ${a.name}.`);
    });
    document.addEventListener('visibilitychange', this.onVisible);
    inject(DestroyRef).onDestroy(() => this.stop());
  }

  private async load(id: string): Promise<void> {
    const t = await this.trips.get(id);
    if (!t) { this.missing.set(true); return; }
    this.trip.set(t);
    const [friends, saved] = await Promise.all([this.explore.friendPlaces(), this.explore.saved()]);
    this.places.set([...saved.items, ...friends.items]);
  }

  /** Starts on a tap: the browsers allow the screen lock and the voice only after one. */
  protected start(simulation = false): void {
    if (simulation) this.simulateTap.set(true);
    this.started.set(true);
    this.keepAwake();
    this.speak(''); // unlocks speech on iOS
    if (this.simulate()) { this.startSimulation(); return; }
    if (!('geolocation' in navigator)) { this.gpsMessage.set('Este aparelho não oferece localização.'); return; }
    this.watchId = navigator.geolocation.watchPosition(
      (p) => this.fix.set({ lat: p.coords.latitude, lon: p.coords.longitude, accuracy: p.coords.accuracy }),
      (e) => this.gpsMessage.set(e.code === 1
        ? 'Permissão de localização negada. Libere nas configurações do navegador.'
        : 'Sem sinal do GPS agora. Tentando de novo…'),
      { enableHighAccuracy: true, maximumAge: 5000, timeout: 20000 });
  }

  private startSimulation(): void {
    let km = 0;
    const total = this.plan().along.at(-1) ?? 0;
    const tick = () => {
      if (this.arrivedAt()) return; // waits at the stop until "Seguir viagem"
      const n = this.next();
      const stopKm = n ? this.plan().stopsAlong[n.index] : total;
      // Lands exactly on the next stop instead of jumping over it.
      km = km < stopKm && km + SIMULATED_KM_PER_TICK >= stopKm ? stopKm : Math.min(total, km + SIMULATED_KM_PER_TICK);
      const [lat, lon] = pointAt(this.plan(), km);
      this.fix.set({ lat, lon, accuracy: 10 });
    };
    tick();
    this.simTimer = setInterval(tick, 1000);
  }

  protected follow(): void {
    this.following.set(true);
    this.draw();
  }

  protected skip(stop: TripStop): void {
    this.skipped.update((s) => new Set(s).add(stop.id));
  }

  protected toggleVoice(): void {
    const on = !this.voice();
    this.voice.set(on);
    try { localStorage.setItem(VOICE_KEY, on ? '1' : '0'); } catch { /* private mode */ }
    if (!on && 'speechSynthesis' in window) speechSynthesis.cancel();
  }

  private draw(): void {
    const f = this.fix();
    if (!this.map || !f) return;
    if (!this.me) {
      this.me = L.circleMarker([f.lat, f.lon], { radius: 9, color: '#ffffff', weight: 3, fillColor: '#000000', fillOpacity: 1 }).addTo(this.map);
    } else {
      this.me.setLatLng([f.lat, f.lon]);
    }
    if (this.following()) this.map.setView([f.lat, f.lon], Math.max(this.map.getZoom(), 13), { animate: false });
  }

  private speak(text: string): void {
    if (!this.voice() || !('speechSynthesis' in window)) return;
    const u = new SpeechSynthesisUtterance(text);
    u.lang = 'pt-BR';
    speechSynthesis.speak(u);
  }

  private async keepAwake(): Promise<void> {
    const nav = navigator as Navigator & { wakeLock?: { request(type: 'screen'): Promise<{ release(): Promise<void> }> } };
    try { this.wakeLock = (await nav.wakeLock?.request('screen')) ?? null; } catch { /* not allowed now: the screen may dim */ }
  }

  private stop(): void {
    if (this.watchId !== undefined) navigator.geolocation.clearWatch(this.watchId);
    clearInterval(this.simTimer);
    clearTimeout(this.alertTimer);
    this.wakeLock?.release().catch(() => undefined);
    document.removeEventListener('visibilitychange', this.onVisible);
    if ('speechSynthesis' in window) speechSynthesis.cancel();
    this.map?.remove();
  }

  protected km = formatKm;
  protected stars = (n: number) => '★'.repeat(n) + '☆'.repeat(5 - n);
  protected waze = wazeTo;
  protected appleMaps = appleMapsTo;
  protected google = (s: TripStop) => googleRoute(s);
}

function readVoice(): boolean {
  try { return localStorage.getItem(VOICE_KEY) !== '0'; } catch { return true; }
}

/** "3 quilômetros", "800 metros": what the voice says. */
export function spokenKm(km: number): string {
  if (km < 1) return `${Math.max(100, Math.round(km * 10) * 100)} metros`;
  const n = Math.round(km);
  return n === 1 ? '1 quilômetro' : `${n} quilômetros`;
}
