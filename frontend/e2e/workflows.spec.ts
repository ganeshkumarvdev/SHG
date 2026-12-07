import { test, expect, Page } from '@playwright/test';
import { readFile } from 'node:fs/promises';

const groupId = '11111111-1111-4111-8111-111111111111';
const loanId = '22222222-2222-4222-8222-222222222222';
const draftId = '33333333-3333-4333-8333-333333333333';
const userId = '44444444-4444-4444-8444-444444444444';
const group = {
  id: groupId,
  code: 'TEST-G01',
  name: 'Synthetic test group',
  status: 'ACTIVE',
  villageId: 'village',
  version: 0,
};
const permissions = [
  'GROUP_VIEW',
  'GROUP_CREATE',
  'GROUP_UPDATE',
  'MEMBER_VIEW',
  'MEMBER_CREATE',
  'LOAN_VIEW',
  'LOAN_CREATE',
  'LOAN_UPDATE',
  'LOAN_SCHEDULE_MANAGE',
  'LOAN_APPROVE',
  'REPAYMENT_VIEW',
  'REPAYMENT_RECORD',
  'REPAYMENT_VERIFY',
  'REPAYMENT_APPROVE',
  'REPAYMENT_ALLOCATE',
  'REPAYMENT_REVERSE',
  'RECONCILIATION_VIEW',
  'RECONCILIATION_MANAGE',
  'REPORT_VIEW',
  'REPORT_EXPORT',
  'ROLE_MANAGE',
  'USER_MANAGE',
  'PASSWORD_RESET_ISSUE',
  'GEOGRAPHY_MANAGE',
  'BANK_MANAGE',
  'FOLLOWUP_RECORD',
  'REMINDER_SEND',
  'LOAN_CLOSURE_VIEW',
  'LOAN_CLOSURE_REQUEST',
  'LOAN_CLOSURE_VERIFY',
  'LOAN_CLOSURE_APPROVE',
];

async function fixture(
  page: Page,
  overrides: {
    permission?: string[];
    ownSubmission?: boolean;
    signedOut?: boolean;
    passwordChangeRequired?: boolean;
  } = {},
) {
  let signedIn = !overrides.signedOut;
  await page.route('**/api/v1/**', async (route) => {
    const request = route.request();
    const path = new URL(request.url()).pathname;
    const json = (body: unknown, status = 200) => route.fulfill({ status, json: body });
    const paged = (items: unknown[]) =>
      json({ items, page: 0, size: 20, totalElements: items.length });
    if (path.endsWith('/csrf')) return json({ headerName: 'X-CSRF-TOKEN', token: 'test-csrf' });
    if (path.endsWith('/auth/login')) signedIn = true;
    if (path.endsWith('/auth/me') && !signedIn)
      return json({ code: 'AUTHENTICATION_REQUIRED' }, 401);
    if (path.endsWith('/auth/me') || path.endsWith('/auth/login'))
      return json({
        id: userId,
        login: 'synthetic-test-admin',
        passwordChangeRequired: overrides.passwordChangeRequired ?? false,
      });
    if (path.endsWith('/capabilities'))
      return json({
        asOf: '2026-12-06T00:00:00Z',
        grants: (overrides.permission ?? permissions).map((permission) => ({
          permission,
          scopeKind: 'ORGANIZATION',
          scopeId: null,
          includeDescendants: false,
          validUntil: null,
        })),
      });
    if (path.endsWith('/notification-summary')) return json({ unreadNotifications: 0 });
    if (path.endsWith('/dashboard/operations'))
      return json({
        activeGroups: 1,
        activeLoans: 1,
        approvedScheduledUnpaidTotal: '1000.00',
        approvedOverdueScheduledTotal: '0.00',
        pendingVerification: 1,
        pendingApproval: 0,
        returnedForCorrection: 0,
        grossPostedReceiptTotal: '0.00',
        reversedReceiptTotal: '0.00',
        netPostedReceiptTotal: '0.00',
        asOfDate: '2026-12-06',
      });
    if (path.endsWith('/evidence-requirement'))
      return json({ required: true, cleanEvidenceCount: 0, uploadRequirementSatisfied: false });
    if (request.method() !== 'GET') return json({ id: 'saved', status: 'Saved' }, 201);
    if (path === '/api/v1/groups') return paged([group]);
    if (path === '/api/v1/loans')
      return paged([
        {
          id: loanId,
          groupId,
          registrationReference: 'TEST-LOAN-01',
          status: 'ACTIVE',
          version: 1,
          latestTerms: { facts: { sanctionedAmount: '1000.00', disbursedAmount: '0.00' } },
        },
      ]);
    if (path === '/api/v1/repayment-drafts')
      return paged([
        {
          id: draftId,
          loanId,
          status: 'DRAFT',
          version: 0,
          createdBy: userId,
          currentRevision: {
            facts: { amount: '100.00', paymentDate: '2026-12-06', paymentMode: 'BANK_TRANSFER' },
          },
        },
      ]);
    if (path === '/api/v1/repayment-submissions')
      return paged([
        {
          id: 'submission',
          draftId,
          loanId,
          status: 'SUBMITTED',
          currentDraftVersion: 1,
          submittedBy: overrides.ownSubmission ? userId : 'other-user',
          revision: { facts: { amount: '100.00', paymentDate: '2026-12-06' } },
        },
      ]);
    return paged([]);
  });
}

