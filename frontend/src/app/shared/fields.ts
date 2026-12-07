import { Component, input, inject, OnInit, signal } from '@angular/core';
import {
  ReactiveFormsModule,
  FormArray,
  FormControl,
  FormGroup,
  Validators,
  ValidatorFn,
} from '@angular/forms';
import { Api, Data, Page, at, problem } from '../core/api';
import { Preferences } from '../core/preferences';
import { Field } from '../features/workspace/catalog';

export function control(field: Field, data: Data = {}): FormControl | FormArray {
  if (field.type === 'array')
    return new FormArray<FormGroup>(
      field.required ? [form(field.children ?? [])] : [],
      field.required ? Validators.required : [],
    );
  let value = at(data, field.from ?? field.key);
  if (value === undefined)
    value = field.value ?? (field.type === 'checkbox' ? false : field.type === 'multi' ? [] : '');
  const validators: ValidatorFn[] = [];
  if (field.required && field.type !== 'checkbox')
    validators.push(Validators.required, (c) =>
      typeof c.value === 'string' && !c.value.trim() ? { required: true } : null,
    );
  if (field.type === 'money') validators.push(Validators.pattern(/^\d{1,16}(\.\d{1,2})?$/));
  if (field.type === 'number') validators.push(Validators.min(0), Validators.pattern(/^\d+$/));
  if (field.max) validators.push(Validators.maxLength(field.max));
  if (field.pattern) validators.push(Validators.pattern(field.pattern));
  if (field.passwordPolicy)
    validators.push((c) => {
      const password = String(c.value ?? '');
      return [...password].length < 12 ||
        new TextEncoder().encode(password).length > 72 ||
        !password.trim()
        ? { passwordPolicy: true }
        : null;
    });
  if (field.notFuture)
    validators.push((c) => {
      if (!c.value) return null;
      const parts = new Intl.DateTimeFormat('en', {
        timeZone: 'Asia/Kolkata',
        year: 'numeric',
        month: '2-digit',
        day: '2-digit',
      }).formatToParts(new Date());
      const part = (name: string) => parts.find((p) => p.type === name)?.value;
      return String(c.value) > `${part('year')}-${part('month')}-${part('day')}`
        ? { futureDate: true }
        : null;
    });
  return new FormControl(value, validators);
}
export function form(fields: Field[], data: Data = {}): FormGroup {
  return new FormGroup(Object.fromEntries(fields.map((f) => [f.key, control(f, data)])));
}
export function payload(fields: Field[], group: FormGroup): Data {
  const body: Data = {};
  for (const field of fields) {
    if (field.key.startsWith('$')) continue;
    let value = group.controls[field.key]?.value;
    if (field.type === 'array')
      value = (group.controls[field.key] as FormArray<FormGroup>).controls.map((g) =>
        payload(field.children ?? [], g),
      );
    if (value === '' || value === undefined) value = null;
    if (field.type === 'number' && value !== null) value = Number(value);
    const parts = field.key.split('.');
    let target = body;
    for (const part of parts.slice(0, -1)) {
      target[part] ??= {};
      target = target[part] as Data;
    }
    target[parts.at(-1)!] = value;
  }
  return body;
}

