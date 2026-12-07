import { inject } from '@angular/core';
import { CanActivateFn, Routes, Router } from '@angular/router';
import { Session } from './core/api';
const authenticated: CanActivateFn = async () => {
  const session = inject(Session);
  const router = inject(Router);
  try {
    if (!session.ready()) await session.restore();
  } catch {
    return router.parseUrl('/login');
  }
  if (!session.user()) return router.parseUrl('/login');
  return session.user()?.passwordChangeRequired ? router.parseUrl('/change-password') : true;
};
const passwordChange: CanActivateFn = async () => {
  const session = inject(Session);
  const router = inject(Router);
  try {
    if (!session.ready()) await session.restore();
  } catch {
    return router.parseUrl('/login');
  }
  return session.user() ? true : router.parseUrl('/login');
};
const signedOut: CanActivateFn = async () => {
  const session = inject(Session);
  const router = inject(Router);
  try {
    // Check the browser cookie even when this tab has no in-memory identity.
    await session.restore();
  } catch {
    return true;
  }
  if (!session.user()) return true;
  return router.parseUrl(
    session.user()?.passwordChangeRequired ? '/change-password' : '/dashboard',
  );
};
export const routes: Routes = [
  {
    path: 'login',
    canActivate: [signedOut],
    data: { mode: 'login' },
    loadComponent: () =>
      import('./features/authentication/authentication').then((m) => m.Authentication),
  },
  {
    path: 'reset-password',
    data: { mode: 'reset-password' },
    loadComponent: () =>
      import('./features/authentication/authentication').then((m) => m.Authentication),
  },
  {
    path: 'change-password',
    canActivate: [passwordChange],
    data: { mode: 'change-password' },
    loadComponent: () =>
      import('./features/authentication/authentication').then((m) => m.Authentication),
  },
  {
    path: '',
    canActivate: [authenticated],
    loadComponent: () => import('./layout/shell').then((m) => m.Shell),
    children: [
      {
        path: 'dashboard',
        loadComponent: () => import('./features/dashboard/dashboard').then((m) => m.Dashboard),
      },
      {
        path: 'work/:resource',
        loadComponent: () => import('./features/workspace/workspace').then((m) => m.Workspace),
      },
      { path: '', pathMatch: 'full', redirectTo: 'dashboard' },
    ],
  },
  { path: '**', redirectTo: 'dashboard' },
];
