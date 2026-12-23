import { inject } from '@angular/core';
import { CanActivateFn, Router, Routes } from '@angular/router';
import { SessionService } from './core/session.service';
import { AccountPage } from './pages/account';
import { AccountEditPage } from './pages/account-edit';
import { AchievementsPage } from './pages/achievements';
import { RecapPage } from './pages/recap';
import { ChallengesPage } from './pages/challenges';
import { ChallengeFormPage } from './pages/challenge-form';
import { ChallengePage } from './pages/challenge';
import { ExplorePage } from './pages/explore';
import { FeedPage } from './pages/feed';
import { HelpPage } from './pages/help';
import { LoginPage } from './pages/login';
import { PlaceDetailPage } from './pages/place-detail';
import { PlaceFormPage } from './pages/place-form';
import { PlacesPage } from './pages/places';
import { RoadPage } from './pages/road';
import { TripPage } from './pages/trip';
import { WelcomePage } from './pages/welcome';

const signedIn: CanActivateFn = () => !!inject(SessionService).me() || inject(Router).parseUrl('/login');
/** Signed in and past the welcome screens: a new account sees them first. */
const ready: CanActivateFn = () => {
  const session = inject(SessionService);
  if (!session.me()) return inject(Router).parseUrl('/login');
  return !session.needsOnboarding() || inject(Router).parseUrl('/welcome');
};
const signedOut: CanActivateFn = () => !inject(SessionService).me() || inject(Router).parseUrl('/places');

// Routes are loaded eagerly on purpose: one bundle listed in index.html, so the service worker caches all of it.
export const routes: Routes = [
  { path: 'login', component: LoginPage, canActivate: [signedOut], data: { mode: 'login' } },
  { path: 'signup', component: LoginPage, canActivate: [signedOut], data: { mode: 'signup' } },
  { path: 'places', component: PlacesPage, canActivate: [ready] },
  { path: 'new', component: PlaceFormPage, canActivate: [ready] },
  { path: 'edit/:id', component: PlaceFormPage, canActivate: [ready] },
  { path: 'place/:id', component: PlaceDetailPage, canActivate: [ready] },
  { path: 'feed', component: FeedPage, canActivate: [ready] },
  { path: 'explore', component: ExplorePage, canActivate: [ready] },
  { path: 'trip/:id', component: TripPage, canActivate: [ready] },
  { path: 'trip/:id/road', component: RoadPage, canActivate: [ready] },
  { path: 'account', component: AccountPage, canActivate: [ready] },
  { path: 'account/edit', component: AccountEditPage, canActivate: [ready] },
  { path: 'account/achievements', component: AchievementsPage, canActivate: [ready] },
  { path: 'account/recap', component: RecapPage, canActivate: [ready] },
  { path: 'challenges', component: ChallengesPage, canActivate: [ready] },
  { path: 'challenges/new', component: ChallengeFormPage, canActivate: [ready] },
  { path: 'challenges/:id', component: ChallengePage, canActivate: [ready] },
  { path: 'help', component: HelpPage, canActivate: [ready] },
  { path: 'welcome', component: WelcomePage, canActivate: [signedIn] },
  { path: '**', redirectTo: 'places' },
];
