import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { api } from '../core/api';
import { UiService } from '../core/ui.service';

/** Request by username or exact email. The server answers the same way whether or not the account exists. */
@Component({
  selector: 'app-friend-request-form',
  imports: [FormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <form class="box form" (ngSubmit)="send()">
      <h2>Adicionar amigo</h2>
      <div class="field">
        <label for="friend-login">Nome de usuário ou e-mail do amigo</label>
        <input id="friend-login" name="login" required maxlength="254" autocomplete="off" autocapitalize="none"
               spellcheck="false" placeholder="@usuario ou email@exemplo.com" [(ngModel)]="login" />
        <small>Quando a pessoa aceitar, vocês passam a ver os lugares um do outro. Por privacidade, o app não diz se a conta existe.</small>
      </div>
      <button type="submit" class="button" [disabled]="sending() || !login.trim()">Enviar pedido</button>
    </form>`,
})
export class FriendRequestForm {
  private readonly ui = inject(UiService);
  protected login = '';
  protected readonly sending = signal(false);

  protected async send(): Promise<void> {
    this.sending.set(true);
    try {
      const r = await api.post<{ message: string }>('/api/friendships', { login: this.login.trim() });
      this.ui.showToast(r.message, 'ok');
      this.login = '';
    } catch (e) {
      const err = e as { offline?: boolean; message: string };
      this.ui.showToast(err.offline ? 'Sem conexão. Tente quando estiver online.' : err.message, 'error');
    } finally {
      this.sending.set(false);
    }
  }
}
