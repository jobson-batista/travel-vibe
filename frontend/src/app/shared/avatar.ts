import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { initial } from '../core/format';

@Component({
  selector: 'app-avatar',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `{{ letter() }}`,
  host: { class: 'avatar', 'aria-hidden': 'true' },
})
export class Avatar {
  readonly name = input<string | null | undefined>('');
  protected readonly letter = computed(() => initial(this.name()));
}
