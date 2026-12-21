import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ChallengesService } from '../core/challenges.service';
import { Challenge } from '../core/models';
import { ChallengeCard } from './challenge-card';
import { Icon } from './icon';

/** On the friends screen: invitations and the group goals still running, and the way to all of them. */
@Component({
  selector: 'app-challenges-summary',
  imports: [RouterLink, ChallengeCard, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="challenges-summary" aria-labelledby="challenges-title">
      <a class="help-link" routerLink="/challenges">
        <app-icon name="FRIENDS" /><span id="challenges-title">Desafios do grupo</span><app-icon name="BACK" class="chevron" />
      </a>
      @for (c of open(); track c.id) { <app-challenge-card [challenge]="c" /> }
    </section>`,
})
export class ChallengesSummary {
  private readonly items = signal<Challenge[]>([]);
  protected readonly open = computed(() =>
    this.items().filter((c) => !c.joined || c.state === 'ACTIVE' || c.state === 'UPCOMING').slice(0, 3));

  constructor() {
    inject(ChallengesService).list().then((r) => this.items.set(r.items));
  }
}
