import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { RATING_LABELS, TYPES } from '../core/format';
import { PlaceType } from '../core/models';
import { Icon } from './icon';

/** Stars plus the rating in words (Ruim … Excelente). */
@Component({
  selector: 'app-rating',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <span class="stars" role="img" [attr.aria-label]="'Nota ' + value() + ' de 5: ' + label()">{{ stars() }}</span>
    @if (showLabel()) { <span class="rating-word">{{ label() }}</span> }`,
  host: { class: 'rating' },
})
export class Rating {
  readonly value = input.required<number>();
  readonly showLabel = input(true);
  protected readonly label = computed(() => RATING_LABELS[this.value()]);
  protected readonly stars = computed(() => '★'.repeat(this.value()) + '☆'.repeat(5 - this.value()));
}

/** Place type as a pill with its pictogram. */
@Component({
  selector: 'app-type-chip',
  imports: [Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<app-icon [name]="type()" /><span>{{ label() }}</span>`,
  host: { class: 'chip' },
})
export class TypeChip {
  readonly type = input.required<PlaceType>();
  protected readonly label = computed(() => TYPES[this.type()]);
}
