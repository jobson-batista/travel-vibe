import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { api } from '../core/api';
import { UiService } from '../core/ui.service';

/** Request by exact email. The server answers the same way whether or not the email has an account. */
@Component({
  selector: 'app-friend-request-form',
  imports: [FormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <form class="box form" (ngSubmit)="send()">
      <h2>Adicionar amigo</h2>
      <div class="field">
        <label for="friend-email">E-mail exato do amigo</label>
        <input id="friend-email" name="email" type="email" required maxlength="254" autocomplete="off"
               placeholder="email@exemplo.com" [(ngModel)]="email" />
        <small>Quando a pessoa aceitar, vocês passam a ver os lugares um do outro. Por privacidade, o app não diz se o e-mail tem conta.</small>
      </div>
      <button type="submit" class="button" [disabled]="sending() || !email">Enviar pedido</button>
    </form>`,
})
export class FriendRequestForm {
  private readonly ui = inject(UiService);
  protected email = '';
  protected readonly sending = signal(false);

  protected async send(): Promise<void> {
    this.sending.set(true);
    try {
      const r = await api.post<{ message: string }>('/api/friendships', { email: this.email });
      this.ui.showToast(r.message, 'ok');
      this.email = '';
    } catch (e) {
      const err = e as { offline?: boolean; message: string };
      this.ui.showToast(err.offline ? 'Sem conexão. Tente quando estiver online.' : err.message, 'error');
    } finally {
      this.sending.set(false);
    }
  }
}
