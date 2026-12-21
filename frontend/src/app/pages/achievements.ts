import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AchievementsService } from '../core/achievements.service';
import { formatDate } from '../core/format';
import { AchievementView } from '../core/models';
import { recapYear } from '../core/recap';
import { Icon } from '../shared/icon';

/** Every achievement: unlocked ones with the date, locked ones with how far along they are. Only the owner sees it. */
@Component({
  selector: 'app-achievements',
  imports: [RouterLink, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <a class="back" routerLink="/account"><app-icon name="BACK" />Conta</a>
    <h1 class="title">Conquistas</h1>
    @if (achievements.progress(); as p) {
      <p class="muted">{{ achievements.unlockedCount() }} de {{ p.achievements.length }} conquistadas. Só você vê.</p>
      <a class="box help-link recap-link" routerLink="/account/recap">
        <app-icon name="ROUTE" /><span>Seu {{ year }} na estrada</span><app-icon name="BACK" class="chevron" />
      </a>
      <dl class="tally box">
        <div><dt>lugares</dt><dd>{{ p.collection.places }}</dd></div>
        <div><dt>cidades</dt><dd>{{ p.collection.cities }}</dd></div>
        <div><dt>tipos</dt><dd>{{ p.collection.types }}<small>/{{ p.collection.typesTotal }}</small></dd></div>
        <div><dt>viagens</dt><dd>{{ p.collection.trips }}</dd></div>
        <div><dt>fotos</dt><dd>{{ p.collection.photos }}</dd></div>
      </dl>
      <ul class="achievement-list">
        @for (a of p.achievements; track a.code) {
          <li class="achievement" [class.unlocked]="a.unlocked" [class.fresh]="a.fresh">
            <span class="achievement-mark" aria-hidden="true">
              @if (a.unlocked) { <app-icon name="CHECK" /> } @else { {{ a.progress }}/{{ a.target }} }
            </span>
            <span class="achievement-text">
              <strong>{{ a.title }}</strong>@if (a.fresh) { <span class="achievement-new">Nova</span> }
              <span class="muted small">{{ a.description }}</span>
              @if (a.unlocked) {
                <span class="muted small">Conquistada em {{ day(a) }}</span>
              } @else {
                <span class="meter" role="progressbar" [attr.aria-valuenow]="a.progress" aria-valuemin="0"
                      [attr.aria-valuemax]="a.target" [attr.aria-label]="a.title + ': ' + a.remaining">
                  <span class="meter-fill" [style.width.%]="(a.progress / a.target) * 100"></span>
                </span>
                <span class="muted small">{{ a.remaining }}</span>
              }
            </span>
          </li>
        }
      </ul>
      <p class="muted small">Contam lugares diferentes: o mesmo tipo de lugar no mesmo ponto conta uma vez, e cada viagem
        (ou dia de visita) conta até 10 lugares.</p>
    } @else {
      <p class="muted" role="status">Suas conquistas aparecem quando houver internet.</p>
    }`,
})
export class AchievementsPage {
  protected readonly achievements = inject(AchievementsService);
  protected readonly year = recapYear();

  constructor() {
    // Show what is new highlighted, then mark it as seen so it is not celebrated again.
    this.achievements.refresh().then(() => this.achievements.markSeen());
  }

  protected day(a: AchievementView): string {
    if (!a.unlockedAt) return '';
    const d = new Date(a.unlockedAt);
    return formatDate(`${d.getFullYear()}-${d.getMonth() + 1}-${d.getDate()}`);
  }
}
