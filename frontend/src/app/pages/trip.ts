import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, afterRenderEffect, effect, inject, input, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { ApiError } from '../core/api';
import { plural } from '../core/format';
import { L, createMap } from '../core/map';
import { Trip, TripMember } from '../core/models';
import { TripsService } from '../core/trips.service';
import { UiService } from '../core/ui.service';
import { Avatar } from '../shared/avatar';
import { Icon } from '../shared/icon';
import { PlaceRow } from '../shared/place-row';
import { tripDates } from '../shared/trip-list';
import { TripPlanner } from '../shared/trip-planner';

/**
 * A trip: its plan (stops, route, "No caminho") and the places registered in it, in visit order. Mine or an
 * accepted friend's.
 */
@Component({
  selector: 'app-trip',
  imports: [FormsModule, RouterLink, Avatar, Icon, PlaceRow, TripPlanner],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (trip(); as t) {
      <a class="back" [routerLink]="t.canPost ? '/places' : '/feed'" [queryParams]="t.canPost ? { view: 'trips' } : {}"><app-icon name="BACK" />Voltar</a>
      @if (editing()) {
        <form class="box form" (ngSubmit)="save(t)">
          <h2>Editar viagem</h2>
          <div class="field"><label for="trip-name">Nome</label><input id="trip-name" name="name" required maxlength="80" [(ngModel)]="name" /></div>
          <div class="two-fields">
            <div class="field"><label for="trip-start">Ida</label><input id="trip-start" name="startedOn" type="date" required [(ngModel)]="startedOn" /></div>
            <div class="field"><label for="trip-end">Volta</label><input id="trip-end" name="endedOn" type="date" [min]="startedOn" [(ngModel)]="endedOn" /></div>
          </div>
          <div class="actions">
            <button type="submit" class="button" [disabled]="busy()">Salvar viagem</button>
            <button type="button" class="button secondary" (click)="editing.set(false)">Cancelar</button>
          </div>
        </form>
      } @else {
        <h1 class="title">{{ t.name }}</h1>
        <p class="muted">{{ dates(t) }} · {{ count(t) }}{{ t.mine ? '' : ' · de ' + t.authorName }}</p>
      }
      @if (!editing()) { <app-trip-planner [trip]="t" (changed)="trip.set($event)" /> }
      <section class="trip-places" aria-labelledby="places-title">
        <h2 id="places-title">Lugares registrados</h2>
        @if (t.canPost && !editing()) {
          <a class="button wide" routerLink="/new" [queryParams]="{ trip: t.id }"><app-icon name="PLUS" />Registrar lugar nesta viagem</a>
        }
        @if (t.places?.length) {
          @if (!t.stops?.length) { <div class="map large-ish" #mapArea></div> }
          <ol class="place-list trip-stops">
            @for (p of t.places; track p.id) { <li><app-place-row [place]="p" /></li> }
          </ol>
        } @else {
          <p class="muted small">Nenhum lugar registrado ainda. Na estrada, toque em "Cheguei" numa parada ou registre um lugar e escolha esta viagem.</p>
        }
      </section>
      @if (t.members?.length) {
        <section class="box trip-people" aria-labelledby="people-title">
          <h2 id="people-title">Quem está na viagem</h2>
          <ul class="people">
            @for (m of t.members; track m.userId) {
              <li>
                <app-avatar [name]="m.name" [photo]="m.avatarId" />
                <span class="person">{{ m.me ? 'Você' : m.name }}@if (m.owner) { <span class="muted small"> · criou a viagem</span> }</span>
                @if (!m.owner && t.mine) {
                  <button type="button" class="button small secondary" (click)="removeMember(t, m)">Tirar</button>
                } @else if (!m.owner && m.me) {
                  <button type="button" class="button small secondary" (click)="removeMember(t, m)">Sair</button>
                }
              </li>
            }
          </ul>
          @if (t.mine) {
            <form class="form add-member" (ngSubmit)="addMember(t)">
              <div class="field">
                <label for="member-login">Chamar um amigo</label>
                <input id="member-login" name="login" autocomplete="off" autocapitalize="none" spellcheck="false"
                       required maxlength="254" placeholder="nome de usuário ou e-mail" [(ngModel)]="memberLogin" />
                <small>Só amigos aprovados. Quem entra pode registrar os próprios lugares nesta viagem.</small>
              </div>
              <button type="submit" class="button" [disabled]="busy() || !memberLogin.trim()">Adicionar</button>
            </form>
          } @else {
            <p class="muted small">Cada lugar aparece para os amigos de quem registrou.</p>
          }
        </section>
      }
      @if (t.mine && !editing()) {
        <p class="muted small">Seus amigos aprovados e os amigos de quem está na viagem também a veem.</p>
        <div class="actions">
          <button type="button" class="button secondary" (click)="edit(t)">Editar</button>
          <button type="button" class="button text-danger" (click)="remove(t)">Excluir viagem</button>
        </div>
      }
    } @else if (notFound()) {
      <h1 class="title">Viagem não encontrada</h1>
      <a routerLink="/places">Voltar</a>
    }`,
})
export class TripPage {
  readonly id = input.required<string>();
  private readonly service = inject(TripsService);
  private readonly ui = inject(UiService);
  private readonly router = inject(Router);
  protected readonly trip = signal<Trip | null>(null);
  protected readonly notFound = signal(false);
  protected readonly editing = signal(false);
  protected readonly busy = signal(false);
  protected name = '';
  protected startedOn = '';
  protected endedOn = '';
  protected memberLogin = '';
  private readonly mapArea = viewChild<ElementRef<HTMLElement>>('mapArea');
  private map?: L.Map;

  constructor() {
    effect(() => { this.load(this.id()); });
    afterRenderEffect(() => {
      const area = this.mapArea()?.nativeElement;
      const places = this.trip()?.places ?? [];
      this.map?.remove();
      this.map = undefined;
      if (!area || !places.length) return;
      const map = createMap(area, { scrollWheelZoom: false });
      const points = places.map((p) => L.latLng(p.latitude, p.longitude));
      // Straight lines in visit order: the trip's shape, not a driving route.
      L.polyline(points, { color: '#1c1c1e', weight: 4, opacity: 0.85 }).addTo(map);
      places.forEach((p, i) => L.marker([p.latitude, p.longitude], { title: `${i + 1}. ${p.name}` }).addTo(map));
      map.fitBounds(L.latLngBounds(points).pad(0.2), { maxZoom: 14 });
      this.map = map;
    });
    inject(DestroyRef).onDestroy(() => this.map?.remove());
  }

  private async load(id: string): Promise<void> {
    const t = await this.service.get(id);
    if (!t) { this.notFound.set(true); return; }
    this.trip.set(t);
  }

  protected edit(t: Trip): void {
    this.name = t.name;
    this.startedOn = t.startedOn;
    this.endedOn = t.endedOn ?? '';
    this.editing.set(true);
  }

  protected async save(t: Trip): Promise<void> {
    this.busy.set(true);
    try {
      await this.service.update(t.id, { name: this.name.trim(), startedOn: this.startedOn, endedOn: this.endedOn || null });
      this.editing.set(false);
      this.ui.showToast('Viagem salva.', 'ok');
      await this.load(t.id);
    } catch (e) {
      const err = e as ApiError;
      this.ui.showToast(err.offline ? 'Sem conexão. Tente quando estiver online.' : err.message, 'error');
    } finally {
      this.busy.set(false);
    }
  }

  protected async remove(t: Trip): Promise<void> {
    if (!(await this.ui.confirm(`Excluir a viagem "${t.name}"? Os lugares continuam registrados, só deixam de fazer parte dela.`, 'Excluir viagem'))) return;
    try {
      await this.service.remove(t.id);
      this.ui.showToast('Viagem excluída.', 'ok');
      this.router.navigate(['/places'], { queryParams: { view: 'trips' } });
    } catch (e) {
      const err = e as ApiError;
      this.ui.showToast(err.offline ? 'Sem conexão. Tente quando estiver online.' : err.message, 'error');
    }
  }

  protected async addMember(t: Trip): Promise<void> {
    this.busy.set(true);
    try {
      const before = t.members?.length ?? 0;
      const updated = await this.service.addMember(t.id, this.memberLogin.trim());
      this.trip.set(updated);
      this.memberLogin = '';
      const added = updated.members?.at(-1);
      this.ui.showToast((updated.members?.length ?? 0) > before && added ? `${added.name} entrou na viagem.` : 'Essa pessoa já está na viagem.', 'ok');
    } catch (e) {
      this.fail(e);
    } finally {
      this.busy.set(false);
    }
  }

  protected async removeMember(t: Trip, m: TripMember): Promise<void> {
    const text = m.me
      ? `Sair da viagem "${t.name}"? Os lugares que você registrou nela continuam seus, só deixam de fazer parte da viagem.`
      : `Tirar ${m.name} da viagem? Os lugares dessa pessoa continuam registrados, só deixam de fazer parte da viagem.`;
    if (!(await this.ui.confirm(text, m.me ? 'Sair da viagem' : 'Tirar da viagem'))) return;
    try {
      await this.service.removeMember(t.id, m.userId);
      if (m.me) {
        this.ui.showToast('Você saiu da viagem.', 'ok');
        this.router.navigate(['/places'], { queryParams: { view: 'trips' } });
      } else {
        this.ui.showToast(`${m.name} saiu da viagem.`, 'ok');
        await this.load(t.id);
      }
    } catch (e) {
      this.fail(e);
    }
  }

  private fail(e: unknown): void {
    const err = e as ApiError;
    this.ui.showToast(err.offline ? 'Sem conexão. Tente quando estiver online.' : err.message, 'error');
  }

  protected dates = tripDates;
  protected count = (t: Trip) => plural(t.placeCount, 'lugar', 'lugares');
}
