import { ChangeDetectionStrategy, Component, ElementRef, computed, effect, inject, signal, viewChild } from '@angular/core';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter } from 'rxjs';
import { buildVersion } from './core/build-info';
import { NewsService } from './core/news.service';
import { PushService } from './core/push.service';
import { AchievementsService } from './core/achievements.service';
import { SessionService } from './core/session.service';
import { SyncService } from './core/sync.service';
import { UiService } from './core/ui.service';
import { Avatar } from './shared/avatar';
import { Icon } from './shared/icon';
import { Logo } from './shared/logo';

@Component({
  selector: 'app-root',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, Icon, Avatar, Logo],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './app.html',
})
export class App {
  protected readonly onChallenges = signal(false);
  protected readonly session = inject(SessionService);
  protected readonly syncService = inject(SyncService);
  protected readonly ui = inject(UiService);
  protected readonly news = inject(NewsService);
  protected readonly buildVersion = buildVersion;
  private readonly dialog = viewChild<ElementRef<HTMLDialogElement>>('dialog');
  private readonly main = viewChild.required<ElementRef<HTMLElement>>('main');

  /** Sync state in words; empty when everything is sent (the top bar stays clean, like the reference). */
  protected readonly status = computed(() => {
    const pending = this.syncService.pending();
    if (!this.syncService.online()) return pending ? `Offline · ${pending} pendente(s)` : 'Offline';
    if (this.syncService.syncing()) return 'Enviando…';
    return pending ? `${pending} pendente(s) · enviar` : '';
  });

  constructor() {
    effect(() => {
      const d = this.dialog()?.nativeElement;
      if (!d) return;
      if (this.ui.confirmation() && !d.open) {
        d.returnValue = '';
        d.showModal();
      }
      if (!this.ui.confirmation() && d.open) d.close();
    });
    // Focus the content after each navigation, for keyboard and screen reader users.
    const router = inject(Router);
    router.events.pipe(filter((e) => e instanceof NavigationEnd)).subscribe(() => {
      this.onChallenges.set(router.url.startsWith('/challenges')); // group challenges live under the Friends tab
      window.scrollTo(0, 0);
      this.main().nativeElement.focus({ preventScroll: true });
    });
    if ('serviceWorker' in navigator) this.watchForUpdates();
    inject(PushService); // keeps this device's notifications linked to the account in use
    inject(AchievementsService); // celebrates a new achievement after a sync
  }

  /**
   * A new version installs in the background and takes over the page, but the screen keeps running the old code.
   * Reload into it: right away on the login screens (nothing to lose), otherwise at the next screen change so a form
   * being filled is not lost. Also checks for a new version whenever the app comes back to the foreground, since a
   * PWA on the phone is often resumed instead of reopened.
   */
  private watchForUpdates(): void {
    const sw = navigator.serviceWorker;
    const hadController = !!sw.controller;
    let updateReady = false;
    const router = inject(Router);
    sw.register('/sw.js')
      .then((reg) => document.addEventListener('visibilitychange', () => {
        if (document.visibilityState === 'visible') reg.update().catch(() => undefined);
      }))
      .catch((e) => console.warn('Service worker not registered', e));
    // A tapped notification asks the open app to show its place.
    sw.addEventListener('message', (ev) => {
      const url = ev.data?.type === 'open' ? ev.data.url : null;
      if (typeof url === 'string' && /^\/[A-Za-z0-9/_-]{0,200}$/.test(url)) router.navigateByUrl(url);
    });
    sw.addEventListener('controllerchange', () => {
      if (!hadController || updateReady) return; // first install: the page already runs the newest code
      updateReady = true;
      if (/^\/(login|signup)\b/.test(router.url)) location.reload();
    });
    router.events.pipe(filter((e) => e instanceof NavigationEnd)).subscribe(() => {
      if (updateReady) location.reload();
    });
  }

  protected closeDialog(value: string): void {
    this.ui.answerConfirmation(value === 'yes');
  }
}
