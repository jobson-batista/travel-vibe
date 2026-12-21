import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ChallengesService } from '../core/challenges.service';
import { Challenge } from '../core/models';
import { ChallengeCard } from '../shared/challenge-card';
import { Icon } from '../shared/icon';

/** All the user's group challenges: invitations, running and past. */
@Component({
  selector: 'app-challenges',
  imports: [RouterLink, ChallengeCard, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <a class="back" routerLink="/feed"><app-icon name="BACK" />Amigos</a>
    <h1 class="title">Desafios do grupo</h1>
    <p class="muted">Uma meta para o grupo, uma barra para todos. Ninguém compete com ninguém.</p>
    <a class="button wide" routerLink="/challenges/new"><app-icon name="PLUS" />Criar desafio</a>
    @if (stale()) { <p class="notice" role="status">Sem conexão: mostrando a última cópia salva.</p> }
    @if (loading()) {
      <p class="muted" role="status">Carregando…</p>
    } @else if (!items().length) {
      <p class="empty-text">Nenhum desafio ainda. Crie um e chame amigos ou o pessoal de uma viagem.</p>
    } @else {
      @if (current().length) {
        <h2>Em andamento</h2>
        <div class="challenge-list">@for (c of current(); track c.id) { <app-challenge-card [challenge]="c" /> }</div>
      }
      @if (past().length) {
        <h2>Encerrados</h2>
        <div class="challenge-list">@for (c of past(); track c.id) { <app-challenge-card [challenge]="c" /> }</div>
      }
    }`,
})
export class ChallengesPage {
  protected readonly items = signal<Challenge[]>([]);
  protected readonly loading = signal(true);
  protected readonly stale = signal(false);
  protected readonly current = computed(() => this.items().filter((c) => c.state === 'ACTIVE' || c.state === 'UPCOMING'));
  protected readonly past = computed(() => this.items().filter((c) => c.state === 'ENDED' || c.state === 'COMPLETED'));

  constructor() {
    inject(ChallengesService).list().then((r) => {
      this.items.set(r.items);
      this.stale.set(r.stale);
      this.loading.set(false);
    });
  }
}
