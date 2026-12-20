import { ChangeDetectionStrategy, Component, computed, input, signal } from '@angular/core';
import { initial } from '../core/format';

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/** Profile photo, or the name's initial when there is none (or it cannot be loaded, e.g. offline and never seen). */
@Component({
  selector: 'app-avatar',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `@if (src(); as s) { <img [src]="s" alt="" decoding="async" (error)="broken.set(photo())" /> } @else { {{ letter() }} }`,
  host: { class: 'avatar', 'aria-hidden': 'true', '[class.has-photo]': '!!src()' },
})
export class Avatar {
  readonly name = input<string | null | undefined>('');
  readonly photo = input<string | null | undefined>(null);
  protected readonly broken = signal<string | null | undefined>(undefined);
  protected readonly letter = computed(() => initial(this.name()));
  protected readonly src = computed(() => {
    const id = this.photo();
    return id && UUID.test(id) && id !== this.broken() ? `/api/avatars/${id}` : null;
  });
}
