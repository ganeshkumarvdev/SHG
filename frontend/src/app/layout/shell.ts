import { Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatDialog } from '@angular/material/dialog';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { Api, Data, Session, problem } from '../core/api';
import { Preferences } from '../core/preferences';
import { SwUpdate } from '@angular/service-worker';

@Component({
  imports: [RouterLink, RouterLinkActive, RouterOutlet],
  template: `
    <a class="skip-link" href="#main">{{ p.t('Skip to content') }}</a>
    <aside class="sidebar" [class.mobile-open]="menu()">
      <a class="brand" routerLink="/dashboard" (click)="menu.set(false)"
        ><img
          [src]="
            p.dark() ? '/branding/namma-shg-wordmark-dark.svg' : '/branding/namma-shg-wordmark.svg'
          "
          alt="NammaSHG"
          width="196"
          height="56"
      /></a>
      <p class="nav-label">{{ p.t('Workspace') }}</p>
      <nav aria-label="Main navigation">
        @for (item of navigation(); track item.path) {
          <a [routerLink]="item.path" routerLinkActive="active" (click)="menu.set(false)"
            ><svg viewBox="0 0 24 24" aria-hidden="true"><path [attr.d]="item.icon" /></svg
            >{{ p.t(item.label) }}</a
          >
        }
      </nav>
      <div class="sidebar-footer">
        <p>{{ session.user()?.login }}</p>
        @if (installPrompt()) {
          <button (click)="install()">{{ p.t('Install app') }}</button>
        }
        <a routerLink="/change-password">{{ p.t('Change password') }}</a
        ><button (click)="logout()">{{ p.t('Sign out') }}</button>
      </div>
    </aside>
    <div class="app-body">
      <header class="topbar">
        <button class="menu-button" [attr.aria-expanded]="menu()" (click)="menu.update(toggle)">
          {{ p.t('Menu') }}
        </button>
        <p>{{ p.t('SHG Management & Loan Monitoring') }}</p>
        <div class="topbar-controls">
          <span class="connection" [class.offline]="!p.online()">{{
            p.t(p.online() ? 'Online' : 'Offline')
          }}</span
          ><button (click)="p.toggleLanguage()" aria-label="Switch language">
            {{ p.locale() === 'en' ? 'தமிழ்' : 'English' }}</button
          ><button
            (click)="p.toggleTheme()"
            [attr.aria-label]="p.dark() ? 'Use light mode' : 'Use dark mode'"
          >
            {{ p.dark() ? 'Light' : 'Dark' }}</button
          ><a routerLink="/work/notifications" aria-label="Notifications"
            >{{ p.t('Notifications') }}
            @if (unread()) {
              <span class="badge">{{ unread() }}</span>
            }
          </a>
        </div>
      </header>
      @if (!p.online()) {
        <p class="offline-banner" role="status">
          {{
            p.t(
              'You are offline. Connect to view current records or make changes. Financial actions are not queued.'
            )
          }}
        </p>
      }
      @if (update()) {
        <div class="notice">
          {{ p.t('An update is available. Finish your current work, then reload.') }}
          <button (click)="reload()">{{ p.t('Reload') }}</button>
        </div>
      }
      @if (error()) {
        <p role="alert" class="error">{{ error() }}</p>
      }
      <main id="main" tabindex="-1"><router-outlet /></main>
      <footer class="app-footer">
        NammaSHG<span>{{ p.t('Online workspace') }}</span>
      </footer>
    </div>
    <nav class="mobile-nav" aria-label="Mobile navigation">
      <a routerLink="/dashboard" routerLinkActive="active">{{ p.t('Dashboard') }}</a>
      @if (session.can('GROUP_VIEW')) {
        <a routerLink="/work/groups" routerLinkActive="active">{{ p.t('Groups') }}</a>
      }
      @if (session.can('LOAN_VIEW')) {
        <a routerLink="/work/loans" routerLinkActive="active">{{ p.t('Loans') }}</a>
      }
      @if (session.can('REPAYMENT_VIEW')) {
        <a routerLink="/work/payments" routerLinkActive="active">{{ p.t('Payments') }}</a>
      }
      <button (click)="menu.update(toggle)">{{ p.t('More') }}</button>
    </nav>
  `,
})
export class Shell {
  session = inject(Session);
  p = inject(Preferences);
  private api = inject(Api);
  private router = inject(Router);
  private sw = inject(SwUpdate);
  menu = signal(false);
  unread = signal(0);
  error = signal('');
  update = signal(false);
  toggle = (value: boolean) => !value;
  installPrompt = signal<(Event & { prompt(): Promise<void> }) | null>(null);
  private items = [
    {
      label: 'Dashboard',
      path: '/dashboard',
      icon: 'M3 3h7v7H3zM14 3h7v7h-7zM3 14h7v7H3zM14 14h7v7h-7z',
    },
    {
      label: 'Groups',
      path: '/work/groups',
      permission: 'GROUP_VIEW',
      icon: 'M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2M9 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8M22 21v-2a4 4 0 0 0-3-4M16 3a4 4 0 0 1 0 8',
    },
    {
      label: 'Members',
      path: '/work/members',
      permission: 'MEMBER_VIEW',
      icon: 'M20 21v-2a7 7 0 0 0-14 0v2M13 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8',
    },
    {
      label: 'Loans',
      path: '/work/loans',
      permission: 'LOAN_VIEW',
      icon: 'M4 21h16M4 10h16M3 7l9-4 9 4M6 10v8M12 10v8M18 10v8',
    },
    {
      label: 'Payments',
      path: '/work/payments',
      permission: 'REPAYMENT_VIEW',
      icon: 'M4 4h16v16H4zM4 9h16M8 15h4',
    },
    {
      label: 'Verification',
      path: '/work/verification',
      permission: 'REPAYMENT_VERIFY',
      icon: 'M9 3H4v18h16V3h-5M9 2h6v4H9zM8 13l3 3 5-6',
    },
    {
      label: 'Final approvals',
      path: '/work/approvals',
      permission: 'REPAYMENT_APPROVE',
      organization: true,
      icon: 'M12 3l8 3v6c0 5-8 9-8 9s-8-4-8-9V6zM8 12l3 3 5-5',
    },
    {
      label: 'Loan report',
      path: '/work/report-loans',
      permission: 'REPORT_VIEW',
      icon: 'M4 21h16M6 17V9M12 17V3M18 17v-5',
    },
    {
      label: 'Payment report',
      path: '/work/report-payments',
      permission: 'REPORT_VIEW',
      icon: 'M4 3h16v18H4zM8 8h8M8 12h8M8 16h5',
    },
    {
      label: 'Banks',
      path: '/work/banks',
      permission: 'LOAN_VIEW',
      icon: 'M4 21h16M4 10h16M3 7l9-4 9 4M6 10v8M12 10v8M18 10v8',
    },
    {
      label: 'Geography',
      path: '/work/geography',
      permission: 'GROUP_VIEW',
      icon: 'M20 10c0 6-8 11-8 11S4 16 4 10a8 8 0 1 1 16 0M15 10a3 3 0 1 0-6 0 3 3 0 0 0 6 0',
    },
    {
      label: 'Users',
      path: '/work/users',
      permission: 'USER_MANAGE',
      organization: true,
      icon: 'M20 21v-2a7 7 0 0 0-14 0v2M13 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8',
    },
    {
      label: 'Roles',
      path: '/work/roles',
      permission: 'ROLE_MANAGE',
      organization: true,
      icon: 'M12 3l8 3v6c0 5-8 9-8 9s-8-4-8-9V6z',
    },
  ];
  navigation() {
    return this.items.filter(
      (i) =>
        !i.permission ||
        this.session.can(i.permission, i.organization) ||
        (i.label === 'Banks' && this.session.can('BANK_MANAGE', true)) ||
        (i.label === 'Geography' && this.session.can('GEOGRAPHY_MANAGE', true)),
    );
  }
  constructor() {
    const destroy = inject(DestroyRef);
    const dialogs = inject(MatDialog);
    const installHandler = (event: Event) => {
      event.preventDefault();
      this.installPrompt.set(event as Event & { prompt(): Promise<void> });
    };
    window.addEventListener('beforeinstallprompt', installHandler);
    destroy.onDestroy(() => {
      window.removeEventListener('beforeinstallprompt', installHandler);
      dialogs.closeAll();
    });
    void this.api
      .get<Data>('/dashboard/notification-summary')
      .then((d) => this.unread.set(Number(d['unreadNotifications'])))
      .catch(() => {});
    if (this.sw.isEnabled)
      this.sw.versionUpdates.pipe(takeUntilDestroyed(destroy)).subscribe((event) => {
        if (event.type === 'VERSION_READY') this.update.set(true);
      });
  }
  reload() {
    if (window.confirm('Reload now? Unsaved entries will be lost.')) location.reload();
  }
  async install() {
    await this.installPrompt()?.prompt();
    this.installPrompt.set(null);
  }
  async logout() {
    try {
      await this.session.logout();
      await this.router.navigateByUrl('/login');
    } catch (error) {
      this.error.set(problem(error));
    }
  }
}
