import { Injectable, signal } from '@angular/core';
import { tamilExtra } from './tamil';

const tamil: Record<string, string> = {
  Dashboard: '\u0bae\u0bc1\u0b95\u0baa\u0bcd\u0baa\u0bc1',
  Groups: '\u0b95\u0bc1\u0bb4\u0bc1\u0b95\u0bcd\u0b95\u0bb3\u0bcd',
  Members: '\u0b89\u0bb1\u0bc1\u0baa\u0bcd\u0baa\u0bbf\u0ba9\u0bb0\u0bcd\u0b95\u0bb3\u0bcd',
  Loans: '\u0b95\u0b9f\u0ba9\u0bcd\u0b95\u0bb3\u0bcd',
  Payments: '\u0ba4\u0bc6\u0bbe\u0b95\u0bc8\u0b95\u0bb3\u0bcd',
  Notifications: '\u0b85\u0bb1\u0bbf\u0bb5\u0bbf\u0baa\u0bcd\u0baa\u0bc1\u0b95\u0bb3\u0bcd',
  Reports: '\u0b85\u0bb1\u0bbf\u0b95\u0bcd\u0b95\u0bc8\u0b95\u0bb3\u0bcd',
  Geography: '\u0baa\u0b95\u0bc1\u0ba4\u0bbf\u0b95\u0bb3\u0bcd',
  Banks: '\u0bb5\u0b99\u0bcd\u0b95\u0bbf\u0b95\u0bb3\u0bcd',
  Users: '\u0baa\u0baf\u0ba9\u0bb0\u0bcd\u0b95\u0bb3\u0bcd',
  Roles: '\u0baa\u0b99\u0bcd\u0b95\u0bc1\u0b95\u0bb3\u0bcd',
  'Sign in': '\u0b89\u0bb3\u0bcd\u0ba8\u0bc1\u0bb4\u0bc8',
  'Sign out': '\u0bb5\u0bc6\u0bb3\u0bbf\u0baf\u0bc7\u0bb1\u0bc1',
  Login: '\u0baa\u0baf\u0ba9\u0bb0\u0bcd \u0baa\u0bc6\u0baf\u0bb0\u0bcd',
  Password: '\u0b95\u0b9f\u0bb5\u0bc1\u0b9a\u0bcd\u0b9a\u0bca\u0bb2\u0bcd',
  Search: '\u0ba4\u0bc7\u0b9f\u0bc1',
  Refresh: '\u0baa\u0bc1\u0ba4\u0bc1\u0baa\u0bcd\u0baa\u0bbf',
  Save: '\u0b9a\u0bc7\u0bae\u0bbf',
  Cancel: '\u0bb0\u0ba4\u0bcd\u0ba4\u0bc1',
  Previous: '\u0bae\u0bc1\u0ba8\u0bcd\u0ba4\u0bc8\u0baf',
  Next: '\u0b85\u0b9f\u0bc1\u0ba4\u0bcd\u0ba4',
  Open: '\u0ba4\u0bbf\u0bb1',
  Name: '\u0baa\u0bc6\u0baf\u0bb0\u0bcd',
  Code: '\u0b95\u0bc1\u0bb1\u0bbf\u0baf\u0bc0\u0b9f\u0bc1',
  Status: '\u0ba8\u0bbf\u0bb2\u0bc8',
  Reason: '\u0b95\u0bbe\u0bb0\u0ba3\u0bae\u0bcd',
  Amount: '\u0ba4\u0bca\u0b95\u0bc8',
  'Payment date': '\u0b9a\u0bc6\u0bb2\u0bc1\u0ba4\u0bcd\u0ba4\u0bbf\u0baf \u0ba8\u0bbe\u0bb3\u0bcd',
  Online: '\u0b87\u0ba3\u0bc8\u0baf\u0ba4\u0bcd\u0ba4\u0bbf\u0bb2\u0bcd',
  Offline: '\u0b87\u0ba3\u0bc8\u0baa\u0bcd\u0baa\u0bc1 \u0b87\u0bb2\u0bcd\u0bb2\u0bc8',
  'No records found':
    '\u0baa\u0ba4\u0bbf\u0bb5\u0bc1\u0b95\u0bb3\u0bcd \u0b87\u0bb2\u0bcd\u0bb2\u0bc8',
};

const tamilLookup = new Map(
  Object.entries({ ...tamil, ...tamilExtra }).map(([key, value]) => [key.toLowerCase(), value]),
);

@Injectable({ providedIn: 'root' })
export class Preferences {
  readonly locale = signal<'en' | 'ta'>(this.read('locale') === 'ta' ? 'ta' : 'en');
  readonly dark = signal(this.read('theme') === 'dark');
  readonly online = signal(navigator.onLine);
  constructor() {
    this.apply();
    window.addEventListener('online', () => this.online.set(true));
    window.addEventListener('offline', () => this.online.set(false));
  }
  t(text: string) {
    return this.locale() === 'ta' ? (tamilLookup.get(text.toLowerCase()) ?? text) : text;
  }
  toggleLanguage() {
    this.locale.update((v) => (v === 'en' ? 'ta' : 'en'));
    this.apply();
  }
  toggleTheme() {
    this.dark.update((v) => !v);
    this.apply();
  }
  private read(key: string) {
    try {
      return localStorage.getItem('namma-shg.' + key);
    } catch {
      return null;
    }
  }
  private apply() {
    document.documentElement.lang = this.locale();
    document.documentElement.dataset['theme'] = this.dark() ? 'dark' : 'light';
    try {
      localStorage.setItem('namma-shg.locale', this.locale());
      localStorage.setItem('namma-shg.theme', this.dark() ? 'dark' : 'light');
    } catch {
      /* Device preferences are optional. */
    }
  }
}
