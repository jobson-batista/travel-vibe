import { inject } from '@angular/core';
import { CanActivateFn, Router, Routes } from '@angular/router';
import { SessionService } from './core/session.service';
import { AccountPage } from './pages/account';
import { AccountEditPage } from './pages/account-edit';
import { ExplorePage } from './pages/explore';
import { FeedPage } from './pages/feed';
import { LoginPage } from './pages/login';
import { PlaceDetailPage } from './pages/place-detail';
import { PlaceFormPage } from './pages/place-form';
import { PlacesPage } from './pages/places';
import { TripPage } from './pages/trip';

const signedIn: CanActivateFn = () => !!inject(SessionService).me() || inject(Router).parseUrl('/login');
const signedOut: CanActivateFn = () => !inject(SessionService).me() || inject(Router).parseUrl('/places');

// Routes are loaded eagerly on purpose: one bundle listed in index.html, so the service worker caches all of it.
export const routes: Routes = [
  { path: 'login', component: LoginPage, canActivate: [signedOut], data: { mode: 'login' } },
  { path: 'signup', component: LoginPage, canActivate: [signedOut], data: { mode: 'signup' } },
  { path: 'places', component: PlacesPage, canActivate: [signedIn] },
  { path: 'new', component: PlaceFormPage, canActivate: [signedIn] },
  { path: 'edit/:id', component: PlaceFormPage, canActivate: [signedIn] },
  { path: 'place/:id', component: PlaceDetailPage, canActivate: [signedIn] },
  { path: 'feed', component: FeedPage, canActivate: [signedIn] },
  { path: 'explore', component: ExplorePage, canActivate: [signedIn] },
  { path: 'trip/:id', component: TripPage, canActivate: [signedIn] },
  { path: 'account', component: AccountPage, canActivate: [signedIn] },
  { path: 'account/edit', component: AccountEditPage, canActivate: [signedIn] },
  { path: '**', redirectTo: 'places' },
];
