import { ChangeDetectionStrategy, Component, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { ApiError } from '../core/api';
import { localToday } from '../core/format';
import { Place, Trip } from '../core/models';
import { tripPhase } from '../core/route';
import { TripsService } from '../core/trips.service';
import { UiService } from '../core/ui.service';
import { Icon } from './icon';

/** "Adicionar à viagem" on a place: puts it as a stop at the end of a trip I plan (not one already over). */
@Component({
  selector: 'app-add-to-trip',
  imports: [FormsModule, RouterLink, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (!open()) {
      <button type="button" class="button secondary" (click)="show()"><app-icon name="ROUTE" />Adicionar à viagem</button>
    } @else {
      <form class="box form add-to-trip" (ngSubmit)="add()">
        @if (!loaded()) {
          <p class="muted small">Carregando suas viagens…</p>
        } @else if (trips().length) {
          <div class="field"><label for="add-trip">Viagem</label>
            <select id="add-trip" name="trip" [(ngModel)]="tripId">
              @for (t of trips(); track t.id) { <option [ngValue]="t.id">{{ t.name }}</option> }
            </select>
            <small>Entra como a última parada. Na viagem, dá para mudar a ordem e o dia.</small>
          </div>
          <div class="actions">
            <button type="submit" class="button" [disabled]="busy() || !tripId">Adicionar</button>
            <button type="button" class="button secondary" (click)="open.set(false)">Cancelar</button>
          </div>
        } @else {
          <p class="muted small">Nenhuma viagem por vir. <a routerLink="/places" [queryParams]="{ view: 'trips' }">Criar uma viagem</a></p>
        }
      </form>
    }`,
})
export class AddToTrip {
  readonly place = input.required<Place>();
  private readonly service = inject(TripsService);
  private readonly ui = inject(UiService);
  protected readonly open = signal(false);
  protected readonly loaded = signal(false);
  protected readonly busy = signal(false);
  protected readonly trips = signal<Trip[]>([]);
  protected tripId: string | null = null;

  protected async show(): Promise<void> {
    this.open.set(true);
    const today = localToday();
    const list = (await this.service.mine()).items.filter((t) => t.canPost !== false && tripPhase(t, today) !== 'done');
    this.trips.set(list);
    this.tripId = list[list.length - 1]?.id ?? null; // the closest upcoming trip (the list is newest first)
    this.loaded.set(true);
  }

  protected async add(): Promise<void> {
    const t = this.trips().find((x) => x.id === this.tripId);
    if (!t) return;
    this.busy.set(true);
    const p = this.place();
    try {
      await this.service.addStop(t.id, { name: p.name, latitude: p.latitude, longitude: p.longitude, sourcePlaceId: p.id });
      this.ui.showToast(`Adicionado ao roteiro de ${t.name}.`, 'ok');
      this.open.set(false);
    } catch (e) {
      const err = e as ApiError;
      this.ui.showToast(err.offline ? 'Sem conexão. Mudar o roteiro precisa de internet.' : err.message, 'error');
    } finally {
      this.busy.set(false);
    }
  }
}
