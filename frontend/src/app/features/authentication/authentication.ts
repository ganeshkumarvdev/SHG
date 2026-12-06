import { Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Api, Session, problem } from '../../core/api';
import { Preferences } from '../../core/preferences';

@Component({
  imports: [ReactiveFormsModule, RouterLink],
  template: `
    <main class="auth-page">
      <section class="auth-intro">
        <img src="/branding/namma-shg-wordmark.svg" alt="NammaSHG" width="310" height="88" />
        <h1>{{ p.t('Your group. Your progress.') }}</h1>
        <p>{{ p.t('Manage SHG groups, bank loans and payment records in one place.') }}</p>
        <div class="auth-rule"></div>
        <p>{{ p.t('Payment evidence. Independent verification. Admin approval.') }}</p>
      </section>
      <section class="auth-panel">
        <div class="auth-controls">
          <button (click)="p.toggleLanguage()">
            {{ p.locale() === 'en' ? 'தமிழ்' : 'English' }}</button
          ><button (click)="p.toggleTheme()">{{ p.dark() ? 'Light mode' : 'Dark mode' }}</button>
        </div>
        <form [formGroup]="form" (ngSubmit)="submit()">
          <p class="breadcrumb">NammaSHG</p>
          <h2>
            {{
              p.t(
                mode === 'change-password'
                  ? 'Change password'
                  : mode === 'reset-password'
                    ? 'Reset password'
                    : 'Sign in'
              )
            }}
          </h2>
          @if (message()) {
            <p role="status" class="notice">{{ message() }}</p>
          }
          @if (error()) {
            <p role="alert" class="error">{{ error() }}</p>
          }
          @if (mode === 'login') {
            <label for="login"
              >{{ p.t('Login')
              }}<input
                id="login"
                formControlName="login"
                autocomplete="username"
                maxlength="150"
                required
            /></label>
            <label for="password"
              >{{ p.t('Password')
              }}<input
                id="password"
                formControlName="password"
                type="password"
                autocomplete="current-password"
                maxlength="200"
                required
            /></label>
          } @else {
            @if (mode === 'change-password') {
              <label for="current"
                >{{ p.t('Current password')
                }}<input
                  id="current"
                  formControlName="password"
                  type="password"
                  autocomplete="current-password"
                  required
              /></label>
            } @else {
              <label for="token"
                >{{ p.t('Reset token')
                }}<input
                  id="token"
                  formControlName="token"
                  autocomplete="off"
                  maxlength="128"
                  required
              /></label>
            }
            <label for="new"
              >{{ p.t('New password')
              }}<input
                id="new"
                formControlName="newPassword"
                type="password"
                autocomplete="new-password"
                required
            /></label>
            <label for="confirm"
              >{{ p.t('Confirm new password')
              }}<input
                id="confirm"
                formControlName="confirmPassword"
                type="password"
                autocomplete="new-password"
                required
            /></label>
            <p class="hint">
              {{ p.t('Use at least 12 characters and no more than 72 UTF-8 bytes.') }}
            </p>
          }
          <button class="primary" type="submit" [disabled]="busy() || !p.online()">
            {{ p.t(busy() ? 'Please wait…' : mode === 'login' ? 'Sign in' : 'Save password') }}
          </button>
          @if (mode === 'login') {
            <a routerLink="/reset-password">{{ p.t('Have a reset token?') }}</a>
          } @else {
            <a routerLink="/login">{{ p.t('Back to sign in') }}</a>
          }
          <p class="hint">
            {{
              p.t(
                'Online access is required. Contact your administrator if you need account assistance.'
              )
            }}
          </p>
        </form>
      </section>
    </main>
  `,
})
export class Authentication {
  private session = inject(Session);
  private api = inject(Api);
  private router = inject(Router);
  p = inject(Preferences);
  mode = inject(ActivatedRoute).snapshot.data['mode'] as string;
  busy = signal(false);
  error = signal('');
  message = signal('');
  form = new FormGroup({
    login: new FormControl('', { nonNullable: true }),
    password: new FormControl('', { nonNullable: true }),
    token: new FormControl('', { nonNullable: true }),
    newPassword: new FormControl('', { nonNullable: true }),
    confirmPassword: new FormControl('', { nonNullable: true }),
  });
  constructor() {
    if (this.router.currentNavigation()?.extras.state?.['passwordChanged'])
      this.message.set('Password changed. Sign in with your new password.');
    for (const name of this.mode === 'login'
      ? ['login', 'password']
      : this.mode === 'change-password'
        ? ['password', 'newPassword', 'confirmPassword']
        : ['token', 'newPassword', 'confirmPassword'])
      this.form.get(name)?.addValidators(Validators.required);
  }
  async submit() {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.busy()) {
      this.error.set('Complete all required fields.');
      return;
    }
    this.error.set('');
    this.busy.set(true);
    const value = this.form.getRawValue();
    try {
      if (this.mode === 'login') {
        await this.session.login(value.login, value.password);
        this.form.reset();
        await this.router.navigateByUrl(
          this.session.user()?.passwordChangeRequired ? '/change-password' : '/dashboard',
        );
      } else {
        if (value.newPassword !== value.confirmPassword)
          throw new Error('The new passwords do not match.');
        if (
          [...value.newPassword].length < 12 ||
          new TextEncoder().encode(value.newPassword).length > 72
        )
          throw new Error('Use at least 12 characters and no more than 72 UTF-8 bytes.');
        await this.api.send(
          'POST',
          this.mode === 'change-password' ? '/auth/password-changes' : '/auth/password-resets',
          this.mode === 'change-password'
            ? { currentPassword: value.password, newPassword: value.newPassword }
            : { token: value.token, newPassword: value.newPassword },
        );
        this.session.clear();
        this.form.reset();
        await this.session.token();
        await this.router.navigate(['/login'], { state: { passwordChanged: true } });
      }
    } catch (error) {
      this.error.set(problem(error));
      this.form.controls.password.reset();
    } finally {
      this.busy.set(false);
    }
  }
}
