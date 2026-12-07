import { HttpClient, HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { Injectable, inject, signal } from '@angular/core';
import { firstValueFrom, tap } from 'rxjs';
import { Router } from '@angular/router';

export type Data = Record<string, unknown>;
export interface Page<T = Data> {
  items: T[];
  page: number;
  size: number;
  totalElements: number;
}
export interface Identity {
  id: string;
  login: string;
  passwordChangeRequired: boolean;
}
export interface Grant {
  permission: string;
  scopeKind: string;
  scopeId: string | null;
  includeDescendants: boolean;
  validUntil: string | null;
}

@Injectable({ providedIn: 'root' })
export class Session {
  private http = inject(HttpClient);
  readonly user = signal<Identity | null>(null);
  readonly grants = signal<Grant[]>([]);
  readonly ready = signal(false);
  csrf: { headerName: string; token: string } | null = null;
  async token() {
    this.csrf = await firstValueFrom(
      this.http.get<{ headerName: string; token: string }>('/api/v1/auth/csrf'),
    );
  }
  async restore() {
    try {
      await this.token();
      await this.refresh();
    } catch (error) {
      if (!(error instanceof HttpErrorResponse && error.status === 401)) throw error;
      this.clear();
    } finally {
      this.ready.set(true);
    }
  }
  async refresh() {
    const user = await firstValueFrom(this.http.get<Identity>('/api/v1/auth/me'));
    this.user.set(user);
    if (!user.passwordChangeRequired) {
      const result = await firstValueFrom(
        this.http.get<{ grants: Grant[] }>('/api/v1/auth/capabilities'),
      );
      this.grants.set(result.grants);
    } else this.grants.set([]);
  }
  async login(login: string, password: string) {
    await this.token();
    await firstValueFrom(this.http.post<Identity>('/api/v1/auth/login', { login, password }));
    await this.token();
    await this.refresh();
  }
  async logout() {
    await firstValueFrom(this.http.post('/api/v1/auth/logout', {}));
    this.clear();
    await this.token();
  }
  clear() {
    this.user.set(null);
    this.grants.set([]);
    this.csrf = null;
  }
  can(permission: string, organization = false) {
    return this.grants().some(
      (g) =>
        g.permission === permission &&
        (!organization || g.scopeKind === 'ORGANIZATION') &&
        (!g.validUntil || Date.parse(g.validUntil) > Date.now()),
    );
  }
}

export const sessionInterceptor: HttpInterceptorFn = (request, next) => {
  const session = inject(Session);
  const router = inject(Router);
  if (!request.url.startsWith('/api/v1/')) return next(request);
  const token = session.csrf;
  if (!['GET', 'HEAD', 'OPTIONS'].includes(request.method) && token) {
    request = request.clone({ setHeaders: { [token.headerName]: token.token } });
  }
  return next(request.clone({ withCredentials: true })).pipe(
    tap({
      error: (error) => {
        const passwordCheck =
          error instanceof HttpErrorResponse &&
          error.error?.code === 'AUTHENTICATION_FAILED' &&
          request.method === 'POST' &&
          (request.url === '/api/v1/auth/password-changes' ||
            /^\/api\/v1\/users\/[^/]+\/password-reset-grants(?:\/[^/]+\/revocation)?$/.test(
              request.url,
            ));
        if (
          error instanceof HttpErrorResponse &&
          error.status === 401 &&
          !passwordCheck &&
          !['/api/v1/auth/login', '/api/v1/auth/me', '/api/v1/auth/password-resets'].includes(
            request.url,
          )
        ) {
          session.clear();
          void router.navigateByUrl('/login');
        }
      },
    }),
  );
};

@Injectable({ providedIn: 'root' })
export class Api {
  private http = inject(HttpClient);
  private session = inject(Session);
  get<T = Data>(path: string) {
    return firstValueFrom(this.http.get<T>('/api/v1' + path));
  }
  blob(path: string) {
    return firstValueFrom(this.http.get('/api/v1' + path, { responseType: 'blob' }));
  }
  async send<T = Data>(method: string, path: string, body: unknown, key?: string) {
    if (!this.session.csrf) await this.session.token();
    return firstValueFrom(
      this.http.request<T>(method, '/api/v1' + path, {
        body,
        headers: key ? { 'Idempotency-Key': key } : {},
      }),
    );
  }
  async download(path: string, name: string, body?: unknown) {
    if (body !== undefined && !this.session.csrf) await this.session.token();
    const blob = await firstValueFrom(
      this.http.request(body === undefined ? 'GET' : 'POST', '/api/v1' + path, {
        body,
        responseType: 'blob',
      }),
    );
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = name;
    a.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  }
}

export function problem(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    if (
      error.error?.code === 'AUTHENTICATION_FAILED' &&
      error.url?.includes('/password-reset-grants')
    ) {
      return "Your current password could not be verified. Enter the current password of your signed-in account, not the target user's password. You are still signed in.";
    }
    const codes: Record<string, string> = {
      INVALID_VILLAGE:
        'Select an existing village. Add an area of type Village in Geography before creating a group.',
      EVIDENCE_SCAN_UNAVAILABLE:
        'Receipt scanning is unavailable. The file remains quarantined; try scanning again when the service returns.',
      PAYMENT_PROOF_REQUIRED:
        'Attach a receipt for the current revision and complete its security scan before submitting.',
      ALLOCATION_TOTAL_MISMATCH:
        'The bank allocations and unapplied amount must exactly equal the verified receipt amount.',
      ALLOCATION_EXCEEDS_SCHEDULE:
        'An allocation exceeds the bank-supplied installment amount. Review the bank instructions.',
      ADVANCE_INSTRUCTION_REQUIRED:
        'Explicitly confirm the advance-payment instruction for future installments.',
      BANK_ALLOCATION_CONFIRMATION_REQUIRED:
        'Confirm the exact bank allocation and any advance instruction before approving.',
      INDEPENDENT_ADMIN_REQUIRED: 'A different authorized Admin must make this decision.',
      INDEPENDENT_RECONCILER_REQUIRED:
        'A different authorized Admin must match this bank statement.',
      CLOSURE_INELIGIBLE:
        'This loan has unresolved closure blockers. Check eligibility and resolve them before requesting closure.',
      PASSWORD_CHANGE_REQUIRED: 'Change your temporary password before opening the workspace.',
    };
    const code =
      error.error && typeof error.error === 'object' ? (error.error as Data)['code'] : undefined;
    if (typeof code === 'string' && codes[code]) return codes[code];
    const messages: Record<number, string> = {
      0: 'Connection unavailable. Check your connection before trying again.',
      400: 'Check the entered details and required fields.',
      401: 'Your session has ended, or the credentials could not be verified. Sign in again.',
      403: 'You do not have permission for this action, or independence requirements are not met.',
      404: 'This record is unavailable in your assigned scope.',
      409: 'The record or workflow has changed. Refresh and review the latest version before continuing.',
      413: 'The file is too large. The maximum receipt size is 10 MB.',
      429: 'Too many attempts. Wait before trying again.',
      503: 'A required service is unavailable. Your action has not been confirmed.',
    };
    return (
      messages[error.status] ??
      'The action could not be confirmed. Refresh to check its status before retrying.'
    );
  }
  return error instanceof Error ? error.message : 'The action could not be completed.';
}

