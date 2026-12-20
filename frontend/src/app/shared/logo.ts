import { ChangeDetectionStrategy, Component, input } from '@angular/core';

/** The wordmark (docs/logo): white on the dark theme, black on the light one. CSS shows only one. */
@Component({
  selector: 'app-logo',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <img class="logo-on-dark" src="/logo/wordmark-white.svg" [attr.alt]="label()" width="726" height="120" />
    <img class="logo-on-light" src="/logo/wordmark-black.svg" [attr.alt]="label()" width="726" height="120" />`,
})
export class Logo {
  /** Empty when the logo is decoration (the name is said elsewhere). */
  readonly label = input('Travel Vibe');
}