@Component({
  selector: 'app-fields',
  imports: [ReactiveFormsModule],
  template: `
    @for (field of fields(); track field.key) {
      @if (field.type === 'array') {
        <fieldset class="array-field">
          <legend>{{ p.t(field.label) }}</legend>
          @for (row of array(field).controls; track row; let index = $index) {
            <section class="array-row">
              <h4>{{ index + 1 }}</h4>
              <app-fields [fields]="field.children ?? []" [group]="row" [context]="context()" />
              <button type="button" (click)="array(field).removeAt(index)">
                {{ p.t('Remove row') }}
              </button>
            </section>
          }
          <button type="button" (click)="add(field)">{{ p.t('Add row') }}</button>
        </fieldset>
      } @else {
        <div class="field" [class.check-field]="field.type === 'checkbox'">
          <label [for]="uid + field.key"
            >{{ p.t(field.label) }}
            @if (field.required && field.type !== 'checkbox') {
              <span aria-hidden="true">*</span>
            }
          </label>
          @switch (field.type) {
            @case ('checkbox') {
              <input [id]="uid + field.key" type="checkbox" [formControl]="item(field)" />
            }
            @case ('textarea') {
              <textarea
                [id]="uid + field.key"
                [formControl]="item(field)"
                rows="3"
                [attr.maxlength]="field.max ?? 2000"
              ></textarea>
            }
            @case ('select') {
              <select [id]="uid + field.key" [formControl]="item(field)" (change)="dependencies()">
                <option value="">{{ p.t('Select') }}</option>
                @for (option of options()[field.key] ?? localOptions(field); track option.value) {
                  <option [value]="option.value">{{ p.t(option.label) }}</option>
                }
              </select>
            }
            @case ('multi') {
              <select [id]="uid + field.key" multiple [formControl]="item(field)" size="6">
                @for (option of options()[field.key] ?? localOptions(field); track option.value) {
                  <option [value]="option.value">{{ p.t(option.label) }}</option>
                }
              </select>
            }
            @case ('file') {
              <input
                [id]="uid + field.key"
                type="file"
                [accept]="field.label.includes('CSV') ? '.csv,text/csv' : '.jpg,.jpeg,.png,.pdf'"
                (change)="file(field, $event)"
              />
            }
            @default {
              <input
                [id]="uid + field.key"
                [type]="field.type === 'money' ? 'text' : (field.type ?? 'text')"
                [attr.inputmode]="field.type === 'money' ? 'decimal' : null"
                [formControl]="item(field)"
                [attr.autocomplete]="
                  field.type === 'password'
                    ? field.key === 'currentPassword'
                      ? 'current-password'
                      : 'new-password'
                    : 'off'
                "
                [attr.maxlength]="field.max ?? 2000"
              />
            }
          }
          @if (more()[field.key]) {
            <button type="button" (click)="loadMore(field)">{{ p.t('Load more options') }}</button>
          }
          @if (field.hint) {
            <small class="hint">{{ p.t(field.hint!) }}</small>
          }
          @if (
            loaded()[field.key] &&
            !options()[field.key]?.length &&
            field.emptyHint &&
            !errors()[field.key]
          ) {
            <p class="notice" role="status">{{ p.t(field.emptyHint!) }}</p>
          }
          @if (item(field).invalid && item(field).touched) {
            <small class="field-error" role="alert">{{ fieldError(field) }}</small>
          }
          @if (errors()[field.key]) {
            <small class="field-error">{{ errors()[field.key] }}</small>
          }
        </div>
      }
    }
  `,
  styles: [
    ':host{display:grid;grid-template-columns:repeat(auto-fit,minmax(min(100%,240px),1fr));gap:18px}.array-field{grid-column:1/-1}.array-row{padding:16px;border-bottom:1px solid var(--line);margin-bottom:16px}.array-row h4{margin:0 0 12px}',
  ],
})
export class Fields implements OnInit {
  fields = input.required<Field[]>();
  group = input.required<FormGroup>();
  context = input<Data>({});
  p = inject(Preferences);
  private api = inject(Api);
  options = signal<Partial<Record<string, { value: string; label: string }[]>>>({});
  errors = signal<Record<string, string>>({});
  loaded = signal<Record<string, boolean>>({});
  more = signal<Record<string, number>>({});
  private paths: Record<string, string> = {};
  private generations: Record<string, number> = {};
  uid = 'f' + crypto.randomUUID();
  ngOnInit() {
    void this.dependencies();
  }
  item(field: Field) {
    return this.group().controls[field.key] as FormControl;
  }
  fieldError(field: Field) {
    if (this.item(field).hasError('required'))
      return this.p.t(field.label) + ': ' + this.p.t('This field is required.');
    return (
      this.p.t(field.hint ?? 'Enter a valid value for') +
      (field.hint ? '' : ' ' + this.p.t(field.label))
    );
  }
  array(field: Field) {
    return this.group().controls[field.key] as FormArray<FormGroup>;
  }
  add(field: Field) {
    this.array(field).push(form(field.children ?? []));
  }
  localOptions(field: Field) {
    return (field.options ?? []).map((value) => ({ value, label: value.replaceAll('_', ' ') }));
  }
  file(field: Field, event: Event) {
    const file = (event.target as HTMLInputElement).files?.[0];
    const csv = field.label.includes('CSV');
    if (
      file &&
      (file.size > (csv ? 2 : 10) * 1024 * 1024 ||
        (!field.label.includes('CSV') &&
          !['image/jpeg', 'image/png', 'application/pdf'].includes(file.type)))
    ) {
      this.errors.update((e) => ({
        ...e,
        [field.key]: csv
          ? 'Choose a CSV file up to 2 MB (maximum 2,000 rows).'
          : 'Choose a JPEG, PNG or PDF up to 10 MB.',
      }));
      this.item(field).setValue(null);
      return;
    }
    this.errors.update((e) => ({ ...e, [field.key]: '' }));
    this.item(field).setValue(file ?? null);
  }
  async dependencies() {
    const context = { ...this.context() };
    for (const field of this.fields()) {
      if (field.type === 'select' || field.key.startsWith('$'))
        context[field.key.replace(/^\$/, '')] =
          this.item(field).value || context[field.key.replace(/^\$/, '')];
    }
    await Promise.all(
      this.fields()
        .filter((f) => f.source)
        .map(async (field) => {
          const path = field.source!.replace(/\{([^}]+)\}/g, (_, key: string) =>
            encodeURIComponent(String(context[key] ?? '')),
          );
          if (this.paths[field.key] === path) return;
          if (this.paths[field.key]) this.item(field).reset(field.type === 'multi' ? [] : '');
          this.paths[field.key] = path;
          this.loaded.update((values) => ({ ...values, [field.key]: false }));
          this.options.update((o) => ({ ...o, [field.key]: [] }));
          this.more.update((m) => ({ ...m, [field.key]: 0 }));
          if (path.includes('//')) return;
          await this.loadOptions(field, 0);
        }),
    );
  }
  async loadMore(field: Field) {
    await this.loadOptions(field, this.more()[field.key]);
  }
  private async loadOptions(field: Field, page: number) {
    const path = this.paths[field.key];
    const generation = (this.generations[field.key] ?? 0) + 1;
    this.generations[field.key] = generation;
    try {
      const separator = path.includes('?') ? '&' : '?';
      const result = await this.api.get<Page | unknown[]>(
        path + separator + 'size=100&page=' + page,
      );
      if (this.paths[field.key] !== path || this.generations[field.key] !== generation) return;
      const rows = Array.isArray(result) ? result : result.items;
      const options = rows
        .filter((row) => field.key !== 'evidenceIds' || at(row, 'status') === 'CLEAN')
        .filter(
          (row) =>
            !field.optionFilter || at(row, field.optionFilter.field) === field.optionFilter.value,
        )
        .map((row) => {
          if (typeof row === 'string') return { value: row, label: row.replaceAll('_', ' ') };
          const r = row as Data;
          const id =
            r['id'] ?? r['eventId'] ?? r['installmentId'] ?? r['userId'] ?? at(r, 'event.id');
          const name =
            r['name'] ??
            r['login'] ??
            r['registrationReference'] ??
            r['originalName'] ??
            (r['installmentNumber'] ? 'Installment ' + r['installmentNumber'] : undefined) ??
            (r['revision'] !== undefined ? 'Revision ' + r['revision'] : undefined) ??
            at(r, 'event.reference') ??
            id;
          return {
            value: String(id),
            label: String(name) + (r['status'] ? ' - ' + r['status'] : ''),
          };
        });
      this.options.update((o) => ({
        ...o,
        [field.key]: page ? [...(o[field.key] ?? []), ...options] : options,
      }));
      this.more.update((m) => ({
        ...m,
        [field.key]:
          !Array.isArray(result) && (page + 1) * 100 < result.totalElements ? page + 1 : 0,
      }));
      this.errors.update((e) => ({ ...e, [field.key]: '' }));
      this.loaded.update((values) => ({ ...values, [field.key]: true }));
    } catch (error) {
      this.errors.update((e) => ({ ...e, [field.key]: problem(error) }));
    }
  }
}
