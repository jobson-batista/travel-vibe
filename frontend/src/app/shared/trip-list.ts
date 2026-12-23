import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { ApiError } from '../core/api';
import { formatDate, localToday, plural } from '../core/format';
import { Trip } from '../core/models';
import { tripPhase } from '../core/route';
import { TripsService } from '../core/trips.service';
import { UiService } from '../core/ui.service';

/** "Viagens" tab of my places: list of my trips and a short form to create one. */
@Component({
  selector: 'app-trip-list',
  imports: [FormsModule, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (creating()) {
      <form class="box form" (ngSubmit)="create()">
        <h2>Nova viagem</h2>
        <div class="field"><label for="trip-name">Nome</label>
          <input id="trip-name" name="name" required maxlength="80" placeholder="Ex.: Serra Gaúcha, jan/2027" [(ngModel)]="name" /></div>
        <div class="two-fields">
          <div class="field"><label for="trip-start">Ida</label><input id="trip-start" name="startedOn" type="date" required [(ngModel)]="startedOn" /></div>
          <div class="field"><label for="trip-end">Volta (opcional)</label><input id="trip-end" name="endedOn" type="date" [min]="startedOn" [(ngModel)]="endedOn" /></div>
        </div>
        @if (error()) { <p class="error" role="alert">{{ error() }}</p> }
        <div class="actions">
          <button type="submit" class="button" [disabled]="busy()">Criar viagem</button>
          <button type="button" class="button secondary" (click)="creating.set(false)">Cancelar</button>
        </div>
      </form>
    } @else {
      <button type="button" class="button wide secondary" (click)="creating.set(true)">Nova viagem</button>
    }

    @if (!loaded()) {
      <p class="muted" role="status">Carregando viagens…</p>
    } @else if (!trips().length) {
      <p class="empty">Nenhuma viagem ainda. Crie uma para planejar o roteiro antes de sair ou para juntar os lugares de uma viagem que já aconteceu. Dá para chamar amigos para planejar e registrar junto.</p>
    } @else {
      @if (stale()) { <p class="notice" role="status">Sem conexão: mostrando a última cópia salva.</p> }
      <ul class="trip-list">
        @for (t of trips(); track t.id) {
          <li><a class="trip-row" [routerLink]="['/trip', t.id]">
            <strong>{{ t.name }}</strong>
            <span class="muted small">{{ phase(t) }}{{ dates(t) }} · {{ count(t) }}{{ t.mine ? '' : ' · de ' + t.authorName }}</span>
          </a></li>
        }
      </ul>
    }`,
})
export class TripList {
  private readonly service = inject(TripsService);
  private readonly ui = inject(UiService);
  private readonly router = inject(Router);
  protected readonly trips = signal<Trip[]>([]);
  protected readonly loaded = signal(false);
  protected readonly stale = signal(false);
  protected readonly creating = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected name = '';
  protected startedOn = localToday();
  protected endedOn = '';

  constructor() {
    this.load();
  }

  private async load(): Promise<void> {
    const r = await this.service.mine();
    this.trips.set(r.items);
    this.stale.set(r.stale);
    this.loaded.set(true);
  }

  protected async create(): Promise<void> {
    if (!this.name.trim() || !this.startedOn) { this.error.set('Falta informar o nome e a data de ida.'); return; }
    this.busy.set(true);
    this.error.set('');
    try {
      const trip = await this.service.create({ name: this.name.trim(), startedOn: this.startedOn, endedOn: this.endedOn || null });
      this.ui.showToast('Viagem criada.', 'ok');
      this.name = '';
      this.endedOn = '';
      this.creating.set(false);
      this.router.navigate(['/trip', trip.id]); // straight to the plan
    } catch (e) {
      const err = e as ApiError;
      this.error.set(err.offline ? 'Sem conexão. Criar viagem precisa de internet.' : err.message);
    } finally {
      this.busy.set(false);
    }
  }

  protected dates = tripDates;
  protected phase = (t: Trip) => ({ planned: 'Planejada · ', active: 'Na estrada · ', done: '' })[tripPhase(t, localToday())];
  protected count = (t: Trip) => plural(t.placeCount, 'lugar', 'lugares');
}

export function tripDates(t: Trip): string {
  return t.endedOn && t.endedOn !== t.startedOn ? `${formatDate(t.startedOn)} a ${formatDate(t.endedOn)}` : formatDate(t.startedOn);
}
