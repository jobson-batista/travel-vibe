import { ChangeDetectionStrategy, Component, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { api, ApiError } from '../core/api';
import { Recipient } from '../core/models';
import { UiService } from '../core/ui.service';
import { Icon } from './icon';

/** Sends the place to friends who can see it ("quando passar em X, vai aqui"). */
@Component({
  selector: 'app-recommend',
  imports: [FormsModule, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (!open()) {
      <button type="button" class="button secondary" (click)="start()"><app-icon name="SEND" />Recomendar para um amigo</button>
    } @else {
      <form class="box form" (ngSubmit)="send()">
        <h2>Recomendar para</h2>
        @if (loading()) {
          <p class="muted small" role="status">Carregando amigos…</p>
        } @else if (!people().length) {
          <p class="muted small">Nenhum amigo seu pode ver este lugar. Só dá para recomendar para quem também é amigo de quem registrou.</p>
        } @else {
          <ul class="check-list">
            @for (p of people(); track p.userId) {
              <li><label class="check"><input type="checkbox" [checked]="chosen().has(p.userId)" (change)="toggle(p.userId)" /><span>{{ p.name }}</span></label></li>
            }
          </ul>
          <div class="field"><label for="rec-message">Recado (opcional)</label>
            <input id="rec-message" name="message" maxlength="300" placeholder="Quando passar por lá, vai aqui!" [(ngModel)]="message" /></div>
        }
        <div class="actions">
          @if (people().length) { <button type="submit" class="button" [disabled]="busy() || !chosen().size">Enviar recomendação</button> }
          <button type="button" class="button secondary" (click)="open.set(false)">Cancelar</button>
        </div>
      </form>
    }`,
})
export class Recommend {
  readonly placeId = input.required<string>();
  private readonly ui = inject(UiService);
  protected readonly open = signal(false);
  protected readonly loading = signal(false);
  protected readonly busy = signal(false);
  protected readonly people = signal<Recipient[]>([]);
  protected readonly chosen = signal<Set<string>>(new Set());
  protected message = '';

  protected async start(): Promise<void> {
    if (!navigator.onLine) { this.ui.showToast('Sem conexão. Recomendar precisa de internet.', 'error'); return; }
    this.open.set(true);
    this.loading.set(true);
    try {
      this.people.set(await api.get<Recipient[]>(`/api/places/${this.placeId()}/recipients`));
    } catch (e) {
      this.ui.showToast((e as ApiError).message, 'error');
      this.open.set(false);
    } finally {
      this.loading.set(false);
    }
  }

  protected toggle(id: string): void {
    this.chosen.update((s) => {
      const next = new Set(s);
      if (!next.delete(id)) next.add(id);
      return next;
    });
  }

  protected async send(): Promise<void> {
    this.busy.set(true);
    try {
      await api.post('/api/recommendations', {
        placeId: this.placeId(), recipientIds: [...this.chosen()], message: this.message.trim() || null,
      });
      this.ui.showToast(this.chosen().size === 1 ? 'Recomendação enviada.' : 'Recomendações enviadas.', 'ok');
      this.open.set(false);
      this.chosen.set(new Set());
      this.message = '';
    } catch (e) {
      const err = e as ApiError;
      this.ui.showToast(err.offline ? 'Sem conexão. Tente quando estiver online.' : err.message, 'error');
    } finally {
      this.busy.set(false);
    }
  }
}
