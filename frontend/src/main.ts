import { bootstrapApplication } from '@angular/platform-browser';
import { appConfig } from './app/app.config';
import { App } from './app/app';
import { applyTheme } from './app/core/theme.service';

// Applies the saved theme before the first render (the CSP blocks an inline script in index.html).
applyTheme();

bootstrapApplication(App, appConfig)
  .catch((err) => console.error(err));
