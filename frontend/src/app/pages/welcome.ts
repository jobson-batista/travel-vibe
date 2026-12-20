import { ChangeDetectionStrategy, Component, ElementRef, afterNextRender, computed, inject, Injector, signal, viewChild } from '@angular/core';
import { Router } from '@angular/router';
import { SessionService } from '../core/session.service';
import { Icon } from '../shared/icon';

interface Step {
  icon: string;
  title: string;
  text: string;
}

const STEPS: Step[] = [
  {
    icon: 'PLUS',
    title: 'Registre cada parada',
    text: 'Toque no botão redondo no meio da barra de baixo para salvar um lugar com foto, nota e endereço.',
  },
  {
    icon: 'OFFLINE',
    title: 'Funciona sem sinal',
    text: 'Sem internet na estrada, o registro fica guardado no celular. O app envia sozinho quando a conexão voltar.',
  },
  {
    icon: 'FRIENDS',
    title: 'Viaje com amigos',
    text: 'Adicione amigos pelo nome de usuário ou e-mail, na aba Conta. Vocês veem os lugares um do outro e montam viagens juntos.',
  },
  {
    icon: 'COMPASS',
    title: 'Descubra o que tem por perto',
    text: 'Em Explorar, veja os lugares seus e dos amigos perto de você, a lista "Quero ir" e o guia de cada cidade.',
  },
];

/** Welcome screens: shown once to a new account, and again from the Help screen. */
@Component({
  selector: 'app-welcome',
  imports: [Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'onboarding' },
  template: `
    <div class="onboarding-top">
      <ol class="onboarding-progress" [attr.aria-label]="'Passo ' + (index() + 1) + ' de ' + steps.length">
        @for (s of steps; track s.title; let i = $index) {
          <li [class.done]="i <= index()"></li>
        }
      </ol>
      @if (!last()) {
        <button type="button" class="link-button skip" (click)="leave()">Pular</button>
      }
    </div>

    <section class="onboarding-step" (keydown)="key($event)" (touchstart)="touchStart($event)"
             (touchend)="touchEnd($event)">
      @for (s of [step()]; track index()) {
        <div class="onboarding-body">
          <span class="onboarding-mark" aria-hidden="true"><app-icon [name]="s.icon" /></span>
          <h1 #heading class="onboarding-title" tabindex="-1">{{ s.title }}</h1>
          <p>{{ s.text }}</p>
        </div>
      }
    </section>

    <div class="onboarding-actions">
      @if (last()) {
        <button type="button" class="button wide" (click)="leave('/new')">Registrar meu primeiro lugar</button>
        <button type="button" class="button secondary wide" (click)="leave()">Agora não</button>
      } @else {
        <button type="button" class="button wide" (click)="go(1)">Continuar</button>
        @if (index() > 0) {
          <button type="button" class="button secondary wide" (click)="go(-1)">Voltar</button>
        }
      }
    </div>
  `,
})
export class WelcomePage {
  private readonly session = inject(SessionService);
  private readonly router = inject(Router);
  private readonly injector = inject(Injector);
  private readonly heading = viewChild<ElementRef<HTMLElement>>('heading');
  /** Opened again from Help: leaving goes back there. */
  private readonly replay = !this.session.needsOnboarding();
  private touchX: number | null = null;

  protected readonly steps = STEPS;
  protected readonly index = signal(0);
  protected readonly step = computed(() => STEPS[this.index()]);
  protected readonly last = computed(() => this.index() === STEPS.length - 1);

  protected go(delta: number): void {
    const next = Math.min(Math.max(this.index() + delta, 0), STEPS.length - 1);
    if (next === this.index()) return;
    this.index.set(next);
    // The new title is read by screen readers and keyboard focus stays on the screen.
    afterNextRender(() => this.heading()?.nativeElement.focus(), { injector: this.injector });
  }

  protected key(e: KeyboardEvent): void {
    if (e.key === 'ArrowRight') this.go(1);
    if (e.key === 'ArrowLeft') this.go(-1);
  }

  protected touchStart(e: TouchEvent): void {
    this.touchX = e.touches[0]?.clientX ?? null;
  }

  protected touchEnd(e: TouchEvent): void {
    const end = e.changedTouches[0]?.clientX;
    if (this.touchX === null || end === undefined) return;
    const dx = end - this.touchX;
    this.touchX = null;
    if (Math.abs(dx) > 50) this.go(dx < 0 ? 1 : -1);
  }

  /** Finishing and skipping both count as seen. */
  protected async leave(to?: string): Promise<void> {
    await this.session.finishOnboarding();
    this.router.navigateByUrl(to ?? (this.replay ? '/help' : '/places'));
  }
}
