import {
  ChangeDetectionStrategy, Component, DestroyRef, ElementRef, Injector, afterNextRender, computed, inject, input, signal, viewChild,
} from '@angular/core';
import { PlaceType } from '../core/models';
import {
  IDENTITY, Point, Size, View, dismissFade, doubleTap, fit, isDoubleTap, isTap, pan, pinch, shouldDismiss,
} from '../core/zoom';
import { Icon } from './icon';
import { PhotoSource } from './photo-carousel';

interface Gesture {
  mode: 'pinch' | 'pan' | 'pull' | 'idle';
  start: View;
  startAt: number;
  from: Point[];
  box: Size;
  content: Size;
}

/**
 * Full-screen viewer for a place's photos: the whole photo on black, swipe sideways between them, pinch or double tap
 * to zoom (up to 3x), drag a zoomed photo, and close with the X, a swipe down, Esc or the phone's back button.
 * The back button works because opening adds one history entry (same address): Back takes it away and closes the
 * viewer, and closing any other way takes it away too. The router ignores going back to the address it is already on,
 * so the page under the viewer stays where it was.
 */
@Component({
  selector: 'app-photo-viewer',
  imports: [Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <dialog #dialog class="viewer" [attr.aria-label]="'Fotos de ' + placeName()" [style.--fade]="fade()"
            (cancel)="onCancel($event)" (close)="onClosed()" (keydown)="onKey($event)">
      @if (isOpen()) {
        <div class="viewer-bar" [class.hidden]="pulling()">
          @if (photos().length > 1) {
            <span class="viewer-counter" aria-live="polite">{{ index() + 1 }}/{{ photos().length }}</span>
          } @else { <span></span> }
          <button type="button" class="viewer-close" aria-label="Fechar foto" (click)="requestClose()"><app-icon name="CLOSE" /></button>
        </div>
        <div #strip class="viewer-strip" [class.locked]="zoomed()" (scroll)="onScroll()">
          @for (p of photos(); track p.id; let i = $index) {
            <div class="viewer-slide" [class.zoomed]="i === index() && zoomed()"
                 (pointerdown)="down($event, i)" (pointermove)="move($event, i)"
                 (pointerup)="up($event, i)" (pointercancel)="cancel($event, i)">
              @if (!failed().has(p.id)) {
                <img [src]="p.src" [alt]="alt(i)" decoding="async" draggable="false" [class.settle]="settling()"
                     [style.transform]="i === index() ? transform() : null" (error)="markFailed(p.id)" />
              } @else {
                <div class="photo-missing" role="img" [attr.aria-label]="alt(i) + ' indisponível'">
                  <app-icon [name]="type()" />
                  <span>{{ online ? 'Foto indisponível' : 'Foto indisponível sem conexão' }}</span>
                </div>
              }
            </div>
          }
        </div>
      }
    </dialog>`,
})
export class PhotoViewer {
  readonly photos = input.required<PhotoSource[]>();
  readonly placeName = input.required<string>();
  readonly type = input.required<PlaceType>();

  protected readonly isOpen = signal(false);
  protected readonly index = signal(0);
  protected readonly view = signal<View>(IDENTITY);
  /** How far the photo is pulled down to close (px). */
  protected readonly pull = signal(0);
  /** Animates the photo back after a gesture ends (not while a finger moves it). */
  protected readonly settling = signal(false);
  protected readonly failed = signal(new Set<string>());
  protected readonly online = navigator.onLine;
  protected readonly zoomed = computed(() => this.view().scale > 1);
  protected readonly pulling = computed(() => this.pull() > 0);
  protected readonly fade = computed(() => dismissFade(this.pull(), this.height));
  protected readonly transform = computed(() => {
    const v = this.view();
    return `translate(${v.x}px, ${v.y + this.pull()}px) scale(${v.scale})`;
  });

  private readonly dialog = viewChild.required<ElementRef<HTMLDialogElement>>('dialog');
  private readonly strip = viewChild<ElementRef<HTMLElement>>('strip');
  private readonly pointers = new Map<number, Point>();
  private gesture: Gesture | null = null;
  private lastTap: { at: number; point: Point } | null = null;
  /** True while the history entry added on opening is still there. */
  private pushed = false;
  private height = window.innerHeight;
  private readonly injector = inject(Injector);
  private readonly onPopState = () => {
    if (!this.pushed) return;
    this.pushed = false;
    this.hide();
  };

  constructor() {
    window.addEventListener('popstate', this.onPopState);
    inject(DestroyRef).onDestroy(() => {
      window.removeEventListener('popstate', this.onPopState);
      document.documentElement.classList.remove('viewer-open');
      // Left while open (a tapped notification): the extra entry stays; going back to it only reopens this screen.
      this.pushed = false;
    });
  }

  /** Opens on photo {@code index} (0-based). */
  show(index: number): void {
    if (this.isOpen()) return;
    this.index.set(Math.max(0, Math.min(this.photos().length - 1, index)));
    this.reset();
    this.height = window.innerHeight;
    this.isOpen.set(true);
    this.dialog().nativeElement.showModal();
    document.documentElement.classList.add('viewer-open');
    history.pushState({ ...(history.state ?? {}), photoViewer: true }, '');
    this.pushed = true;
    // The strip exists after the next render: jump to the tapped photo without animating.
    afterNextRender(() => {
      const strip = this.strip()?.nativeElement;
      if (strip) strip.scrollTo({ left: this.index() * strip.clientWidth, behavior: 'instant' });
    }, { injector: this.injector });
  }

  /** X, swipe down, Esc or (on Android Chrome) the back button closing the dialog itself. */
  protected requestClose(): void {
    this.hide();
  }

  protected onCancel(ev: Event): void {
    ev.preventDefault();
    this.requestClose();
  }

  private hide(): void {
    const d = this.dialog().nativeElement;
    if (d.open) d.close(); // focus goes back to the photo that opened it
    else this.onClosed();
  }

  protected onClosed(): void {
    this.isOpen.set(false);
    this.reset();
    this.pointers.clear();
    document.documentElement.classList.remove('viewer-open');
    // Closed by anything but Back: take the history entry away too, so Back then leaves the screen as usual.
    if (this.pushed) { this.pushed = false; history.back(); }
  }

  protected onKey(ev: KeyboardEvent): void {
    if (ev.key === 'ArrowRight') this.go(this.index() + 1);
    else if (ev.key === 'ArrowLeft') this.go(this.index() - 1);
    else return;
    ev.preventDefault();
  }

  private go(i: number): void {
    const strip = this.strip()?.nativeElement;
    if (!strip || i < 0 || i >= this.photos().length) return;
    strip.scrollTo({ left: i * strip.clientWidth, behavior: 'smooth' });
  }

  protected onScroll(): void {
    const strip = this.strip()?.nativeElement;
    if (!strip) return;
    const i = Math.min(this.photos().length - 1, Math.round(strip.scrollLeft / Math.max(1, strip.clientWidth)));
    if (i !== this.index()) { this.index.set(i); this.reset(); }
  }

  protected alt(i: number): string {
    const n = this.photos().length;
    return n > 1 ? `Foto ${i + 1} de ${n} de ${this.placeName()}` : `Foto de ${this.placeName()}`;
  }

  protected markFailed(id: string): void {
    this.failed.update((s) => new Set(s).add(id));
  }

  // ---------- Gestures (only on the photo being shown) ----------

  protected down(ev: PointerEvent, i: number): void {
    if (i !== this.index() || (ev.pointerType === 'mouse' && ev.button !== 0)) return;
    // A touch stays with its element by itself; a mouse needs capture to get the release outside the photo.
    if (ev.pointerType === 'mouse') (ev.currentTarget as HTMLElement).setPointerCapture(ev.pointerId);
    this.pointers.set(ev.pointerId, this.point(ev));
    this.begin(ev);
  }

  protected move(ev: PointerEvent, i: number): void {
    if (i !== this.index() || !this.pointers.has(ev.pointerId) || !this.gesture) return;
    this.pointers.set(ev.pointerId, this.point(ev));
    const g = this.gesture;
    const now = [...this.pointers.values()];
    if (g.mode === 'pinch' && now.length >= 2) {
      this.view.set(pinch(g.start, [g.from[0], g.from[1]], [now[0], now[1]], g.box, g.content));
    } else if (g.mode === 'pan') {
      this.view.set(pan(g.start, { x: now[0].x - g.from[0].x, y: now[0].y - g.from[0].y }, g.box, g.content));
    } else if (g.mode === 'idle' || g.mode === 'pull') {
      const dx = now[0].x - g.from[0].x;
      const dy = now[0].y - g.from[0].y;
      // A mostly vertical pull down closes; sideways is the strip's own scroll.
      if (g.mode === 'idle' && dy > 12 && dy > Math.abs(dx) * 1.2) g.mode = 'pull';
      if (g.mode === 'pull') this.pull.set(Math.max(0, dy));
    }
  }

  protected up(ev: PointerEvent, i: number): void {
    if (i !== this.index() || !this.pointers.has(ev.pointerId)) return;
    const end = this.point(ev);
    this.pointers.delete(ev.pointerId);
    const g = this.gesture;
    if (!g) return;
    const ms = ev.timeStamp - g.startAt;
    if (g.mode === 'pull') {
      if (shouldDismiss(this.pull(), ms, this.height)) { this.requestClose(); return; }
      this.settle(() => this.pull.set(0));
    } else if (this.pointers.size === 0 && g.from.length === 1 && isTap(g.from[0], end, ms)) {
      if (isDoubleTap(this.lastTap, ev.timeStamp, end)) {
        this.lastTap = null;
        this.settle(() => this.view.set(doubleTap(this.view(), end, g.box, g.content)));
      } else this.lastTap = { at: ev.timeStamp, point: end };
    }
    // A finger lifted mid-pinch: the other one goes on moving the photo from where it is.
    this.gesture = null;
    if (this.pointers.size > 0) this.begin(ev);
  }

  /** The browser took the touch (the strip scrolling sideways): drop the gesture. */
  protected cancel(ev: PointerEvent, i: number): void {
    this.pointers.delete(ev.pointerId);
    if (i !== this.index()) return;
    this.gesture = null;
    if (this.pull() > 0) this.settle(() => this.pull.set(0));
  }

  private begin(ev: PointerEvent): void {
    const frame = (ev.currentTarget as HTMLElement).getBoundingClientRect();
    const img = (ev.currentTarget as HTMLElement).querySelector('img');
    const box = { width: frame.width, height: frame.height };
    const content = img ? fit({ width: img.naturalWidth, height: img.naturalHeight }, box) : box;
    const from = [...this.pointers.values()];
    const mode = from.length >= 2 ? 'pinch' : this.zoomed() ? 'pan' : 'idle';
    this.settling.set(false);
    this.gesture = { mode, start: this.view(), startAt: ev.timeStamp, from, box, content };
  }

  /** Pointer position from the centre of the photo's frame. */
  private point(ev: PointerEvent): Point {
    const r = (ev.currentTarget as HTMLElement).getBoundingClientRect();
    return { x: ev.clientX - r.left - r.width / 2, y: ev.clientY - r.top - r.height / 2 };
  }

  private settle(change: () => void): void {
    this.settling.set(true);
    change();
  }

  private reset(): void {
    this.view.set(IDENTITY);
    this.pull.set(0);
    this.settling.set(false);
    this.gesture = null;
    this.lastTap = null;
  }
}
