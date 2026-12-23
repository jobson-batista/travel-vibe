import { ChangeDetectionStrategy, Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { ApiError } from '../core/api';
import { SUPPORT_MAX_LENGTH, SUPPORT_MIN_LENGTH, SupportCategory, SupportService } from '../core/support.service';
import { SyncService } from '../core/sync.service';
import { UiService } from '../core/ui.service';
import { Icon } from '../shared/icon';

interface Faq {
  question: string;
  answer: string;
}

// Kept in the app (not on the server) so the answers also open without signal.
const FAQ: Faq[] = [
  {
    question: 'Como registro um lugar sem internet?',
    answer: 'Registre normalmente, com fotos e tudo. O lugar fica guardado no celular e aparece como pendente no topo da tela. '
      + 'Quando a internet volta, o app envia sozinho; se quiser, toque no aviso de pendentes para enviar na hora.',
  },
  {
    question: 'Por que a minha localização não aparece?',
    answer: 'O app precisa da sua permissão para usar o GPS. Confira se o navegador ou o app instalado pode acessar a '
      + 'localização nas configurações do celular. Se o GPS não ajudar, busque o lugar pelo nome ou pelo endereço.',
  },
  {
    question: 'Quem vê os meus lugares?',
    answer: 'Só você e os amigos que aceitaram o seu pedido de amizade. Não existe perfil público, nem "amigos de amigos".',
  },
  {
    question: 'Como adiciono um amigo?',
    answer: 'Na aba Conta, em Adicionar amigo, escreva o nome de usuário ou o e-mail da pessoa. '
      + 'Ela recebe o pedido e, quando aceitar, vocês passam a ver os lugares um do outro na aba Amigos.',
  },
  {
    question: 'Como funcionam as viagens?',
    answer: 'Crie uma viagem com nome e datas. Antes de sair, monte o roteiro: adicione paradas por dia e veja a distância, '
      + 'o tempo de direção e os lugares dos amigos no caminho. Na estrada, os lugares que você registra entram na viagem. '
      + 'Você pode chamar amigos como participantes para planejar e registrar junto.',
  },
  {
    question: 'Como uso o Modo estrada?',
    answer: 'Abra a viagem e toque em Modo estrada. Uma estrada mostra quanto do caminho até a próxima parada já ficou para trás, '
      + 'com os lugares dos seus amigos ao longo dela. A tela fica acesa e uma voz avisa quando um desses lugares estiver a 3 km. '
      + 'Para as curvas, toque em Waze ou Google Maps. Sua posição não sai do celular, e o modo só funciona com o app aberto.',
  },
  {
    question: 'O que é o "Quero ir"?',
    answer: 'É a sua lista de lugares de amigos que você quer conhecer. Abra o lugar de um amigo e toque em "Quero ir"; '
      + 'em Explorar, esses lugares ganham destaque no "Perto de mim".',
  },
  {
    question: 'Quantas fotos posso pôr em cada lugar?',
    answer: 'Até 5 fotos por lugar. O app reduz o tamanho delas antes de enviar, para gastar menos internet.',
  },
  {
    question: 'Como instalo o app no celular?',
    answer: 'No iPhone, abra no Safari, toque em Compartilhar e depois em "Adicionar à Tela de Início". '
      + 'No Android, abra no Chrome, toque no menu e depois em "Instalar app".',
  },
  {
    question: 'Como recebo avisos dos meus amigos?',
    answer: 'Na aba Conta, ligue "Avisos neste aparelho" e permita as notificações. Você recebe um aviso quando um amigo '
      + 'registra um lugar ou comenta num lugar seu. No iPhone, isso só funciona com o app na Tela de Início.',
  },
];

const CATEGORIES: { value: SupportCategory; label: string }[] = [
  { value: 'QUESTION', label: 'Dúvida' },
  { value: 'PROBLEM', label: 'Problema' },
  { value: 'SUGGESTION', label: 'Sugestão' },
];

@Component({
  selector: 'app-help',
  imports: [FormsModule, RouterLink, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <a class="back" routerLink="/account"><app-icon name="BACK" />Conta</a>
    <h1 class="title">Ajuda</h1>

    <section class="help-block" aria-labelledby="faq-title">
      <h2 id="faq-title" class="group-title">Perguntas frequentes</h2>
      <div class="faq">
        @for (item of faq; track item.question) {
          <details class="faq-item">
            <summary>{{ item.question }}<app-icon name="PLUS" /></summary>
            <p>{{ item.answer }}</p>
          </details>
        }
      </div>
    </section>

    <section class="box">
      <h2>Introdução do app</h2>
      <p class="muted">As telas que aparecem quando você cria a conta, com o básico de cada aba.</p>
      <a class="button secondary" routerLink="/welcome">Ver a introdução de novo</a>
    </section>

    <form class="box form" (ngSubmit)="send()" novalidate>
      <h2>Fale com a gente</h2>
      <p class="muted">Conte uma dúvida, um problema ou uma ideia. Se precisarmos responder, usamos o e-mail da sua conta.</p>

      <div class="field">
        <span class="label" id="support-category">Sobre o quê?</span>
        <div class="choice" role="radiogroup" aria-labelledby="support-category">
          @for (c of categories; track c.value) {
            <label class="choice-option">
              <input type="radio" name="category" class="sr-only" [value]="c.value"
                     [ngModel]="category()" (ngModelChange)="category.set($event); saveDraft()" />
              {{ c.label }}
            </label>
          }
        </div>
      </div>

      <div class="field">
        <label for="support-message">Mensagem</label>
        <textarea id="support-message" name="message" rows="6" [attr.maxlength]="max"
                  [attr.aria-invalid]="error() ? 'true' : null" aria-describedby="support-count"
                  [ngModel]="message()" (ngModelChange)="message.set($event); changed()"></textarea>
        <small id="support-count" class="counter">{{ message().length }} de {{ max }} caracteres</small>
      </div>

      @if (!sync.online()) {
        <p class="notice" role="status">Sem internet agora. A mensagem fica guardada neste aparelho; envie quando a conexão voltar.</p>
      }
      @if (error(); as e) { <p class="error" role="alert">{{ e }}</p> }
      <button type="submit" class="button wide" [disabled]="busy() || !sync.online()">
        {{ busy() ? 'Enviando…' : 'Enviar mensagem' }}
      </button>
    </form>
  `,
})
export class HelpPage implements OnInit {
  protected readonly sync = inject(SyncService);
  private readonly support = inject(SupportService);
  private readonly ui = inject(UiService);
  protected readonly faq = FAQ;
  protected readonly categories = CATEGORIES;
  protected readonly max = SUPPORT_MAX_LENGTH;
  protected readonly category = signal<SupportCategory>('QUESTION');
  protected readonly message = signal('');
  protected readonly busy = signal(false);
  protected readonly error = signal('');

  async ngOnInit(): Promise<void> {
    const draft = await this.support.loadDraft();
    if (draft) {
      this.category.set(draft.category);
      this.message.set(draft.message);
    }
  }

  protected changed(): void {
    // The error goes away as soon as the text is long enough again.
    if (this.error() && this.message().trim().length >= SUPPORT_MIN_LENGTH) this.error.set('');
    this.saveDraft();
  }

  protected saveDraft(): void {
    this.support.saveDraft({ category: this.category(), message: this.message() });
  }

  protected async send(): Promise<void> {
    if (this.message().trim().length < SUPPORT_MIN_LENGTH) {
      this.error.set(`Escreva pelo menos ${SUPPORT_MIN_LENGTH} caracteres na mensagem.`);
      return;
    }
    this.busy.set(true);
    this.error.set('');
    try {
      await this.support.send({ category: this.category(), message: this.message() });
      this.message.set('');
      this.category.set('QUESTION');
      this.ui.showToast('Mensagem enviada. Obrigado!');
    } catch (e) {
      this.error.set(e instanceof ApiError && !e.offline
        ? e.message
        : 'Não deu para enviar agora. A mensagem continua aqui; tente de novo quando a internet voltar.');
    } finally {
      this.busy.set(false);
    }
  }
}
