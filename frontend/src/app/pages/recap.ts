import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { drawCard } from '../core/card-canvas';
import { Recap } from '../core/models';
import { RecapCard, loadRecap, plural, recapCards, recapYear, shareImage } from '../core/recap';
import { UiService } from '../core/ui.service';
import { Icon } from '../shared/icon';

/** "Seu 2026 na estrada": the user's own year, in cards they can share as images if they want to. */
@Component({
  selector: 'app-recap',
  imports: [RouterLink, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <a class="back" routerLink="/account"><app-icon name="BACK" />Conta</a>
    @if (state() === 'loading') {
      <p class="muted" role="status">Carregando…</p>
    } @else if (recap(); as r) {
      @if (offline()) { <p class="muted small" role="status">Sem internet: mostrando a última cópia salva.</p> }
      @if (r.ready) {
        <h1 class="title">Seu {{ r.year }} na estrada</h1>
        <p class="muted">Só você vê. Para mostrar a alguém, compartilhe um cartão como imagem.</p>
        @for (card of cards(); track card.key) {
          <article class="recap-card" [class.recap-card-cover]="card.key === 'year'">
            @if (card.key !== 'year') { <h2>{{ card.heading }}</h2> }
            @if (card.photo) { <img class="recap-photo" [src]="card.photo" alt="" (error)="card.photo = null" /> }
            @if (card.stats) {
              <dl class="recap-stats">
                @for (s of card.stats; track s.label) { <div><dt>{{ s.label }}</dt><dd>{{ s.value }}</dd></div> }
              </dl>
            }
            @if (card.lines) {
              <ul class="recap-lines" [class.lead]="card.key === 'best' || card.key === 'company'">@for (l of card.lines; track $index) { <li>{{ l }}</li> }</ul>
            }
            <button type="button" class="button secondary small" [disabled]="busy() === card.key" (click)="share(card)">
              {{ busy() === card.key ? 'Criando imagem…' : 'Compartilhar imagem' }}
            </button>
          </article>
        }
        <p class="muted small">Contamos lugares pela data da visita. Distância não aparece: o app não mede o caminho.</p>
      } @else {
        <h1 class="title">Seu {{ r.year }} na estrada</h1>
        <div class="box empty-recap">
          <p>Sua retrospectiva aparece a partir de {{ r.minPlaces }} lugares visitados em {{ r.year }}.
            {{ missing(r) }}</p>
          <a class="button" routerLink="/new">Registrar um lugar</a>
        </div>
      }
    } @else {
      <h1 class="title">Seu {{ year }} na estrada</h1>
      <p class="muted" role="status">Sua retrospectiva aparece quando houver internet.</p>
    }`,
})
export class RecapPage {
  private readonly ui = inject(UiService);
  protected readonly year = recapYear();
  protected readonly state = signal<'loading' | 'done'>('loading');
  protected readonly recap = signal<Recap | null>(null);
  protected readonly cards = signal<RecapCard[]>([]);
  protected readonly offline = signal(false);
  protected readonly busy = signal<string | null>(null);

  constructor() {
    loadRecap(this.year).then((res) => {
      this.recap.set(res?.recap ?? null);
      this.offline.set(res?.offline ?? false);
      this.cards.set(res ? recapCards(res.recap) : []);
      this.state.set('done');
    });
  }

  protected missing(r: Recap): string {
    const left = r.minPlaces - r.places;
    return left === 1 ? 'Falta 1 lugar.' : `Faltam ${plural(left, 'lugar', 'lugares')}.`;
  }

  protected async share(card: RecapCard): Promise<void> {
    this.busy.set(card.key);
    try {
      const blob = await drawCard(card, location.host);
      const result = await shareImage(blob, `travel-vibe-${this.year}-${card.key}.png`, card.heading);
      if (result === 'downloaded') this.ui.showToast('Imagem salva no aparelho.', 'ok');
    } catch {
      this.ui.showToast('Não foi possível criar a imagem. Tente de novo.', 'error');
    } finally {
      this.busy.set(null);
    }
  }
}
