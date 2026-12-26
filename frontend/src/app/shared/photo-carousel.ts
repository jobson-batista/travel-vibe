import { ChangeDetectionStrategy, Component, computed, input, output, signal } from '@angular/core';
import { PlaceType } from '../core/models';
import { Icon } from './icon';

export interface PhotoSource { id: string; src: string; }

/**
 * Large photo (4:5, rounded) with the others in a horizontal strip, a counter and an optional location badge.
 * With {@code expandable}, tapping a photo emits its index so the page can open it full screen.
 */
@Component({
  selector: 'app-photo-carousel',
  imports: [Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="carousel-strip" (scroll)="onScroll($event)"
         [attr.tabindex]="photos().length > 1 ? 0 : null"
         [attr.role]="photos().length > 1 ? 'region' : null"
         [attr.aria-label]="photos().length > 1 ? photos().length + ' fotos de ' + placeName() : null">
      @for (p of photos(); track p.id; let i = $index) {
        <div class="slide">
          @if (!failed().has(p.id) && expandable()) {
            <button type="button" class="slide-open" [attr.aria-label]="expandLabel(i)" (click)="expand.emit(i)">
              <img [src]="p.src" [alt]="alt(i)" [attr.loading]="i === 0 ? 'eager' : 'lazy'" decoding="async" (error)="markFailed(p.id)" />
            </button>
          } @else if (!failed().has(p.id)) {
            <img [src]="p.src" [alt]="alt(i)" [attr.loading]="i === 0 ? 'eager' : 'lazy'" decoding="async" (error)="markFailed(p.id)" />
          } @else {
            <div class="photo-missing" role="img" [attr.aria-label]="alt(i) + ' indisponível'">
              <app-icon [name]="type()" />
              <span>{{ online ? 'Foto indisponível' : 'Foto indisponível sem conexão' }}</span>
            </div>
          }
        </div>
      }
    </div>
    @if (location()) { <span class="glass location"><app-icon name="PIN" />{{ location() }}</span> }
    @if (photos().length > 1) { <span class="glass counter" aria-hidden="true">{{ index() + 1 }}/{{ photos().length }}</span> }`,
  host: { class: 'carousel' },
})
export class PhotoCarousel {
  readonly photos = input.required<PhotoSource[]>();
  readonly placeName = input.required<string>();
  readonly type = input.required<PlaceType>();
  readonly location = input<string | null>(null);
  readonly expandable = input(false);
  readonly expand = output<number>();
  protected readonly index = signal(0);
  protected readonly failed = signal(new Set<string>());
  protected readonly online = navigator.onLine;
  protected readonly count = computed(() => this.photos().length);

  protected alt(i: number): string {
    return this.count() > 1 ? `Foto ${i + 1} de ${this.count()} de ${this.placeName()}` : `Foto de ${this.placeName()}`;
  }

  protected expandLabel(i: number): string {
    return this.count() > 1 ? `Ampliar foto ${i + 1} de ${this.count()} de ${this.placeName()}` : `Ampliar foto de ${this.placeName()}`;
  }

  protected onScroll(ev: Event): void {
    const el = ev.target as HTMLElement;
    this.index.set(Math.min(this.count() - 1, Math.round(el.scrollLeft / Math.max(1, el.clientWidth))));
  }

  protected markFailed(id: string): void {
    this.failed.update((s) => new Set(s).add(id));
  }
}
