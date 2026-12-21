import { ChangeDetectionStrategy, Component, effect, inject, input, signal, untracked } from '@angular/core';
import { ApiError } from '../core/api';
import { ThanksState } from '../core/models';
import { sendThanks, thanksState } from '../core/thanks';
import { UiService } from '../core/ui.service';

/**
 * On a friend's place the user saved, recommended or went to because of it: one tap to say "valeu a dica".
 * Private: only the owner sees it, and there is no counter.
 */
@Component({
  selector: 'app-tip-thanks',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (state().thanked) {
      <p class="tip-thanks muted small" role="status">Você agradeceu a dica. Só {{ owner() }} vê.</p>
    } @else if (state().canThank) {
      <div class="tip-thanks">
        <button type="button" class="button secondary small" [disabled]="busy()" (click)="thank()">Valeu a dica</button>
        <span class="muted small">Só {{ owner() }} vê.</span>
      </div>
    }`,
})
export class TipThanks {
  readonly placeId = input.required<string>();
  readonly owner = input<string>('quem registrou');
  /** Changes when the place goes in or out of "Quero ir", so the button can appear right away. */
  readonly saved = input<boolean | undefined>(false);
  private readonly ui = inject(UiService);
  protected readonly state = signal<ThanksState>({ canThank: false, thanked: false });
  protected readonly busy = signal(false);

  constructor() {
    effect(() => {
      const id = this.placeId();
      this.saved();
      untracked(() => thanksState(id).then((s) => this.state.set(s)));
    });
  }

  protected async thank(): Promise<void> {
    this.busy.set(true);
    try {
      await sendThanks(this.placeId());
      this.state.set({ canThank: false, thanked: true });
    } catch (e) {
      this.ui.showToast(e instanceof ApiError ? e.message : 'Sem conexão. Tente de novo quando houver internet.', 'error');
    } finally {
      this.busy.set(false);
    }
  }
}
