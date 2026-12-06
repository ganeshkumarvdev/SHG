import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Api, Data, Page, Session, money, problem } from '../../core/api';
import { Preferences } from '../../core/preferences';

@Component({
  imports: [RouterLink],
  template: `
    <header class="page-heading">
      <div>
        <p class="breadcrumb">NammaSHG / {{ p.t('Dashboard') }}</p>
        <h1>{{ p.t('Dashboard') }}</h1>
        <p>{{ p.t('Your assigned groups and loan activity') }}</p>
      </div>
      <button (click)="load()" [disabled]="busy()">{{ p.t('Refresh') }}</button>
    </header>
    @if (error()) {
      <p role="alert" class="error">{{ error() }}</p>
    }
    @if (busy()) {
      <p role="status">{{ p.t('Loading current records…') }}</p>
    }
    @if (summary(); as s) {
      <section class="metrics" aria-label="Current scope summary">
        <article>
          <p>{{ p.t('Active groups') }}</p>
          <strong>{{ s['activeGroups'] }}</strong
          ><a routerLink="/work/groups">{{ p.t('View groups') }}</a>
        </article>
        <article>
          <p>{{ p.t('Active loans') }}</p>
          <strong>{{ s['activeLoans'] }}</strong
          ><a routerLink="/work/loans">{{ p.t('View loans') }}</a>
        </article>
        <article>
          <p>{{ p.t('Scheduled unpaid') }}</p>
          <strong class="amount">{{ amount(s['approvedScheduledUnpaidTotal']) }}</strong
          ><span>{{ p.t('Approved schedules only') }}</span>
        </article>
        <article>
          <p>{{ p.t('Overdue scheduled') }}</p>
          <strong class="amount">{{ amount(s['approvedOverdueScheduledTotal']) }}</strong
          ><span>{{ s['asOfDate'] }}</span>
        </article>
      </section>
      <section class="dashboard-grid">
        <article class="surface">
          <h2>{{ p.t('Payments requiring attention') }}</h2>
          <div class="work-row">
            <span>{{ p.t('Awaiting verification') }}</span
            ><strong>{{ s['pendingVerification'] }}</strong>
            @if (session.can('REPAYMENT_VERIFY')) {
              <a routerLink="/work/verification">{{ p.t('Open') }}</a>
            }
          </div>
          <div class="work-row">
            <span>{{ p.t('Awaiting Admin approval') }}</span
            ><strong>{{ s['pendingApproval'] }}</strong>
            @if (session.can('REPAYMENT_APPROVE', true)) {
              <a routerLink="/work/approvals">{{ p.t('Open') }}</a>
            }
          </div>
          <div class="work-row">
            <span>{{ p.t('Returned for correction') }}</span
            ><strong>{{ s['returnedForCorrection'] }}</strong
            ><a routerLink="/work/payments">{{ p.t('Open') }}</a>
          </div>
          <p class="hint">{{ p.t('Only approved payments affect the official ledger.') }}</p>
        </article>
        <article class="surface">
          <h2>{{ p.t('Receipt posting') }}</h2>
          <div class="work-row">
            <span>{{ p.t('Gross posted receipts') }}</span
            ><strong>{{ amount(s['grossPostedReceiptTotal']) }}</strong>
          </div>
          <div class="work-row">
            <span>{{ p.t('Reversed receipts') }}</span
            ><strong>{{ amount(s['reversedReceiptTotal']) }}</strong>
          </div>
          <div class="work-row">
            <span>{{ p.t('Net posted receipts') }}</span
            ><strong>{{ amount(s['netPostedReceiptTotal']) }}</strong>
          </div>
          <p class="hint">{{ p.t('These figures are not bank-certified balances.') }}</p>
        </article>
      </section>
    } @else if (!busy() && !session.can('REPORT_VIEW')) {
      <section class="surface">
        <h2>{{ p.t('Your workspace') }}</h2>
        <p>
          {{
            p.t('Open a module from the navigation to work with records in your assigned scope.')
          }}
        </p>
      </section>
    }
    @if (groups().length) {
      <section class="surface">
        <header class="section-heading">
          <h2>{{ p.t('Groups') }}</h2>
          <a routerLink="/work/groups">{{ p.t('View all') }}</a>
        </header>
        <div class="group-list">
          @for (group of groups(); track group['id']) {
            <a routerLink="/work/group-loans" [queryParams]="{ groupId: group['id'] }"
              ><span class="group-code">{{ group['code'] }}</span
              ><strong>{{ group['name'] }}</strong
              ><span class="status">{{ group['status'] }}</span></a
            >
          }
        </div>
      </section>
    }
    <section class="surface">
      <h2>{{ p.t('Payment workflow') }}</h2>
      <ol class="timeline">
        <li>{{ p.t('Draft and receipt') }}</li>
        <li>{{ p.t('Submit payment') }}</li>
        <li>{{ p.t('Independent verification') }}</li>
        <li>{{ p.t('Final Admin approval') }}</li>
      </ol>
    </section>
  `,
})
export class Dashboard {
  private api = inject(Api);
  session = inject(Session);
  p = inject(Preferences);
  summary = signal<Data | null>(null);
  groups = signal<Data[]>([]);
  error = signal('');
  busy = signal(false);
  amount = money;
  constructor() {
    void this.load();
  }
  async load() {
    this.busy.set(true);
    this.error.set('');
    this.summary.set(null);
    this.groups.set([]);
    const results = await Promise.allSettled([
      this.session.can('REPORT_VIEW')
        ? this.api.get('/dashboard/operations')
        : Promise.resolve(null),
      this.session.can('GROUP_VIEW') ? this.api.get<Page>('/groups?size=5') : Promise.resolve(null),
    ]);
    if (results[0].status === 'fulfilled') this.summary.set(results[0].value);
    else this.error.set(problem(results[0].reason));
    if (results[1].status === 'fulfilled') this.groups.set(results[1].value?.items ?? []);
    else this.error.set(problem(results[1].reason));
    this.busy.set(false);
  }
}
