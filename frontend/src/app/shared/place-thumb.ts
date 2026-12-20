import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, input, signal, effect } from '@angular/core';
import * as db from '../core/db';
import { Place } from '../core/models';
import { Icon } from './icon';

/** Square thumbnail: first uploaded photo, else the first photo still on the device, else the type pictogram. */
@Component({
  selector: 'app-place-thumb',
  imports: [Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (src() && !failed()) {
      <img [src]="src()" alt="" loading="lazy" (error)="failed.set(true)" />
    } @else {
      <app-icon [name]="place().type" />
    }`,
  host: { class: 'thumb' },
})
export class PlaceThumb {
  readonly place = input.required<Place>();
  protected readonly failed = signal(false);
  private readonly localUrl = signal<string | null>(null);
  protected readonly src = computed(() => {
    const p = this.place();
    return p.photos.length ? `/api/photos/${p.photos[0]}` : this.localUrl();
  });

  constructor() {
    let url: string | null = null;
    effect(async () => {
      const p = this.place();
      if (p.photos.length || !p.mine) return;
      const local = await db.placePhotos(p.id);
      if (local.length) {
        url = URL.createObjectURL(local[0].blob);
        this.localUrl.set(url);
      }
    });
    inject(DestroyRef).onDestroy(() => { if (url) URL.revokeObjectURL(url); });
  }
}
