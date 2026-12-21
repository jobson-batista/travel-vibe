import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { PushService } from '../core/push.service';
import { UiService } from '../core/ui.service';

/** On/off switch for push notifications on this device, with what to do when the device cannot get them. */
@Component({
  selector: 'app-notification-settings',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="box">
      <h2>Notificações</h2>
      @switch (push.state()) {
        @case ('install') {
          <p class="muted">No iPhone, os avisos só chegam com o app na Tela de Início: toque em Compartilhar e depois em
            "Adicionar à Tela de Início". Abra o app por lá e volte aqui.</p>
        }
        @case ('unsupported') { <p class="muted">Este navegador não recebe notificações.</p> }
        @case ('unavailable') { <p class="muted">As notificações ainda não estão disponíveis.</p> }
        @case ('denied') {
          <p class="muted">As notificações estão bloqueadas para o Travel Vibe. Libere nos ajustes do aparelho ou do
            navegador e volte aqui.</p>
        }
        @default {
          <button type="button" class="switch-row" role="switch" [attr.aria-checked]="on()"
                  [disabled]="push.state() === 'busy'" (click)="toggle()">
            <span class="switch-label">Avisos neste aparelho</span>
            <span class="switch" aria-hidden="true"><span class="switch-thumb"></span></span>
          </button>
          <p class="muted small">Quando um amigo registrar um lugar ou comentar num lugar seu.</p>
        }
      }
    </section>`,
})
export class NotificationSettings {
  protected readonly push = inject(PushService);
  private readonly ui = inject(UiService);
  protected readonly on = computed(() => this.push.state() === 'on');

  protected async toggle(): Promise<void> {
    const turningOn = this.push.state() === 'off';
    const error = turningOn ? await this.push.enable() : await this.push.disable();
    if (error) this.ui.showToast(error, 'error');
    else if (this.push.state() === 'on') this.ui.showToast('Notificações ativadas neste aparelho.', 'ok');
    else if (!turningOn && this.push.state() === 'off') this.ui.showToast('Notificações desativadas neste aparelho.', 'ok');
  }
}
