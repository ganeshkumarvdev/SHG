import { Component, DestroyRef, inject, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatDialog } from '@angular/material/dialog';
import { ReactiveFormsModule, FormControl } from '@angular/forms';
import { Api, Data, Page, Session, at, money, problem, dateText } from '../../core/api';
import { Preferences } from '../../core/preferences';
import { Details } from '../../shared/details';
import { Fields, form, payload } from '../../shared/fields';
import { Action, Link, Resource, label, resources } from './catalog';
import { Command } from './command';
import { ProofViewer } from '../../shared/proof-viewer';

@Component({
  imports: [RouterLink, ReactiveFormsModule, Details, Fields],
  template: `
    <header class="page-heading">
      <div>
        <p class="breadcrumb">NammaSHG / {{ p.t(resource().title) }}</p>
        <h1>{{ p.t(resource().title) }}</h1>
      </div>
      <div class="actions">
        <button (click)="load()" [disabled]="busy()">{{ p.t('Refresh') }}</button>
        @for (action of resource().actions ?? []; track action.label) {
          @if (allowed(action)) {
            <button class="primary" (click)="command(action)" [disabled]="!p.online()">
              {{ p.t(action.label) }}
            </button>
          }
        }
      </div>
    </header>
    @if (resource().note) {
      <p class="notice">{{ resource().note }}</p>
    }
    @if (error()) {
      <div role="alert" class="error">{{ error() }}</div>
    }
    @if (!authorized()) {
      <section class="empty">
        <h2>{{ p.t('Access unavailable') }}</h2>
        <p>Your effective permissions do not include this workspace.</p>
      </section>
    } @else if (missing().length) {
      <section class="surface">
        <h2>{{ p.t('Select a record to continue') }}</h2>
        <form [formGroup]="contextForm" (ngSubmit)="setContext()" class="context-form">
          @for (key of missing(); track key) {
            <label>{{ title(key) }}<input [formControl]="contextControl(key)" required /></label>
          }
          <button class="primary" type="submit">{{ p.t('Open') }}</button>
        </form>
        <p>Open this workspace from its parent record to carry the correct selection.</p>
      </section>
    } @else {
      @if (resource().search || resource().filters?.length) {
        <form [formGroup]="filterForm" class="surface filter-bar" (ngSubmit)="applyFilters()">
          @if (resource().search) {
            <label>{{ p.t('Search') }}<input [formControl]="search" type="search" /></label>
          }
          @if (resource().filters?.length) {
            <app-fields [fields]="resource().filters!" [group]="filterForm" [context]="context()" />
          }
          <button type="submit">{{ p.t('Apply filters') }}</button>
        </form>
      }
      <nav class="related-links" aria-label="Related workspaces">
        @for (link of globalLinks(); track link.label) {
          @if (!link.permission || session.can(link.permission)) {
            <a [routerLink]="['/work', link.resource]" [queryParams]="linkContext(link, {})">{{
              p.t(link.label)
            }}</a>
          }
        }
      </nav>
      @if (busy()) {
        <p role="status" class="loading">{{ p.t('Loading records…') }}</p>
      } @else if (resource().single && single()) {
        <section class="surface"><app-details [data]="single()!" /></section>
      } @else if (!items().length) {
        <section class="empty">
          <h2>{{ p.t('No records found') }}</h2>
          <p>{{ p.t('No matching records are available in your assigned scope.') }}</p>
        </section>
      } @else {
        <div class="table-wrap surface">
          <table>
            <thead>
              <tr>
                @for (column of resource().columns; track column) {
                  <th>{{ p.t(title(column)) }}</th>
                }
                <th><span class="visually-hidden">Actions</span></th>
              </tr>
            </thead>
            <tbody>
              @for (row of items(); track rowId(row)) {
                <tr>
                  @for (column of resource().columns; track column) {
                    <td [attr.data-label]="p.t(title(column))" [class.amount]="isMoney(column)">
                      <span [class.status]="column === 'status' || column === 'state'">{{
                        cell(row, column)
                      }}</span>
                    </td>
                  }
                  <td>
                    <button (click)="selected.set(row)">
                      {{ p.t('Open')
                      }}<span class="visually-hidden"> {{ cell(row, resource().columns[0]) }}</span>
                    </button>
                  </td>
                </tr>
              }
            </tbody>
          </table>
        </div>
        <div class="pagination">
          <p>{{ total() }} {{ p.t('records') }}</p>
          <div>
            <button (click)="changePage(-1)" [disabled]="page() === 0">{{ p.t('Previous') }}</button
            ><span>{{ page() + 1 }}</span
            ><button (click)="changePage(1)" [disabled]="(page() + 1) * 20 >= total()">
              {{ p.t('Next') }}
            </button>
          </div>
        </div>
      }
      @if (selected(); as row) {
        <section class="surface record-detail" aria-labelledby="record-title">
          <header>
            <h2 id="record-title">{{ p.t('Record details') }}</h2>
            <button (click)="selected.set(null)">{{ p.t('Close') }}</button>
          </header>
          @if (isPayment()) {
            <ol class="timeline">
              <li>Draft</li>
              <li>Submitted</li>
              <li>Verified</li>
              <li>Admin approved</li>
            </ol>
          }
          <app-details [data]="row" />
          @if (row['status'] === 'CLEAN' && row['originalName']) {
            <button (click)="preview(row)">{{ p.t('View evidence') }}</button>
          }
          <div class="actions">
            @for (action of resource().rowActions ?? []; track action.label) {
              @if (allowed(action, row)) {
                <button (click)="command(action, row)" [disabled]="!p.online()">
                  {{ p.t(action.label) }}
                </button>
              }
            }
          </div>
          <nav class="related-links" aria-label="Record workflows">
            @for (link of rowLinks(); track link.label) {
              @if (!link.permission || session.can(link.permission)) {
                <a [routerLink]="['/work', link.resource]" [queryParams]="linkContext(link, row)">{{
                  p.t(link.label)
                }}</a>
              }
            }
          </nav>
        </section>
      }
    }
  `,
})
export class Workspace {
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  private api = inject(Api);
  private dialog = inject(MatDialog);
  p = inject(Preferences);
  session = inject(Session);
  resource = signal<Resource>(resources[0]);
  context = signal<Data>({});
  items = signal<Data[]>([]);
  single = signal<Data | null>(null);
  selected = signal<Data | null>(null);
  busy = signal(false);
  error = signal('');
  total = signal(0);
  page = signal(0);
  search = new FormControl('', { nonNullable: true });
  filterForm = form([]);
  contextForm = form([]);
  private filters: Data = {};
  private request = 0;
  title = label;
  constructor() {
    this.route.url.pipe(takeUntilDestroyed(inject(DestroyRef))).subscribe(() => this.configure());
    this.route.queryParams.pipe(takeUntilDestroyed()).subscribe((params) => {
      this.context.set({ ...params });
      this.page.set(0);
      this.selected.set(null);
      void this.load();
    });
  }
  private configure() {
    const key = this.route.snapshot.paramMap.get('resource');
    const resource = resources.find((r) => r.key === key);
    if (!resource) {
      void this.router.navigateByUrl('/dashboard');
      return;
    }
    this.resource.set(resource);
    this.filterForm = form(resource.filters ?? []);
    this.filters = {};
    this.search.setValue('');
    this.page.set(0);
    this.selected.set(null);
    this.items.set([]);
    this.single.set(null);
    this.error.set('');
    this.context.set({ ...this.route.snapshot.queryParams });
    void this.load();
  }
  authorized() {
    const r = this.resource();
    return (
      !r.permission ||
      this.session.can(r.permission, r.organization) ||
      (['payments', 'loan-payments'].includes(r.key) && this.session.can('REPAYMENT_RECORD'))
    );
  }
  missing() {
    return (this.resource().context ?? []).filter((k) => !this.context()[k]);
  }
  contextControl(key: string) {
    if (!this.contextForm.contains(key)) this.contextForm.addControl(key, new FormControl(''));
    return this.contextForm.controls[key] as FormControl;
  }
  setContext() {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { ...this.context(), ...this.contextForm.value },
    });
  }
  applyFilters() {
    this.filterForm.markAllAsTouched();
    if (this.filterForm.invalid) return;
    this.filters = payload(this.resource().filters ?? [], this.filterForm);
    this.page.set(0);
    void this.load();
  }
  async load() {
    const request = ++this.request;
    this.error.set('');
    this.items.set([]);
    this.single.set(null);
    this.selected.set(null);
    if (!this.authorized() || this.missing().length) return;
    if (this.resource().filters?.some((f) => f.required && !this.filters[f.key])) return;
    if (!this.p.online()) {
      this.error.set('Online access is required to load current financial records.');
      return;
    }
    this.busy.set(true);
    try {
      let path = this.resource().path.replace(/\{([^}]+)\}/g, (_, key: string) =>
        encodeURIComponent(String(this.context()[key])),
      );
      const query = new URLSearchParams();
      if (!this.resource().single) {
        query.set('page', String(this.page()));
        query.set('size', '20');
      }
      if (this.resource().search) query.set('search', this.search.value);
      const filters = { ...this.filters };
      if (this.resource().key === 'members' && this.context()['groupId'])
        filters['groupId'] = this.context()['groupId'];
      for (const [key, value] of Object.entries(filters))
        if (value !== '' && value !== null && value !== undefined) query.set(key, String(value));
      path += (path.includes('?') ? '&' : '?') + query;
      const result = await this.api.get<Page | Data>(path);
      if (request !== this.request) return;
      if (this.resource().single) this.single.set(result as Data);
      else {
        const page = result as Page;
        this.items.set(page.items);
        this.total.set(page.totalElements);
      }
    } catch (error) {
      if (request === this.request) this.error.set(problem(error));
    } finally {
      if (request === this.request) this.busy.set(false);
    }
  }
  changePage(change: number) {
    this.page.update((p) => p + change);
    void this.load();
  }
  rowId(row: Data) {
    return String(
      row['id'] ?? row['requestId'] ?? row['submissionId'] ?? row['loanId'] ?? JSON.stringify(row),
    );
  }
  isMoney(key: string) {
    return /amount|total|principal|interest|charges/i.test(key) && !/count|number/i.test(key);
  }
  cell(row: Data, key: string) {
    const value = at(row, key);
    if (value === undefined || value === null || value === '') return this.p.t('Not available');
    if (typeof value === 'boolean') return this.p.t(value ? 'Yes' : 'No');
    if (Array.isArray(value)) return value.join(', ');
    if (key === 'status' || key === 'state') return this.p.t(String(value).replaceAll('_', ' '));
    return this.isMoney(key) ? money(value) : dateText(value, this.p.locale());
  }
  allowed(action: Action, row: Data = {}) {
    if (action.label === 'Correct payment')
      return (
        ((row['createdBy'] === this.session.user()?.id && this.session.can('REPAYMENT_RECORD')) ||
          (this.session.can('REPAYMENT_MANAGE') && this.session.can('REPAYMENT_VIEW'))) &&
        ['DRAFT', 'RETURNED_FOR_CORRECTION'].includes(String(row['status']))
      );
    if (action.label === 'Cancel draft' && row['createdBy'] !== this.session.user()?.id)
      return false;
    if (action.permission === 'REPAYMENT_REVERSE' && !this.session.can('REPAYMENT_APPROVE', true))
      return false;
    if (action.permission && !this.session.can(action.permission, action.organization))
      return false;
    if (action.statuses && row['status'] && !action.statuses.includes(String(row['status'])))
      return false;
    if (action.distinct?.some((key) => at(row, key) === this.session.user()?.id)) return false;
    if (action.label === 'Submit payment' && row['createdBy'] !== this.session.user()?.id)
      return false;
    if (action.label === 'Update contacts' && row['contactsVisible'] !== true) return false;
    return true;
  }
  async command(action: Action, row: Data = {}) {
    const context = { ...this.context(), ...(this.single() ?? {}), ...row };
    if (['verification', 'approvals', 'submission-history'].includes(this.resource().key))
      context['submissionId'] = row['id'];
    if (action.label === 'Submit payment') {
      const requirement = await this.api
        .get<Data>('/repayment-drafts/' + row['id'] + '/evidence-requirement')
        .catch((error) => {
          this.error.set(problem(error));
          return null;
        });
      if (!requirement) return;
      if (!requirement['uploadRequirementSatisfied']) {
        this.error.set(
          'Upload a receipt and complete its security scan before submitting this payment.',
        );
        return;
      }
    }
    const dialog = this.dialog.open(Command, {
      data: { action, context, filters: this.filters },
      width: '800px',
      maxWidth: '96vw',
      disableClose: true,
      autoFocus: 'first-tabbable',
      restoreFocus: true,
    });
    dialog.afterClosed().subscribe((changed) => {
      if (changed) void this.load();
    });
  }
  globalLinks() {
    return (this.resource().links ?? []).filter((l) =>
      Object.values(l.context ?? {}).every((v) => v.startsWith('$')),
    );
  }
  rowLinks() {
    return (this.resource().links ?? []).filter((l) => !this.globalLinks().includes(l));
  }
  linkContext(link: Link, row: Data) {
    const result: Record<string, string> = {};
    for (const [key, value] of Object.entries(link.context ?? {})) {
      const resolved = value.startsWith('$') ? this.context()[value.slice(1)] : at(row, value);
      if (resolved !== undefined && resolved !== null) result[key] = String(resolved);
    }
    return result;
  }
  isPayment() {
    return [
      'payments',
      'loan-payments',
      'verification',
      'approvals',
      'submission-history',
    ].includes(this.resource().key);
  }
  preview(row: Data) {
    const context = { ...this.context(), ...row };
    const path = (this.resource().path + '/{id}/content').replace(
      /\{([^}]+)\}/g,
      (_, key: string) => encodeURIComponent(String(context[key])),
    );
    this.dialog.open(ProofViewer, {
      data: { path, name: String(row['originalName']) },
      width: '1000px',
      maxWidth: '96vw',
    });
  }
}
