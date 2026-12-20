import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { api, ApiError } from '../core/api';
import { Me } from '../core/models';
import { SessionService } from '../core/session.service';
import { UiService } from '../core/ui.service';
import { Icon } from '../shared/icon';

/** Edit name, username and email (the email asks for the password), and change the password. */
@Component({
  selector: 'app-account-edit',
  imports: [FormsModule, RouterLink, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <a class="back" routerLink="/account"><app-icon name="BACK" />Voltar</a>
    <h1 class="title">Editar perfil</h1>

    <form class="box form" (ngSubmit)="saveProfile()">
      <h2>Seus dados</h2>
      <div class="field">
        <label for="edit-name">Nome</label>
        <input id="edit-name" name="name" autocomplete="name" required minlength="2" maxlength="60" [(ngModel)]="name" />
        <small>É o que seus amigos veem.</small>
      </div>
      <div class="field">
        <label for="edit-username">Nome de usuário</label>
        <input id="edit-username" name="username" autocomplete="username" autocapitalize="none" spellcheck="false"
               required maxlength="31" [(ngModel)]="username" />
        <small>Serve para entrar no app. De 3 a 30 caracteres: letras sem acento, números, ponto ou _.</small>
      </div>
      <div class="field">
        <label for="edit-email">E-mail</label>
        <input id="edit-email" name="email" type="email" autocomplete="email" required maxlength="254" [(ngModel)]="email" />
      </div>
      @if (emailChanged()) {
        <div class="field">
          <label for="edit-confirm">Senha atual</label>
          <input id="edit-confirm" name="currentPassword" type="password" autocomplete="current-password"
                 required maxlength="128" [(ngModel)]="confirmPassword" />
          <small>Para trocar o e-mail, confirme que é você.</small>
        </div>
      }
      <button type="submit" class="button" [disabled]="savingProfile() || !profileChanged()">Salvar alterações</button>
    </form>

    <form class="box form" (ngSubmit)="savePassword()">
      <h2>Trocar senha</h2>
      <div class="field">
        <label for="pw-current">Senha atual</label>
        <input id="pw-current" name="current" type="password" autocomplete="current-password" required maxlength="128"
               [(ngModel)]="currentPassword" />
      </div>
      <div class="field">
        <label for="pw-new">Nova senha</label>
        <input id="pw-new" name="new" type="password" autocomplete="new-password" required minlength="10" maxlength="128"
               [(ngModel)]="newPassword" />
        <small>Pelo menos 10 caracteres. Os outros aparelhos vão pedir para entrar de novo.</small>
      </div>
      <div class="field">
        <label for="pw-repeat">Repita a nova senha</label>
        <input id="pw-repeat" name="repeat" type="password" autocomplete="new-password" required maxlength="128"
               [(ngModel)]="repeatPassword" />
      </div>
      <button type="submit" class="button"
              [disabled]="savingPassword() || !currentPassword || !newPassword || !repeatPassword">Trocar senha</button>
    </form>`,
})
export class AccountEditPage {
  private readonly session = inject(SessionService);
  private readonly ui = inject(UiService);
  protected name = this.session.me()?.name ?? '';
  protected username = this.session.me()?.username ?? '';
  protected email = this.session.me()?.email ?? '';
  protected confirmPassword = '';
  protected currentPassword = '';
  protected newPassword = '';
  protected repeatPassword = '';
  protected readonly savingProfile = signal(false);
  protected readonly savingPassword = signal(false);

  protected emailChanged(): boolean {
    return this.email.trim().toLowerCase() !== (this.session.me()?.email ?? '').toLowerCase();
  }

  protected profileChanged(): boolean {
    const me = this.session.me();
    return !!me && (this.name.trim() !== me.name || this.username.trim().replace(/^@/, '').toLowerCase() !== me.username
      || this.emailChanged());
  }

  protected async saveProfile(): Promise<void> {
    this.savingProfile.set(true);
    try {
      const body: Record<string, string> = { name: this.name, username: this.username, email: this.email };
      if (this.emailChanged()) body['currentPassword'] = this.confirmPassword;
      const me = await api.put<Me>('/api/me', body);
      await this.session.update(me);
      this.name = me.name;
      this.username = me.username;
      this.email = me.email;
      this.confirmPassword = '';
      this.ui.showToast('Dados salvos.', 'ok');
    } catch (e) {
      this.fail(e);
    } finally {
      this.savingProfile.set(false);
    }
  }

  protected async savePassword(): Promise<void> {
    if (this.newPassword !== this.repeatPassword) {
      this.ui.showToast('As duas senhas novas não são iguais.', 'error');
      return;
    }
    if (this.newPassword.length < 10) {
      this.ui.showToast('A nova senha precisa ter pelo menos 10 caracteres.', 'error');
      return;
    }
    this.savingPassword.set(true);
    try {
      await api.put('/api/me/password', { currentPassword: this.currentPassword, newPassword: this.newPassword });
      this.currentPassword = this.newPassword = this.repeatPassword = '';
      this.ui.showToast('Senha trocada. Nos outros aparelhos, entre de novo.', 'ok');
    } catch (e) {
      this.fail(e);
    } finally {
      this.savingPassword.set(false);
    }
  }

  private fail(e: unknown): void {
    const err = e as ApiError;
    if (err.status === 401) {
      this.session.expire();
      return;
    }
    this.ui.showToast(err.offline ? 'Sem conexão. Tente quando estiver online.' : err.message, 'error');
  }
}
