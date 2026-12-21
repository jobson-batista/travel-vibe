import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AchievementsService } from '../core/achievements.service';
import { recapYear } from '../core/recap';
import { Icon } from './icon';

/** Block in Account: the collection in numbers, the next milestone and the way to all achievements. */
@Component({
  selector: 'app-progress-summary',
  imports: [RouterLink, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <a class="box progress-summary" routerLink="/account/achievements">
      <span class="progress-head"><h2>Conquistas</h2><app-icon name="BACK" class="chevron" /></span>
      @if (achievements.progress(); as p) {
        <dl class="tally">
          <div><dt>lugares</dt><dd>{{ p.collection.places }}</dd></div>
          <div><dt>cidades</dt><dd>{{ p.collection.cities }}</dd></div>
          <div><dt>tipos</dt><dd>{{ p.collection.types }}<small>/{{ p.collection.typesTotal }}</small></dd></div>
        </dl>
        @if (achievements.next()[0]; as n) {
          <p class="muted small">Próxima: <strong>{{ n.title }}</strong>. {{ n.remaining }}.</p>
        } @else {
          <p class="muted small">Você tem todas as conquistas.</p>
        }
      } @else {
        <p class="muted small">Suas conquistas aparecem quando houver internet.</p>
      }
    </a>
    <a class="box help-link recap-link" routerLink="/account/recap">
      <app-icon name="ROUTE" /><span>Seu {{ year }} na estrada</span><app-icon name="BACK" class="chevron" />
    </a>`,
})
export class ProgressSummary {
  protected readonly achievements = inject(AchievementsService);
  protected readonly year = recapYear();
}
