import { Component, input, inject } from '@angular/core';
import { Preferences } from '../core/preferences';
import { Data, money } from '../core/api';
import { label } from '../features/workspace/catalog';

@Component({
  selector: 'app-details',
  template: `
    <dl class="details">
      @for (entry of entries(); track entry[0]) {
        <div>
          <dt>{{ p.t(title(entry[0])) }}</dt>
          <dd>
            @if (isObject(entry[1])) {
              <app-details [data]="object(entry[1])" />
            } @else if (isArray(entry[1])) {
              @for (item of items(entry[1]); track $index) {
                @if (isObject(item)) {
                  <app-details [data]="object(item)" />
                } @else {
                  <span>{{ display(entry[0], item) }} </span>
                }
              }
            } @else {
              {{ display(entry[0], entry[1]) }}
            }
          </dd>
        </div>
      }
    </dl>
  `,
})
export class Details {
  data = input<Data>({});
  title = label;
  p = inject(Preferences);
  entries() {
    return Object.entries(this.data()).filter(
      ([key]) =>
        !['token', 'password', 'currentPassword', 'newPassword', 'temporaryPassword'].includes(key),
    );
  }
  isObject(value: unknown) {
    return !!value && typeof value === 'object' && !Array.isArray(value);
  }
  isArray = Array.isArray;
  object(value: unknown) {
    return value as Data;
  }
  items(value: unknown) {
    return value as unknown[];
  }
  display(key: string, value: unknown) {
    if (value === null || value === undefined || value === '') return this.p.t('Not available');
    if (typeof value === 'boolean') return this.p.t(value ? 'Yes' : 'No');
    return /amount|total|principal|interest|charges/i.test(key) &&
      /^-?\d+(\.\d+)?$/.test(String(value))
      ? money(value)
      : String(value).replaceAll('_', ' ');
  }
}
