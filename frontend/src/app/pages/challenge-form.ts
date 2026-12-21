import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { api, ApiError } from '../core/api';
import { ChallengesService } from '../core/challenges.service';
import { FriendEntry, Friendships, Trip } from '../core/models';
import { TripsService } from '../core/trips.service';
import { UiService } from '../core/ui.service';
import { Icon } from '../shared/icon';

const iso = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;

/** New group challenge: a name, a goal, a period and who to call (friends or everyone on a trip). */
@Component({
  selector: 'app-challenge-form',
  imports: [FormsModule, RouterLink, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <a class="back" routerLink="/challenges"><app-icon name="BACK" />Desafios</a>
    <h1 class="title">Criar desafio</h1>
    @if (!online) {
      <p class="notice" role="status">Criar um desafio precisa de internet.</p>
    }
    <form class="box form" (ngSubmit)="save()">
      <div class="field"><label for="c-title">Nome</label>
        <input id="c-title" name="title" required maxlength="80" [(ngModel)]="title" placeholder="Ex.: Janeiro na estrada" /></div>
      <div class="field"><label for="c-target">Meta de lugares do grupo</label>
        <input id="c-target" name="target" type="number" inputmode="numeric" min="2" max="500" required [(ngModel)]="target" /></div>
      <div class="two-fields">
        <div class="field"><label for="c-start">Início</label><input id="c-start" name="startsOn" type="date" required [(ngModel)]="startsOn" /></div>
        <div class="field"><label for="c-end">Fim</label><input id="c-end" name="endsOn" type="date" required [min]="startsOn" [(ngModel)]="endsOn" /></div>
      </div>
      @if (trips().length) {
        <div class="field"><label for="c-trip">Chamar todo mundo de uma viagem</label>
          <select id="c-trip" name="tripId" [(ngModel)]="tripId">
            <option [ngValue]="null">Nenhuma</option>
            @for (t of trips(); track t.id) { <option [ngValue]="t.id">{{ t.name }}</option> }
          </select></div>
      }
      <div class="field" role="group" aria-labelledby="c-friends">
        <span class="label" id="c-friends">Chamar amigos</span>
        @if (friends().length) {
          <div class="choice">
            @for (f of friends(); track f.userId) {
              <label class="choice-option"><input type="checkbox" class="sr-only" [checked]="chosen().has(f.userId)"
                (change)="toggle(f)" />{{ f.name }}</label>
            }
          </div>
        } @else {
          <p class="muted small">Você ainda não tem amigos aprovados.</p>
        }
      </div>
      <p class="muted small">Quem você chamar recebe um convite e decide se entra. Contam os lugares visitados no período por
        quem entrar.</p>
      <button type="submit" class="button wide" [disabled]="busy() || !online">Criar desafio</button>
    </form>`,
})
export class ChallengeFormPage {
  private readonly service = inject(ChallengesService);
  private readonly ui = inject(UiService);
  private readonly router = inject(Router);
  protected readonly online = navigator.onLine;
  protected readonly friends = signal<FriendEntry[]>([]);
  protected readonly trips = signal<Trip[]>([]);
  protected readonly chosen = signal(new Set<string>());
  protected readonly busy = signal(false);
  protected title = '';
  protected target = 20;
  protected startsOn = iso(new Date());
  protected endsOn = iso(new Date(new Date().getFullYear(), new Date().getMonth() + 1, 0));
  protected tripId: string | null = null;

  constructor() {
    if (this.online) {
      api.get<Friendships>('/api/friendships').then((f) => this.friends.set(f.friends)).catch(() => {});
      inject(TripsService).mine().then((r) => this.trips.set(r.items.filter((t) => t.canPost))).catch(() => {});
    }
  }

  protected toggle(f: FriendEntry): void {
    this.chosen.update((s) => {
      const next = new Set(s);
      if (!next.delete(f.userId)) next.add(f.userId);
      return next;
    });
  }

  protected async save(): Promise<void> {
    if (!this.chosen().size && !this.tripId) {
      this.ui.showToast('Chame pelo menos uma pessoa: o desafio é do grupo.', 'error');
      return;
    }
    this.busy.set(true);
    try {
      const c = await this.service.create({ title: this.title.trim(), target: Number(this.target), startsOn: this.startsOn,
        endsOn: this.endsOn, people: [...this.chosen()], tripId: this.tripId });
      this.ui.showToast('Desafio criado. Os convites foram enviados.', 'ok');
      this.router.navigate(['/challenges', c.id], { replaceUrl: true });
    } catch (e) {
      this.ui.showToast(e instanceof ApiError ? e.message : 'Não foi possível criar. Tente de novo.', 'error');
    } finally {
      this.busy.set(false);
    }
  }
}
