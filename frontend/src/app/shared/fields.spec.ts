import { FormArray, FormGroup } from '@angular/forms';
import { form, payload } from './fields';
import { Field, resources } from '../features/workspace/catalog';

describe('Business forms', () => {
  it('keeps money as strings and separates route selectors from the API body', () => {
    const fields: Field[] = [
      { key: '$loanId', label: 'Loan' },
      { key: 'facts.amount', label: 'Amount', type: 'money', required: true },
      { key: 'facts.paymentDate', label: 'Payment date', type: 'date' },
    ];
    const group = form(fields);
    group.setValue({
      $loanId: 'loan-id',
      'facts.amount': '1234567890123456.78',
      'facts.paymentDate': '2026-12-06',
    });
    expect(group.valid).toBe(true);
    expect(payload(fields, group)).toEqual({
      facts: { amount: '1234567890123456.78', paymentDate: '2026-12-06' },
    });
  });
  it('rejects invalid decimal and negative payment input', () => {
    const field: Field = { key: 'amount', label: 'Amount', type: 'money', required: true };
    const group = form([field]);
    for (const value of ['1e3', '-10.00', '0.001', '']) {
      group.setValue({ amount: value });
      expect(group.valid).toBe(false);
    }
  });
  it('serializes captured installment rows without inventing unknown bank components', () => {
    const fields: Field[] = [
      {
        key: 'installments',
        label: 'Installments',
        type: 'array',
        required: true,
        children: [
          { key: 'total', label: 'Total', type: 'money' },
          { key: 'principal', label: 'Principal', type: 'money' },
        ],
      },
    ];
    const group = form(fields);
    ((group.controls['installments'] as FormArray).at(0) as FormGroup).setValue({
      total: '100.00',
      principal: '',
    });
    expect(payload(fields, group)).toEqual({
      installments: [{ total: '100.00', principal: null }],
    });
  });
  it('requires organization authority for final financial and closure decisions', () => {
    expect(
      resources.find((r) => r.key === 'approvals')!.rowActions!.every((a) => a.organization),
    ).toBe(true);
    const closure = resources.find((r) => r.key === 'closure')!;
    const final = closure.rowActions!.find((a) => a.label === 'Final Admin closure decision')!;
    expect(final.organization).toBe(true);
    expect(final.distinct).toEqual(['requestedBy', 'verifiedBy']);
  });
  it('defines only known related resources and unique workspace keys', () => {
    const keys = resources.map((r) => r.key);
    expect(new Set(keys).size).toBe(keys.length);
    for (const resource of resources)
      for (const link of resource.links ?? []) expect(keys).toContain(link.resource);
  });
});