test('filters submit without reloading and include inactive bank records', async ({ page }) => {
  await fixture(page);
  await page.goto('/work/banks');
  await page.getByLabel('Include inactive', { exact: true }).check();
  const response = page.waitForResponse(
    (r) =>
      new URL(r.url()).pathname === '/api/v1/banks' &&
      new URL(r.url()).searchParams.get('includeInactive') === 'true',
  );
  await page.getByRole('button', { name: 'Apply filters', exact: true }).click();
  await response;
  await expect(page.getByLabel('Include inactive', { exact: true })).toBeChecked();
});

test('manual workspace context opens the selected record without a native reload', async ({
  page,
}) => {
  await fixture(page);
  await page.goto('/work/memberships');
  await page.locator('.context-form input').fill(groupId);
  await page.locator('.context-form').getByRole('button', { name: 'Open', exact: true }).click();
  await expect(page).toHaveURL(new RegExp('groupId=' + groupId));
  await expect(page.locator('.context-form')).toHaveCount(0);
});

test('private PDF evidence downloads intact without an embedded plugin', async ({ page }, info) => {
  await fixture(page);
  const pdf = Buffer.from('%PDF-1.4\nSynthetic regression fixture\n%%EOF');
  await page.route('**/repayment-drafts/*/evidence**', (route) => {
    if (new URL(route.request().url()).pathname.endsWith('/content'))
      return route.fulfill({ body: pdf, contentType: 'application/pdf' });
    return route.fulfill({
      json: {
        items: [{ id: 'proof', originalName: 'sample.pdf', status: 'CLEAN' }],
        page: 0,
        size: 20,
        totalElements: 1,
      },
    });
  });
  await page.goto('/work/evidence?draftId=' + draftId);
  await page.locator('tbody tr').getByRole('button', { name: /^Open/ }).click();
  await page.getByRole('button', { name: 'View evidence', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await expect(dialog.locator('iframe')).toHaveCount(0);
  const pending = page.waitForEvent('download');
  await dialog.getByRole('link', { name: 'Download evidence', exact: true }).click();
  const download = await pending;
  expect(download.suggestedFilename()).toBe('sample.pdf');
  const path = info.outputPath('sample.pdf');
  await download.saveAs(path);
  expect(await readFile(path)).toEqual(pdf);
});

test('sign in uses the JSON CSRF header and exposes no stored credentials', async ({ page }) => {
  await fixture(page, { signedOut: true });
  await page.goto('/login');
  await page.getByLabel('Login', { exact: true }).fill('synthetic-test-admin');
  await page.getByLabel('Password', { exact: true }).fill('Synthetic-Test-Password-2026');
  const sent = page.waitForRequest((r) => r.url().endsWith('/auth/login'));
  await page.getByRole('button', { name: 'Sign in', exact: true }).click();
  expect((await sent).headers()['x-csrf-token']).toBe('test-csrf');
  await expect(page.getByRole('heading', { name: 'Dashboard', exact: true })).toBeVisible();
  const storage = await page.evaluate(() => ({ ...localStorage }));
  expect(
    Object.keys(storage).every((k) => ['namma-shg.theme', 'namma-shg.locale'].includes(k)),
  ).toBe(true);
});

test('existing browser session bypasses sign in without posting another login', async ({
  page,
}) => {
  await fixture(page);
  const loginRequests: string[] = [];
  page.on('request', (request) => {
    if (request.method() === 'POST' && request.url().endsWith('/auth/login'))
      loginRequests.push(request.url());
  });
  await page.goto('/login');
  await expect(page).toHaveURL(/\/dashboard$/);
  await expect(page.getByRole('heading', { name: 'Dashboard', exact: true })).toBeVisible();
  expect(loginRequests).toHaveLength(0);
});

test('existing temporary-password session goes to password change', async ({ page }) => {
  await fixture(page, { passwordChangeRequired: true });
  await page.goto('/login');
  await expect(page).toHaveURL(/\/change-password$/);
  await expect(page.getByRole('heading', { name: 'Change password', exact: true })).toBeVisible();
});

test('wrong Admin password during assisted reset stays signed in and can be corrected', async ({
  page,
}) => {
  await fixture(page);
  const targetId = '55555555-5555-4555-8555-555555555555';
  await page.route('**/api/v1/users*', (route) =>
    route.fulfill({
      json: {
        items: [{ id: targetId, login: 'synthetic-assistant', active: true, version: 2 }],
        page: 0,
        size: 20,
        totalElements: 1,
      },
    }),
  );
  let checks = 0;
  await page.route('**/password-reset-grants', (route) => {
    checks++;
    return route.fulfill(
      checks === 1
        ? { status: 401, json: { code: 'AUTHENTICATION_FAILED' } }
        : {
            status: 201,
            json: {
              grantId: 'synthetic-grant',
              token: 'SYNTHETIC-RESET-TOKEN',
              expiresAt: '2026-12-07T12:30:00Z',
            },
          },
    );
  });
  await page.goto('/work/users');
  await page.locator('tbody tr').getByRole('button', { name: /^Open/ }).click();
  await page.getByRole('button', { name: 'Issue password reset', exact: true }).click();
  const dialog = page.getByRole('dialog');
  const password = dialog.getByLabel('Your current password', { exact: false });
  await expect(password).toHaveAttribute('autocomplete', 'current-password');
  await password.fill('Synthetic-Incorrect-Password');
  await dialog.getByLabel('Reason', { exact: false }).fill('Synthetic account recovery');
  await dialog.getByRole('button', { name: 'Review', exact: true }).click();
  await dialog.getByRole('button', { name: 'Confirm', exact: true }).click();
  await expect(dialog.getByRole('alert')).toContainText(
    'Your current password could not be verified',
  );
  await expect(page).toHaveURL(/\/work\/users$/);
  await dialog.getByRole('button', { name: 'Edit', exact: true }).click();
  await password.fill('Synthetic-Correct-Password');
  await dialog.getByRole('button', { name: 'Review', exact: true }).click();
  await dialog.getByRole('button', { name: 'Confirm', exact: true }).click();
  await expect(dialog.getByRole('status')).toContainText('Saved successfully');
  expect(checks).toBe(2);
});

test('group creation reviews details and sends the exact backend contract', async ({ page }) => {
  await fixture(page);
  await page.goto('/work/groups');
  await page.getByRole('button', { name: 'Create group', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('Code', { exact: false }).fill('TEST-G02');
  await dialog.getByLabel('Name', { exact: false }).fill('Synthetic new group');
  // The geography fixture is intentionally empty: direct selection is not fabricated.
  await page.route('**/api/v1/geographical-units*', (route) =>
    route.fulfill({
      json: {
        items: [{ id: 'village-id', name: 'Synthetic village', type: 'VILLAGE' }],
        totalElements: 1,
      },
    }),
  );
  await dialog.getByRole('button', { name: 'Cancel', exact: true }).click();
  await page.getByRole('button', { name: 'Create group', exact: true }).click();
  await dialog.getByLabel('Code', { exact: false }).fill('TEST-G02');
  await dialog.getByLabel('Name', { exact: false }).fill('Synthetic new group');
  await dialog.getByLabel('Village', { exact: false }).selectOption('village-id');
  await dialog.getByLabel('Reason', { exact: false }).fill('Synthetic browser test');
  await dialog.getByRole('button', { name: 'Review', exact: true }).click();
  const sent = page.waitForRequest(
    (r) => r.method() === 'POST' && new URL(r.url()).pathname === '/api/v1/groups',
  );
  await dialog.getByRole('button', { name: 'Confirm', exact: true }).click();
  expect((await sent).postDataJSON()).toEqual({
    code: 'TEST-G02',
    name: 'Synthetic new group',
    registrationReference: null,
    formationDate: null,
    villageId: 'village-id',
    reason: 'Synthetic browser test',
  });
  await expect(dialog.getByRole('status')).toContainText('Saved successfully');
});

test('mandatory receipt blocks submission before any financial command', async ({ page }) => {
  await fixture(page);
  await page.goto('/work/payments');
  await page.getByRole('button', { name: /Open/ }).first().click();
  await page.getByRole('button', { name: 'Submit payment', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText('Upload a receipt');
  await expect(page.getByRole('dialog')).toHaveCount(0);
});

test('contributors cannot see their own verification decision action', async ({ page }) => {
  await fixture(page, { ownSubmission: true });
  await page.goto('/work/verification');
  await page.getByRole('button', { name: /Open/ }).first().click();
  await expect(page.getByRole('button', { name: 'Review payment', exact: true })).toHaveCount(0);
});

test('restricted staff receive no Admin controls on direct URLs', async ({ page }) => {
  await fixture(page, { permission: ['GROUP_VIEW'] });
  await page.goto('/work/approvals');
  await expect(page.getByRole('heading', { name: 'Access unavailable' })).toBeVisible();
  await expect(page.getByRole('button', { name: 'Final Admin decision' })).toHaveCount(0);
});

test('language and theme switches preserve active form contents', async ({ page }) => {
  await fixture(page, { signedOut: true });
  await page.goto('/login');
  await page.getByLabel('Login', { exact: true }).fill('retained-entry');
  await page.getByRole('button', { name: 'தமிழ்', exact: true }).click();
  await expect(page.locator('html')).toHaveAttribute('lang', 'ta');
  await expect(page.locator('#login')).toHaveValue('retained-entry');
  await page.getByRole('button', { name: 'Dark mode', exact: true }).click();
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark');
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(
    true,
  );
});

test('offline state disables financial actions without queueing them', async ({
  page,
  context,
}) => {
  await fixture(page);
  await page.goto('/work/payments');
  await expect(page.getByRole('heading', { name: 'Payments', exact: true })).toBeVisible();
  await context.setOffline(true);
  await expect(page.getByRole('button', { name: 'Record payment', exact: true })).toBeDisabled();
  await expect(page.getByRole('status')).toContainText('not queued');
});

test('conflicted commands retain their idempotency key for an unchanged retry', async ({
  page,
}) => {
  await fixture(page);
  const keys: string[] = [];
  await page.route('**/api/v1/notifications/*/read', async (route) => {
    keys.push(route.request().headers()['idempotency-key']);
    await route.fulfill({ status: 409, json: { code: 'CONFLICT' } });
  });
  await page.route('**/api/v1/notifications?*', (route) =>
    route.fulfill({
      json: {
        items: [
          {
            id: 'notice',
            kind: 'INSTALLMENT_DUE',
            dueDate: '2026-12-06',
            unpaidAmountAtDelivery: '100.00',
          },
        ],
        totalElements: 1,
      },
    }),
  );
  await page.goto('/work/notifications');
  await page.getByRole('button', { name: /Open/ }).first().click();
  await page.getByRole('button', { name: 'Mark read', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByRole('button', { name: 'Review', exact: true }).click();
  await dialog.getByRole('button', { name: 'Confirm', exact: true }).click();
  await expect(dialog.getByRole('alert')).toContainText('changed');
  await dialog.getByRole('button', { name: 'Confirm', exact: true }).click();
  await expect.poll(() => keys.length).toBe(2);
  expect(keys[0]).toBeTruthy();
  expect(keys[1]).toBe(keys[0]);
});

test('receipt upload sends multipart proof with exact draft version', async ({ page }) => {
  await fixture(page);
  const uploaded = page.waitForRequest(
    (r) => r.method() === 'POST' && new URL(r.url()).pathname.endsWith('/evidence'),
  );
  await page.goto('/work/evidence?draftId=' + draftId + '&version=7');
  await page.getByRole('button', { name: 'Upload receipt', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('Receipt image or PDF', { exact: false }).setInputFiles({
    name: 'synthetic.png',
    mimeType: 'image/png',
    buffer: Buffer.from('synthetic bytes - transport test only'),
  });
  await dialog.getByLabel('Reason', { exact: false }).fill('Synthetic multipart transport test');
  await dialog.getByRole('button', { name: 'Review', exact: true }).click();
  await dialog.getByRole('button', { name: 'Confirm', exact: true }).click();
  const request = await uploaded;
  expect(request.headers()['content-type']).toContain('multipart/form-data');
  expect(request.postData()).toContain('name="expectedVersion"');
  expect(request.postData()).toContain('7');
  expect(request.postData()).toContain('filename="synthetic.png"');
});

test('allocation keeps decimal strings and selected installment identity', async ({ page }) => {
  await fixture(page);
  await page.route('**/allocation-installments*', (route) =>
    route.fulfill({
      json: {
        items: [{ id: 'installment-id', installmentNumber: 1, scheduledTotal: '100.00' }],
        totalElements: 1,
      },
    }),
  );
  await page.goto('/work/plans?submissionId=submission&currentDraftVersion=3');
  await page.getByRole('button', { name: 'Prepare allocation plan', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('Current plan revision', { exact: false }).fill('0');
  await dialog.getByRole('button', { name: 'Add row', exact: true }).click();
  await dialog.getByLabel('Installment', { exact: false }).selectOption('installment-id');
  await dialog.getByLabel(/^Amount/).fill('0.10');
  await dialog
    .getByLabel('Bank allocation source reference', { exact: false })
    .fill('Synthetic source');
  await dialog.getByLabel('Reason', { exact: false }).fill('Synthetic decimal transport');
  await dialog.getByRole('button', { name: 'Review', exact: true }).click();
  const sent = page.waitForRequest(
    (r) => r.method() === 'POST' && new URL(r.url()).pathname.endsWith('/allocation-plans'),
  );
  await dialog.getByRole('button', { name: 'Confirm', exact: true }).click();
  const body = (await sent).postDataJSON();
  expect(body.expectedDraftVersion).toBe(3);
  expect(body.expectedPlanRevision).toBe(0);
  expect(body.lines).toEqual([{ installmentId: 'installment-id', amount: '0.10' }]);
  expect(body.unappliedAmount).toBe('0.00');
});

test('session expiry removes the authenticated workspace', async ({ page }) => {
  await fixture(page);
  let expired = false;
  await page.route('**/api/v1/auth/me', (route) =>
    expired ? route.fulfill({ status: 401, json: { code: 'SESSION_EXPIRED' } }) : route.fallback(),
  );
  await page.route('**/api/v1/loans?*', (route) => {
    expired = true;
    return route.fulfill({ status: 401, json: { code: 'SESSION_EXPIRED' } });
  });
  await page.goto('/work/loans');
  await expect(page).toHaveURL(/\/login$/);
  await expect(page.getByRole('navigation', { name: 'Main navigation' })).toHaveCount(0);
});

test('expired commands close private review dialogs before returning to login', async ({
  page,
}) => {
  await fixture(page);
  let expired = false;
  await page.route('**/api/v1/auth/me', (route) =>
    expired ? route.fulfill({ status: 401, json: { code: 'SESSION_EXPIRED' } }) : route.fallback(),
  );
  await page.route('**/api/v1/notifications/*/read', (route) => {
    expired = true;
    return route.fulfill({ status: 401, json: { code: 'SESSION_EXPIRED' } });
  });
  await page.route('**/api/v1/notifications?*', (route) =>
    route.fulfill({ json: { items: [{ id: 'notice', kind: 'DUE' }], totalElements: 1 } }),
  );
  await page.goto('/work/notifications');
  await page.getByRole('button', { name: /Open/ }).first().click();
  await page.getByRole('button', { name: 'Mark read', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByRole('button', { name: 'Review', exact: true }).click();
  await dialog.getByRole('button', { name: 'Confirm', exact: true }).click();
  await expect(page).toHaveURL(/\/login$/);
  await expect(page.getByRole('dialog')).toHaveCount(0);
});

test('group creation explains missing villages and does not send an invalid request', async ({
  page,
}) => {
  await fixture(page);
  let posted = 0;
  page.on('request', (request) => {
    if (request.method() === 'POST' && new URL(request.url()).pathname === '/api/v1/groups')
      posted++;
  });
  await page.goto('/work/groups');
  await page.getByRole('button', { name: 'Create group', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await expect(dialog.getByText('No villages are available.', { exact: false })).toBeVisible();
  await dialog.getByLabel('Code', { exact: false }).fill('G');
  await dialog.getByLabel('Name', { exact: false }).fill('Synthetic group');
  await dialog.getByLabel('Reason', { exact: false }).fill('Test');
  await dialog.getByRole('button', { name: 'Review', exact: true }).click();
  await expect(dialog.getByRole('button', { name: 'Confirm', exact: true })).toHaveCount(0);
  expect(posted).toBe(0);
  await expect(dialog.getByRole('alert').filter({ hasText: 'letters, numbers' })).toBeVisible();
});

test('group village picker excludes districts', async ({ page }) => {
  await fixture(page);
  await page.route('**/api/v1/geographical-units*', (route) =>
    route.fulfill({
      json: {
        items: [
          { id: 'district', name: 'Synthetic district', type: 'DISTRICT' },
          { id: 'village', name: 'Synthetic village', type: 'VILLAGE' },
        ],
        totalElements: 2,
      },
    }),
  );
  await page.goto('/work/groups');
  await page.getByRole('button', { name: 'Create group', exact: true }).click();
  const select = page.getByRole('dialog').getByLabel('Village', { exact: false });
  await expect(select.locator('option')).toHaveCount(2);
  await expect(select.locator('option', { hasText: 'Synthetic district' })).toHaveCount(0);
});

test('user creation validates first and submits the supported contract', async ({ page }) => {
  await fixture(page);
  let posted = 0;
  page.on('request', (request) => {
    if (request.method() === 'POST' && new URL(request.url()).pathname === '/api/v1/users')
      posted++;
  });
  await page.goto('/work/users');
  await page.getByRole('button', { name: 'Create user', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('Login', { exact: false }).fill('test leader');
  await dialog.getByLabel('Temporary password', { exact: false }).fill('short');
  await dialog.getByLabel('Reason', { exact: false }).fill('Create test staff');
  await dialog.getByRole('button', { name: 'Review', exact: true }).click();
  expect(posted).toBe(0);
  await expect(dialog.getByRole('button', { name: 'Confirm', exact: true })).toHaveCount(0);
  await dialog.getByLabel('Login', { exact: false }).fill('test-leader');
  await dialog.getByLabel('Temporary password', { exact: false }).fill('Valid-Test-Password-2026');
  await dialog.getByRole('button', { name: 'Review', exact: true }).click();
  const sent = page.waitForRequest(
    (r) => r.method() === 'POST' && new URL(r.url()).pathname === '/api/v1/users',
  );
  await dialog.getByRole('button', { name: 'Confirm', exact: true }).click();
  expect((await sent).postDataJSON()).toEqual({
    login: 'test-leader',
    temporaryPassword: 'Valid-Test-Password-2026',
    reason: 'Create test staff',
  });
  await expect(dialog.getByRole('status')).toContainText('Saved successfully');
});
