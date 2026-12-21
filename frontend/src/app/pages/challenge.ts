import { ChangeDetectionStrategy, Component, inject, input, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { ApiError } from '../core/api';
import { ChallengesService, progressText, stateText } from '../core/challenges.service';
import { formatDate } from '../core/format';
import { Challenge } from '../core/models';
import { UiService } from '../core/ui.service';
import { Avatar } from '../shared/avatar';
import { Icon } from '../shared/icon';

/** One group challenge. Only its members get here; the server answers 404 to anyone else. */
@Component({
  selector: 'app-challenge',
  imports: [RouterLink, Avatar, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <a class="back" routerLink="/challenges"><app-icon name="BACK" />Desafios</a>
    @if (loading()) {
      <p class="muted" role="status">Carregando…</p>
    } @else if (challenge(); as c) {
      <h1 class="title">{{ c.title }}</h1>
      <p class="muted">{{ date(c.startsOn) }} a {{ date(c.endsOn) }}{{ c.createdBy ? ', criado por ' + (c.createdByMe ? 'você' : c.createdBy) : '' }}</p>
      <div class="box challenge-progress" [class.done]="c.state === 'COMPLETED'">
        <p class="challenge-count"><strong>{{ c.progress }}</strong> de {{ c.target }} {{ c.target === 1 ? 'lugar' : 'lugares' }}</p>
        <span class="meter thick" role="progressbar" aria-valuemin="0" [attr.aria-valuemax]="c.target"
              [attr.aria-valuenow]="c.progress" [attr.aria-label]="progress(c)">
          <span class="meter-fill" [style.width.%]="(c.progress / c.target) * 100"></span>
        </span>
        <p class="muted small">{{ state(c) }}</p>
      </div>
      @if (!c.joined) {
        <p>{{ c.createdBy ?? 'Alguém' }} chamou você. Ao entrar, seus lugares visitados no período contam para o grupo.</p>
        <div class="actions">
          <button type="button" class="button" [disabled]="busy()" (click)="join(c)">Entrar no desafio</button>
          <button type="button" class="button secondary" [disabled]="busy()" (click)="decline(c)">Recusar</button>
        </div>
      }
      <h2>Quem está no grupo</h2>
      <ul class="people">
        @for (m of c.members; track m.username) {
          <li><app-avatar [name]="m.name" [photo]="m.avatarId" /><span>{{ m.name }}</span>
            @if (!m.joined) { <span class="muted small">chamado</span> }</li>
        }
      </ul>
      <p class="muted small">Contam os lugares visitados no período por quem está no grupo. O mesmo tipo de lugar no
        mesmo ponto conta uma vez, mesmo que duas pessoas registrem, e cada viagem conta até 10 lugares.</p>
      @if (c.joined) {
        <button type="button" class="button text-danger" [disabled]="busy()" (click)="leave(c)">Sair do desafio</button>
      }
    } @else {
      <p class="empty-text">Este desafio não existe mais ou você não faz parte dele.</p>
    }`,
})
export class ChallengePage {
  readonly id = input.required<string>();
  private readonly service = inject(ChallengesService);
  private readonly ui = inject(UiService);
  private readonly router = inject(Router);
  protected readonly challenge = signal<Challenge | null>(null);
  protected readonly loading = signal(true);
  protected readonly busy = signal(false);
  protected readonly date = formatDate;
  protected progress = progressText;
  protected state = (c: Challenge) => stateText(c);

  ngOnInit(): void {
    this.service.get(this.id()).then((c) => {
      this.challenge.set(c);
      this.loading.set(false);
    });
  }

  private async act(work: () => Promise<void>): Promise<void> {
    if (!navigator.onLine) {
      this.ui.showToast('Sem conexão. Tente de novo quando houver internet.', 'error');
      return;
    }
    this.busy.set(true);
    try {
      await work();
    } catch (e) {
      this.ui.showToast(e instanceof ApiError ? e.message : 'Não foi possível concluir. Tente de novo.', 'error');
    } finally {
      this.busy.set(false);
    }
  }

  protected join(c: Challenge): Promise<void> {
    return this.act(async () => {
      this.challenge.set(await this.service.join(c.id));
      this.ui.showToast('Você entrou no desafio.', 'ok');
    });
  }

  protected decline(c: Challenge): Promise<void> {
    return this.act(async () => {
      await this.service.decline(c.id);
      this.router.navigateByUrl('/challenges');
    });
  }

  protected async leave(c: Challenge): Promise<void> {
    if (!(await this.ui.confirm('Sair do desafio? O que você já registrou continua contando para o grupo.', 'Sair'))) return;
    return this.act(async () => {
      await this.service.leave(c.id);
      this.ui.showToast('Você saiu do desafio.', 'ok');
      this.router.navigateByUrl('/challenges');
    });
  }
}
