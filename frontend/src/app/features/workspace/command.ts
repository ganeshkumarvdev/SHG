import { Component, inject, signal } from '@angular/core';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { ReactiveFormsModule } from '@angular/forms';
import { Api, Data, Session, at, problem } from '../../core/api';
import { Preferences } from '../../core/preferences';
import { Fields, form, payload } from '../../shared/fields';
import { Details } from '../../shared/details';
import { Action, Field } from './catalog';

export interface CommandInput {
  action: Action;
  context: Data;
  filters: Data;
}

@Component({
  imports: [MatDialogModule, ReactiveFormsModule, Fields, Details],
  template: `
    <h2 mat-dialog-title>{{ p.t(action.label) }}</h2>
    <mat-dialog-content>
      @if (action.note) {
        <p class="notice">{{ action.note }}</p>
      }
      @if (error()) {
        <p role="alert" class="error">{{ error() }}</p>
      }
      @if (result()) {
        <p role="status">{{ p.t(action.read ? 'Preview loaded' : 'Saved successfully') }}</p>
        @if (secret()) {
          <p class="notice">One-time reset token. It will disappear when you close this window.</p>
          <label>Reset token<input readonly [value]="secret()" autocomplete="off" /></label>
        }
        <app-details [data]="result()!" />
      } @else if (review()) {
        <p>{{ p.t('Review these details before confirming.') }}</p>
        <app-details [data]="body()" />
      } @else {
        <form [formGroup]="group" (ngSubmit)="prepare()" id="command-form">
          <app-fields [fields]="fields" [group]="group" [context]="input.context" />
        </form>
      }
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      @if (result()) {
        <button (click)="close(true)">{{ p.t('Close') }}</button>
      } @else {
        <button [disabled]="busy()" (click)="close(false)">{{ p.t('Cancel') }}</button>
        @if (review()) {
          <button [disabled]="busy()" (click)="review.set(false)">{{ p.t('Edit') }}</button
          ><button class="primary" [disabled]="busy() || !p.online()" (click)="save()">
            {{ p.t(busy() ? 'Saving…' : 'Confirm') }}
          </button>
        } @else {
          <button
            class="primary"
            type="submit"
            form="command-form"
            [disabled]="busy() || !p.online()"
          >
            {{ p.t('Review') }}
          </button>
        }
      }
    </mat-dialog-actions>
  `,
})
export class Command {
  input = inject<CommandInput>(MAT_DIALOG_DATA);
  action = this.input.action;
  private dialog = inject(MatDialogRef<Command>);
  private api = inject(Api);
  p = inject(Preferences);
  private session = inject(Session);
  fields: Field[] = this.action.fields
    .filter((field) => field.key !== 'allocationMode' || this.session.can('LOAN_APPROVE', true))
    .map((field) => {
      const key = field.key;
      let from = at(this.input.context, field.from ?? key);
      if (key.startsWith('$')) from = this.input.context[key.slice(1)];
      if (from === undefined && key.startsWith('facts.'))
        from = at(this.input.context, 'currentRevision.' + key);
      if (from === undefined && key.startsWith('terms.'))
        from = at(this.input.context, 'latestTerms.facts.' + key.slice(6));
      if (from === undefined) from = at(this.input.context, 'contacts.' + key);
      return { ...field, value: from ?? field.value, from: undefined };
    });
  group = form(this.fields);
  busy = signal(false);
  review = signal(false);
  error = signal('');
  result = signal<Data | null>(null);
  secret = signal('');
  body = signal<Data>({});
  private key = crypto.randomUUID();
  private signature = '';
  prepare() {
    this.group.markAllAsTouched();
    if (this.group.invalid) return;
    const body = payload(this.fields, this.group);
    this.body.set(body);
    this.review.set(true);
    this.error.set('');
  }
  async save() {
    if (this.busy() || !this.p.online()) return;
    this.busy.set(true);
    this.error.set('');
    try {
      const context = { ...this.input.context };
      for (const field of this.fields)
        if (field.key.startsWith('$'))
          context[field.key.slice(1)] = this.group.controls[field.key].value;
      const path = this.action.path.replace(/\{([^}]+)\}/g, (_, key: string) => {
        const value = context[key];
        if (value === undefined || value === null || value === '')
          throw new Error('Select ' + key + ' before continuing.');
        return encodeURIComponent(String(value));
      });
      let body: unknown = this.body();
      if (this.action.download && this.action.method !== 'GET' && !this.action.read) {
        const { paymentStatus, ...filters } = this.input.filters;
        body = { filters, paymentStatus: paymentStatus || null, reason: this.body()['reason'] };
      }
      if (this.action.multipart) {
        const data = new FormData();
        for (const [key, value] of Object.entries(this.body()))
          if (value !== null) data.append(key, value instanceof File ? value : String(value));
        body = data;
      }
      const signature =
        path +
        JSON.stringify(this.body(), (_, value) =>
          value instanceof File
            ? { name: value.name, size: value.size, modified: value.lastModified }
            : value,
        );
      if (this.signature && this.signature !== signature) this.key = crypto.randomUUID();
      this.signature = signature;
      if (this.action.download) {
        await this.api.download(path, this.action.download, this.action.read ? undefined : body);
        this.close(true);
        return;
      }
      const result =
        this.action.method === 'GET'
          ? await this.api.get(path)
          : await this.api.send(
              this.action.method ?? 'POST',
              path,
              body,
              this.action.read || /password-reset-grants/.test(path) ? undefined : this.key,
            );
      if (result?.['token']) {
        this.secret.set(String(result['token']));
        delete result['token'];
      }
      this.result.set(result ?? { status: 'Saved' });
      this.body.set({});
      // Never keep password inputs in a completed form.
      for (const field of this.fields)
        if (field.type === 'password' || field.type === 'file')
          this.group.controls[field.key].reset();
    } catch (error) {
      this.error.set(problem(error));
    } finally {
      this.busy.set(false);
    }
  }
  close(changed: boolean) {
    this.secret.set('');
    this.group.reset();
    this.dialog.close(changed && !this.action.read);
  }
}