export function dateText(value: unknown, locale: 'en' | 'ta'): string {
  const text = String(value);
  if (!/^\d{4}-\d{2}-\d{2}$/.test(text)) return text;
  const date = new Date(text + 'T00:00:00Z');
  return Number.isNaN(date.valueOf())
    ? text
    : new Intl.DateTimeFormat(locale === 'ta' ? 'ta-IN' : 'en-IN', {
        day: '2-digit',
        month: 'short',
        year: 'numeric',
        timeZone: 'UTC',
      }).format(date);
}

export function money(value: unknown): string {
  if (value === null || value === undefined || value === '') return 'Not available';
  const text = String(value);
  if (!/^-?\d+(\.\d{1,2})?$/.test(text)) return text;
  const negative = text.startsWith('-');
  const [whole, fraction = ''] = text.replace('-', '').split('.');
  const last = whole.slice(-3),
    head = whole.slice(0, -3).replace(/\B(?=(\d{2})+(?!\d))/g, ',');
  return `${negative ? '-' : ''}\u20b9${head ? head + ',' : ''}${last}.${fraction.padEnd(2, '0')}`;
}

export function at(data: unknown, path: string): unknown {
  return path
    .split('.')
    .reduce<unknown>(
      (value, key) =>
        value !== null && typeof value === 'object' ? (value as Data)[key] : undefined,
      data,
    );
}
