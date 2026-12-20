import { ApplicationConfig, inject, provideAppInitializer, provideBrowserGlobalErrorListeners } from '@angular/core';
import { provideRouter, withComponentInputBinding, withHashLocation } from '@angular/router';
import { routes } from './app.routes';
import { SessionService } from './core/session.service';

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    // Hash URLs (#/places, #/feed…) keep the old links, the manifest start_url and the offline shell working.
    provideRouter(routes, withHashLocation(), withComponentInputBinding()),
    provideAppInitializer(() => inject(SessionService).start()),
  ],
};
