import { ChangeDetectionStrategy, Component, computed, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { api } from '../core/api';
import { Me } from '../core/models';
import { SessionService } from '../core/session.service';
import { Logo } from '../shared/logo';
import { ThemeSwitch } from '../shared/theme-switch';

@Component({
  selector: 'app-login',
  imports: [FormsModule, RouterLink, Logo, ThemeSwitch],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="welcome">
      <h1 class="wordmark large"><app-logo /></h1>
      <p>Os lugares das suas viagens, com nota e foto, e o que seus amigos acharam.</p>
    </section>
    <form class="form" (ngSubmit)="submit()">
      @if (signup()) {
        <div class="field">
          <label for="name">Seu nome</label>
          <input id="name" name="name" autocomplete="name" required minlength="2" maxlength="60" [(ngModel)]="name" />
          <small>É o que seus amigos vão ver.</small>
        </div>
      }
      @if (signup()) {
        <div class="field">
          <label for="username">Nome de usuário</label>
          <input id="username" name="username" autocomplete="username" autocapitalize="none" spellcheck="false"
                 required maxlength="31" placeholder="ex.: ana.viaja" [(ngModel)]="username" />
          <small>Serve para entrar, no lugar do e-mail. Letras sem acento, números, ponto ou _.</small>
        </div>
        <div class="field">
          <label for="email">E-mail</label>
          <input id="email" name="email" type="email" autocomplete="email" required maxlength="254" [(ngModel)]="email" />
        </div>
      } @else {
        <div class="field">
          <label for="login">E-mail ou nome de usuário</label>
          <input id="login" name="login" autocomplete="username" autocapitalize="none" spellcheck="false"
                 required maxlength="254" [(ngModel)]="email" />
        </div>
      }
      <div class="field">
        <label for="password">Senha</label>
        <input id="password" name="password" type="password" required maxlength="128"
               [attr.minlength]="signup() ? 10 : null"
               [attr.autocomplete]="signup() ? 'new-password' : 'current-password'" [(ngModel)]="password" />
        @if (signup()) { <small>Pelo menos 10 caracteres.</small> }
      </div>
      @if (error()) { <p class="error" role="alert">{{ error() }}</p> }
      <button type="submit" class="button wide" [disabled]="busy()">{{ signup() ? 'Criar conta' : 'Entrar' }}</button>
    </form>
    <p class="center muted">
      {{ signup() ? 'Já tem conta?' : 'Ainda não tem conta?' }}
      <a [routerLink]="signup() ? '/login' : '/signup'">{{ signup() ? 'Entrar' : 'Criar conta' }}</a>
    </p>
    <div class="login-theme"><app-theme-switch /></div>`,
})
export class LoginPage {
  /** Route data: 'login' or 'signup'. */
  readonly mode = input<'login' | 'signup'>('login');
  protected readonly signup = computed(() => this.mode() === 'signup');
  protected name = '';
  protected username = '';
  protected email = '';
  protected password = '';
  protected readonly error = signal('');
  protected readonly busy = signal(false);
  private readonly session = inject(SessionService);
  private readonly router = inject(Router);

  protected async submit(): Promise<void> {
    this.error.set('');
    this.busy.set(true);
    try {
      const body: Record<string, string> = this.signup()
        ? { name: this.name, username: this.username, email: this.email, password: this.password }
        : { login: this.email, password: this.password };
      const me = await api.post<Me>(this.signup() ? '/api/auth/signup' : '/api/auth/login', body);
      await this.session.signIn(me);
      this.router.navigateByUrl('/places');
    } catch (e) {
      const err = e as { offline?: boolean; message: string };
      this.error.set(err.offline ? 'Sem conexão. Conecte-se à internet para entrar.' : err.message);
    } finally {
      this.busy.set(false);
    }
  }
}
