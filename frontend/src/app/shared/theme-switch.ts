import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { ThemeService } from '../core/theme.service';

/** On/off switch for the dark theme. */
@Component({
  selector: 'app-theme-switch',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <button type="button" class="switch-row" role="switch" [attr.aria-checked]="dark()" (click)="theme.toggle()">
      <span class="switch-label">Tema escuro</span>
      <span class="switch" aria-hidden="true"><span class="switch-thumb"></span></span>
    </button>`,
})
export class ThemeSwitch {
  protected readonly theme = inject(ThemeService);
  protected readonly dark = computed(() => this.theme.theme() === 'dark');
}
