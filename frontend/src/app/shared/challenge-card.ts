import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { progressText, stateText } from '../core/challenges.service';
import { Challenge } from '../core/models';

/** One challenge in a list: the group's bar, never anyone's own count. */
@Component({
  selector: 'app-challenge-card',
  imports: [RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @let c = challenge();
    <a class="challenge-card" [routerLink]="['/challenges', c.id]" [class.done]="c.state === 'COMPLETED'">
      <span class="challenge-top">
        <strong>{{ c.title }}</strong>
        @if (!c.joined) { <span class="achievement-new">Convite</span> }
      </span>
      <span class="meter" role="progressbar" aria-valuemin="0" [attr.aria-valuemax]="c.target" [attr.aria-valuenow]="c.progress"
            [attr.aria-label]="c.title + ': ' + progress(c)">
        <span class="meter-fill" [style.width.%]="(c.progress / c.target) * 100"></span>
      </span>
      <span class="muted small">{{ progress(c) }}. {{ state(c) }}</span>
    </a>`,
})
export class ChallengeCard {
  readonly challenge = input.required<Challenge>();
  protected progress = progressText;
  protected state = (c: Challenge) => stateText(c);
}
