import { chromium, expect } from '@playwright/test';
import { mkdir, readFile, writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { resources } from '../src/app/features/workspace/catalog.ts';

const base = process.env.SHG_ACCEPTANCE_URL;
const output = process.env.SHG_ACCEPTANCE_REPORT;
if (!/^https:\/\/localhost:\d+$/.test(base ?? '') || !output)
  throw new Error('Isolated acceptance URL/report required.');
await mkdir(join(output, 'screenshots'), { recursive: true });
await mkdir(join(output, 'fixtures'), { recursive: true });
const evidence = {
  startedAt: new Date().toISOString(),
  url: base,
  fixture: 'SAMPLE ONLY — not customer or bank data',
  steps: [],
  requests: [],
  snapshots: {},
  errors: [],
};
const secretValues = new Set();
const safe = (value) => {
  let text = String(value);
  for (const secret of secretValues) if (secret) text = text.replaceAll(secret, '[redacted]');
  return text.slice(0, 4000);
};
async function save() {
  await writeFile(join(output, 'evidence.json'), JSON.stringify(evidence, null, 2));
}
async function step(name, task) {
  console.log('TEST ' + name);
  const item = { name, startedAt: new Date().toISOString(), status: 'RUNNING' };
  evidence.steps.push(item);
  await save();
  try {
    const result = await task();
    item.status = 'PASS';
    item.finishedAt = new Date().toISOString();
    await save();
    return result;
  } catch (error) {
    if (activeActor && !name.toLowerCase().includes('recovery'))
      await activeActor.page
        .screenshot({
          path: join(output, 'screenshots', 'failure-' + evidence.steps.length + '.png'),
          fullPage: true,
        })
        .catch(() => {});
    item.status = 'FAIL';
    item.error = safe(error.stack ?? error);
    item.finishedAt = new Date().toISOString();
    await save();
    throw error;
  }
}
const browser = await chromium.launch({
  ...(process.platform === 'win32' ? { channel: 'chrome' } : {}),
  args: ['--ignore-certificate-errors'],
});
const actors = {};
let activeActor;
const samplePassword = 'Uat-Staff-Password-2026';
const temporary = 'Uat-Temporary-Password-2026';
secretValues.add(samplePassword);
secretValues.add(temporary);
const parts = new Intl.DateTimeFormat('en', {
  timeZone: 'Asia/Kolkata',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
}).formatToParts(new Date());
const part = (key) => parts.find((p) => p.type === key).value;
const today = `${part('year')}-${part('month')}-${part('day')}`;
const yesterday = new Date(Date.parse(today + 'T00:00:00Z') - 86400000).toISOString().slice(0, 10);
const escaped = (value) => value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
const labelRegex = (value) => new RegExp('^' + escaped(value) + '\\s*\\*?$');
function route(path, context) {
  return path.replace(/\{([^}]+)\}/g, (_, key) => {
    if (context[key] === undefined) throw new Error('Missing route ' + key + ' in ' + path);
    return encodeURIComponent(context[key]);
  });
}
async function actor(login, password = samplePassword) {
  const context = await browser.newContext({
    ignoreHTTPSErrors: true,
    viewport: { width: 1440, height: 1000 },
    serviceWorkers: 'block',
  });
  context.setDefaultTimeout(20000);
  const page = await context.newPage();
  page.on('pageerror', (error) =>
    evidence.errors.push({ actor: login, message: safe(error.message) }),
  );
  const value = { login, password, context, page };
  actors[login] = value;
  return value;
}
async function login(a, password = a.password) {
  await a.page.goto(base + '/login');
  await a.page.getByLabel('Login', { exact: true }).fill(a.login);
  await a.page.getByLabel('Password', { exact: true }).fill(password);
  await a.page.getByRole('button', { name: 'Sign in', exact: true }).click();
  await expect(a.page).toHaveURL(/\/(dashboard|change-password)$/);
  if (a.page.url().endsWith('/change-password')) {
    await a.page.getByLabel('Current password', { exact: true }).fill(password);
    await a.page.getByLabel('New password', { exact: true }).fill(a.password);
    await a.page.getByLabel('Confirm new password', { exact: true }).fill(a.password);
    await a.page.getByRole('button', { name: 'Save password', exact: true }).click();
    await expect(a.page).toHaveURL(/\/login$/);
    await login(a, a.password);
  }
  a.id = (await api(a, '/auth/me')).id;
}
async function api(a, path, method = 'GET', data, expected = 200, key) {
  const headers = {};
  if (!['GET', 'HEAD'].includes(method)) {
    const csrf = await (await a.context.request.get(base + '/api/v1/auth/csrf')).json();
    headers[csrf.headerName] = csrf.token;
    if (key) headers['Idempotency-Key'] = key;
  }
  const response = await a.context.request.fetch(base + '/api/v1' + path, {
    method,
    data,
    headers,
  });
  const type = response.headers()['content-type'] ?? '';
  const result = type.includes('json') ? await response.json() : await response.body();
  evidence.requests.push({
    actor: a.login,
    method,
    path,
    status: response.status(),
    expected,
    code: result?.code,
  });
  if (response.status() !== expected)
    throw new Error(
      `${method} ${path}: expected ${expected}, got ${response.status()} ${result?.code ?? ''}`,
    );
  return result;
}
async function workspace(a, key, context = {}, allowMissing = false) {
  activeActor = a;
  const resource = resources.find((r) => r.key === key);
  if (!resource) throw new Error('Unknown resource ' + key);
  await a.page.goto(base + '/work/' + key + '?' + new URLSearchParams(context));
  await expect(a.page.getByRole('heading', { name: resource.title, exact: true })).toBeVisible();
  await expect(a.page.locator('.loading')).toHaveCount(0);
  if (!allowMissing) await expect(a.page.locator('main .error')).toHaveCount(0);
  return resource;
}
async function fill(root, field, value) {
  if (value === undefined) return;
  if (field.type === 'array') {
    const box = root.getByRole('group', { name: field.label, exact: true });
    while ((await box.locator('section.array-row').count()) < value.length) {
      const count = await box.locator('section.array-row').count();
      await box.getByRole('button', { name: 'Add row', exact: true }).click();
      await expect(box.locator('section.array-row')).toHaveCount(count + 1);
    }
    while ((await box.locator('section.array-row').count()) > value.length) {
      const count = await box.locator('section.array-row').count();
      await box
        .locator('section.array-row')
        .last()
        .getByRole('button', { name: 'Remove row' })
        .click();
      await expect(box.locator('section.array-row')).toHaveCount(count - 1);
    }
    for (let i = 0; i < value.length; i++)
      for (const child of field.children)
        await fill(box.locator('section.array-row').nth(i), child, value[i][child.key]);
    return;
  }
  const input = root.getByLabel(labelRegex(field.label)).first();
  if (field.type === 'checkbox') await input.setChecked(!!value);
  else if (field.type === 'select' || field.type === 'multi') {
    const wanted = field.type === 'multi' ? value : [value ?? ''];
    const match = (options, values) =>
      values.map(
        (v) =>
          options.find(
            (o) =>
              o.value === v ||
              o.textContent === v.replaceAll('_', ' ') ||
              o.value.endsWith("'" + v + "'"),
          )?.value,
      );
    await expect
      .poll(async () =>
        (await input.locator('option').evaluateAll(match, wanted)).every((v) => v !== undefined),
      )
      .toBe(true);
    await input.selectOption(await input.locator('option').evaluateAll(match, wanted));
  } else if (field.type === 'file') await input.setInputFiles(value);
  else await input.fill(value === null ? '' : String(value));
}
async function command(a, resourceKey, actionLabel, values = {}, options = {}) {
  const context = options.context ?? {};
  const resource = await workspace(a, resourceKey, context, options.allowMissing);
  if (options.includeInactive) {
    await a.page.getByLabel('Include inactive', { exact: true }).check();
    await a.page.getByRole('button', { name: 'Apply filters', exact: true }).click();
    await expect(a.page.locator('.loading')).toHaveCount(0);
  }
  const action = [...(resource.actions ?? []), ...(resource.rowActions ?? [])].find(
    (x) => x.label === actionLabel,
  );
  if (!action) throw new Error('No action ' + actionLabel);
  let row = {};
  if (options.id) {
    const response = await api(
      a,
      route(resource.path, context) +
        (resource.path.includes('?') ? '&' : '?') +
        'size=20&page=0' +
        (options.includeInactive ? '&includeInactive=true' : ''),
    );
    const index = response.items.findIndex(
      (r) => (r.id ?? r.requestId ?? r.submissionId) === options.id,
    );
    if (index < 0) throw new Error('Record missing from ' + resourceKey + ': ' + options.id);
    row = response.items[index];
    await a.page.locator('tbody tr').nth(index).getByRole('button', { name: /^Open/ }).click();
  }
  await a.page.getByRole('button', { name: actionLabel, exact: true }).click();
  const dialog = a.page.getByRole('dialog');
  for (const field of action.fields) await fill(dialog, field, values[field.key]);
  if (process.env.SHG_MANUAL_SCREENSHOTS === '1') {
    await dialog.locator('mat-dialog-content').evaluateAll(nodes => nodes.forEach(n => n.scrollTop = 0));
    await a.page.screenshot({ path: join(output, 'screenshots', 'manual-' + resourceKey + '-' + actionLabel.replace(/[^a-zA-Z0-9]/g, '-') + '.png'), animations: 'disabled' });
  }
  await dialog.getByRole('button', { name: 'Review', exact: true }).click();
  await expect(dialog.getByRole('button', { name: 'Confirm', exact: true })).toBeVisible();
  if (process.env.SHG_MANUAL_SCREENSHOTS === '1' && resourceKey === 'groups' && actionLabel === 'Create group') {
    await a.page.screenshot({ path: join(output, 'screenshots', 'manual-review-confirm.png'), animations: 'disabled' });
  }
  const substitutions = { ...context, ...row };
  for (const [key, value] of Object.entries(values))
    if (key.startsWith('$')) substitutions[key.slice(1)] = value;
  const path = route(action.path, substitutions);
  const method = action.method ?? (action.read && action.download ? 'GET' : 'POST');
  const pending = a.page.waitForResponse(
    (r) => new URL(r.url()).pathname === '/api/v1' + path && r.request().method() === method,
  );
  const downloaded = action.download ? a.page.waitForEvent('download') : null;
  await dialog.getByRole('button', { name: 'Confirm', exact: true }).click();
  const response = await pending;
  evidence.requests.push({
    actor: a.login,
    method,
    path,
    status: response.status(),
    via: 'browser UI',
  });
  if (response.status() >= 400) {
    const problem = await response.json();
    throw new Error(
      actionLabel +
        ' failed: HTTP ' +
        response.status() +
        ' ' +
        problem.code +
        ' ' +
        problem.detail,
    );
  }
  if (downloaded) {
    const download = await downloaded;
    const file = join(output, 'fixtures', resourceKey + '-export.csv');
    await download.saveAs(file);
    await expect(dialog).toHaveCount(0);
    return { file };
  }
  const result = await response.json().catch(() => ({}));
  if (result.token) secretValues.add(result.token);
  await expect(dialog.locator('.error')).toHaveCount(0);
  await expect(dialog.getByRole('status')).toContainText(
    action.read ? 'Preview loaded' : 'Saved successfully',
  );
  await dialog.getByRole('button', { name: 'Close', exact: true }).click();
  return result;
}
const reason = 'SAMPLE ONLY: full-cycle acceptance';
async function run(a, resource, action, values = {}, options = {}) {
  return command(a, resource, action, { reason, ...values }, options);
}
async function shot(a, name) {
  await a.page.screenshot({ path: join(output, 'screenshots', name + '.png'), fullPage: true, animations: 'disabled' });
}
async function proof(name, amount, pdf = false) {
  const page = await browser.newPage({ viewport: { width: 720, height: 440 } });
  await page.setContent(
    `<html><body style="font:22px Arial;padding:30px"><h1>SAMPLE ONLY</h1><p>Synthetic bank receipt / evidence</p><p>Reference: ${name}</p><p>Amount INR ${amount}</p><p>Date: ${today}</p><p>Acceptance fixture; not a real bank record.</p></body></html>`,
  );
  const path = join(output, 'fixtures', name + (pdf ? '.pdf' : '.png'));
  if (pdf) await page.pdf({ path, format: 'A4' });
  else await page.screenshot({ path });
  await page.close();
  return path;
}
async function summary(a, loan, name) {
  const s = await api(a, '/loans/' + loan + '/financial-summary');
  evidence.snapshots[name] = s;
  await save();
  return s;
}

let root, leader, assistant, finalAdmin, reconciler, co, outsider;
let village,
  foreignVillage,
  group,
  foreignGroup,
  bank,
  branch,
  loan,
  secondary,
  foreignLoan,
  installments;
try {
  await step('Authentication: bootstrap, forced password change and secure session', async () => {
    const temporaryRoot = (
      await readFile(join(process.env.SHG_ACCEPTANCE_DIRECTORY, 'bootstrap_password'), 'utf8')
    ).trim();
    secretValues.add(temporaryRoot);
    root = await actor('uat-admin', 'Uat-Root-Password-2026');
    secretValues.add(root.password);
    await login(root, temporaryRoot);
    const me = await api(root, '/auth/me');
    expect(me.passwordChangeRequired).toBe(false);
    const cookies = await root.context.cookies();
    const session = cookies.find((c) => c.name === '__Host-SHGSESSION');
    expect(session.secure).toBe(true);
    expect(session.httpOnly).toBe(true);
  });
  await step('Geography: full hierarchy and independent second village', async () => {
    let parent = null;
    for (const [code, name, type] of [
      ['UAT-STATE', 'Sample State', 'STATE'],
      ['UAT-DIST', 'Sample District', 'DISTRICT'],
      ['UAT-BLOCK', 'Sample Block', 'BLOCK'],
      ['UAT-PANCH', 'Sample Panchayat', 'PANCHAYAT'],
    ]) {
      parent = (await run(root, 'geography', 'Create area', { code, name, type, parentId: parent }))
        .id;
    }
    village = await run(root, 'geography', 'Create area', {
      code: 'UAT-V1',
      name: 'Sample Village One',
      type: 'VILLAGE',
      parentId: parent,
    });
    foreignVillage = await run(root, 'geography', 'Create area', {
      code: 'UAT-V2',
      name: 'Sample Village Two',
      type: 'VILLAGE',
      parentId: parent,
    });
  });
  await step('Groups: create, edit, activate, deactivate and reactivate', async () => {
    group = await run(root, 'groups', 'Create group', {
      code: 'UAT-G1',
      name: 'Sample Women SHG One',
      villageId: village.id,
      formationDate: yesterday,
    });
    foreignGroup = await run(root, 'groups', 'Create group', {
      code: 'UAT-G2',
      name: 'Sample Women SHG Two',
      villageId: foreignVillage.id,
    });
    group = await run(
      root,
      'groups',
      'Edit group',
      { name: 'Sample Women SHG One Updated' },
      { id: group.id },
    );
    for (const status of ['ACTIVE', 'INACTIVE', 'ACTIVE'])
      group = await run(root, 'groups', 'Change status', { status }, { id: group.id });
    foreignGroup = await run(
      root,
      'groups',
      'Change status',
      { status: 'ACTIVE' },
      { id: foreignGroup.id },
    );
    await shot(root, 'groups');
  });
  await step(
    'Users and dynamic roles: separate makers, reviewers, Admins, CO and CRP',
    async () => {
      const roleList = await api(root, '/roles?size=100');
      const grants = {
        SHG_LEADER: [
          'GROUP_VIEW',
          'MEMBER_VIEW',
          'MEMBER_CREATE',
          'MEMBER_UPDATE',
          'MEMBER_CONTACT_VIEW',
          'LOAN_VIEW',
          'LOAN_CREATE',
          'LOAN_UPDATE',
          'LOAN_SCHEDULE_MANAGE',
          'REPAYMENT_VIEW',
          'REPAYMENT_RECORD',
          'REPAYMENT_MANAGE',
          'REPAYMENT_VERIFY',
          'REPORT_VIEW',
          'REPORT_EXPORT',
          'FOLLOWUP_RECORD',
          'RECONCILIATION_VIEW',
          'LOAN_CLOSURE_VIEW',
          'LOAN_CLOSURE_REQUEST',
        ],
        ASSISTANT: [
          'GROUP_VIEW',
          'MEMBER_VIEW',
          'LOAN_VIEW',
          'REPAYMENT_VIEW',
          'REPAYMENT_VERIFY',
          'REPAYMENT_REJECT',
          'RECONCILIATION_VIEW',
          'LOAN_CLOSURE_VIEW',
          'LOAN_CLOSURE_VERIFY',
          'REPORT_VIEW',
        ],
        CO: [
          'GROUP_VIEW',
          'MEMBER_VIEW',
          'LOAN_VIEW',
          'REPAYMENT_VIEW',
          'REPORT_VIEW',
          'FOLLOWUP_RECORD',
        ],
        CRP: ['GROUP_VIEW', 'MEMBER_VIEW', 'LOAN_VIEW', 'REPAYMENT_VIEW', 'REPORT_VIEW'],
      };
      for (const [code, permissions] of Object.entries(grants)) {
        const role = roleList.items.find((r) => r.code === code);
        if (!role) throw new Error('Missing built-in role ' + code);
        await run(root, 'roles', 'Set permissions', { permissions }, { id: role.id });
      }
      const people = [
        ['uat-leader', 'SHG_LEADER', 'GROUP', group.id],
        ['uat-assistant', 'ASSISTANT', 'GROUP', group.id],
        ['uat-final-admin', 'ADMIN', 'ORGANIZATION', null],
        ['uat-reconciler', 'ADMIN', 'ORGANIZATION', null],
        ['uat-co', 'CO', 'GROUP', group.id],
        ['uat-crp', 'CRP', 'GROUP', foreignGroup.id],
      ];
      for (const [name, code, scopeKind, scopeId] of people) {
        const user = await run(root, 'users', 'Create user', {
          login: name,
          temporaryPassword: temporary,
        });
        await run(
          root,
          'assignments',
          'Assign role',
          { roleId: roleList.items.find((r) => r.code === code).id, scopeKind, scopeId },
          { context: { userId: user.id } },
        );
        const a = await actor(name);
        await login(a, temporary);
      }
      leader = actors['uat-leader'];
      assistant = actors['uat-assistant'];
      finalAdmin = actors['uat-final-admin'];
      reconciler = actors['uat-reconciler'];
      co = actors['uat-co'];
      outsider = actors['uat-crp'];
      expect((await api(leader, '/groups')).items.map((g) => g.id)).toEqual([group.id]);
      expect((await api(outsider, '/groups')).items.map((g) => g.id)).toEqual([foreignGroup.id]);
      await api(outsider, '/groups/' + group.id, 'GET', undefined, 404);
    },
  );
  await step(
    'Members: ten registrations, private contact update, exit/rejoin and history',
    async () => {
      const members = [];
      for (let number = 1; number <= 10; number++)
        members.push(
          await run(leader, 'members', 'Register member', {
            $groupId: group.id,
            name: 'Sample Member ' + String(number).padStart(2, '0'),
            startDate: yesterday,
            villageId: village.id,
          }),
        );
      const first = members[0];
      await run(
        root,
        'members',
        'Update contacts',
        { mobile: '9000000001', address: 'Synthetic test address', villageId: village.id },
        { id: first.memberId },
      );
      const memberships = await api(root, '/groups/' + group.id + '/memberships');
      const membership = memberships.items.find((m) => m.memberId === first.memberId);
      await run(
        root,
        'memberships',
        'End membership',
        { endDate: today },
        { context: { groupId: group.id }, id: membership.id },
      );
      await run(
        root,
        'memberships',
        'Add existing member',
        { memberId: first.memberId, startDate: today },
        { context: { groupId: group.id } },
      );
      expect((await api(leader, '/members?groupId=' + group.id)).totalElements).toBe(10);
      const hidden = await api(assistant, '/members/' + first.memberId);
      expect(hidden.contactsVisible).toBe(false);
      expect(hidden.contacts).toBeNull();
      await shot(leader, 'members');
    },
  );
  await step('Bank and branch management', async () => {
    bank = await run(root, 'banks', 'Create bank', {
      code: 'UAT-BANK',
      name: 'Sample Acceptance Bank',
    });
    branch = await run(
      root,
      'branches',
      'Create branch',
      { code: 'UAT-BR', name: 'Sample Main Branch', routingReference: 'SAMPLE-ROUTING' },
      { context: { bankId: bank.id } },
    );
    await run(
      root,
      'banks',
      'Edit bank',
      { name: 'Sample Acceptance Bank Updated', active: false },
      { id: bank.id },
    );
    expect((await api(root, '/banks')).items.some((b) => b.id === bank.id)).toBe(false);
    await run(root, 'banks', 'Edit bank', { active: true }, { id: bank.id, includeInactive: true });
    await run(
      root,
      'branches',
      'Edit branch',
      { active: false },
      { context: { bankId: bank.id }, id: branch.id },
    );
    await run(
      root,
      'branches',
      'Edit branch',
      { active: true },
      { context: { bankId: bank.id }, id: branch.id, includeInactive: true },
    );
  });
  const terms = (amount) => ({
    'terms.effectiveFrom': today,
    'terms.sanctionedAmount': amount,
    'terms.disbursedAmount': amount,
    'terms.sanctionDate': yesterday,
    'terms.disbursementDate': yesterday,
    'terms.tenure': 'Sample bank supplied schedule',
    'terms.frequency': 'AS_BANK_SCHEDULE',
    'terms.sourceReference': 'SAMPLE-LETTER',
  });
  async function register(a, g, reference, amount, rows) {
    const captured = await run(a, 'loans', 'Register loan', {
      $groupId: g,
      $bankId: bank.id,
      branchId: branch.id,
      registrationReference: reference,
      ...terms(amount),
    });
    const schedule = await run(
      a,
      'schedules',
      'Capture bank schedule',
      {
        termsVersionId: captured.versionId,
        effectiveFrom: today,
        sourceReference: 'SAMPLE-SCHEDULE',
        expectedVersion: captured.loanVersion,
        installments: rows,
      },
      { context: { loanId: captured.loanId } },
    );
    const setting = await run(
      root,
      'loans',
      'Select allocation mode',
      { mode: 'MANUAL' },
      { id: captured.loanId },
    );
    await run(
      root,
      'loans',
      'Activate loan',
      {
        termsVersionId: captured.versionId,
        scheduleVersionId: schedule.versionId,
        allocationSettingId: setting.settingId,
      },
      { id: captured.loanId },
    );
    return captured.loanId;
  }
  await step('Multiple loans: source terms, schedules and separate Admin activation', async () => {
    loan = await register(leader, group.id, 'UAT-LOAN-MAIN', '1000.00', [
      { installmentNumber: 1, dueDate: yesterday, total: '400.00' },
      { installmentNumber: 2, dueDate: today, total: '600.00' },
    ]);
    secondary = await register(leader, group.id, 'UAT-LOAN-SECOND', '250.00', [
      { installmentNumber: 1, dueDate: today, total: '250.00' },
    ]);
    foreignLoan = await register(root, foreignGroup.id, 'UAT-LOAN-FOREIGN', '125.00', [
      { installmentNumber: 1, dueDate: yesterday, total: '125.00' },
    ]);
    installments = (await api(root, '/loans/' + loan + '/financial-installments')).items;
    expect((await summary(root, loan, 'initial')).scheduledUnpaidTotal).toBe('1000.00');
    await api(outsider, '/loans/' + loan, 'GET', undefined, 404);
  });
  await step('Follow-up creation, correction, staff assignment and retained history', async () => {
    const entry = await run(
      leader,
      'followups',
      'Record follow-up',
      {
        expectedRevision: 0,
        assignedUserId: co.id,
        followupDate: today,
        method: 'PHONE',
        outcome: 'Contacted',
        remarks: 'Sample no-payment follow-up',
        noPaymentReported: true,
      },
      { context: { loanId: loan, groupId: group.id } },
    );
    await run(
      leader,
      'followups',
      'Revise follow-up',
      { outcome: 'Follow-up corrected', remarks: 'Retained correction', noPaymentReported: true },
      { context: { loanId: loan, groupId: group.id }, id: entry.id },
    );
    expect(
      (await api(root, '/loans/' + loan + '/followups/' + entry.id + '/revisions')).totalElements,
    ).toBe(2);
  });
  await step(
    'Notifications: policy, manual delivery, scheduled enrollment, inbox/read and attempts',
    async () => {
      await run(
        root,
        'policy',
        'Configure reminders',
        { expectedRevision: 0, enabled: true, intervalHours: 24, upcomingDays: 0 },
        { context: { loanId: loan }, allowMissing: true },
      );
      await run(
        root,
        'policy',
        'Send installment reminder',
        { recipientId: co.id },
        { context: { loanId: loan } },
      );
      const inbox = await api(co, '/notifications');
      expect(inbox.totalElements).toBeGreaterThan(0);
      await run(co, 'notifications', 'Mark read', {}, { id: inbox.items[0].id });
      await run(
        root,
        'reminder-schedules',
        'Configure scheduled reminder',
        {
          $recipientId: leader.id,
          $category: 'INSTALLMENTS',
          expectedRevision: 0,
          enabled: true,
          policyRevision: 1,
          pollMinutes: 1,
        },
        { context: { loanId: loan } },
      );
      await expect
        .poll(
          async () =>
            (await api(root, '/loans/' + loan + '/reminder-schedule-attempts')).totalElements,
          { timeout: 30000 },
        )
        .toBeGreaterThan(0);
    },
  );
  const posted = [];
  async function draft(a, amount, reference, targetLoan = loan) {
    return run(a, 'payments', 'Record payment', {
      $loanId: targetLoan,
      'facts.paymentDate': today,
      'facts.amount': amount,
      'facts.paymentMode': 'BANK_TRANSFER',
      'facts.bankReference': reference,
    });
  }
  async function attach(a, d, amount, suffix) {
    const file = await proof(suffix, amount, suffix.includes('pdf'));
    const uploaded = await run(
      a,
      'evidence',
      'Upload receipt',
      { file },
      { context: { draftId: d.draftId, version: d.version } },
    );
    await run(
      a,
      'evidence',
      'Scan receipt',
      {},
      { context: { draftId: d.draftId }, id: uploaded.evidenceId },
    );
    const list = await api(a, '/repayment-drafts/' + d.draftId + '/evidence');
    expect(list.items.find((x) => x.id === uploaded.evidenceId).status).toBe('CLEAN');
    return uploaded.evidenceId;
  }
  async function submit(a, d, evidenceId) {
    return run(a, 'payments', 'Submit payment', { evidenceIds: [evidenceId] }, { id: d.draftId });
  }
  async function postPayment(
    amount,
    reference,
    installment,
    unapplied = '0.00',
    targetLoan = loan,
  ) {
    const d = await draft(leader, amount, reference, targetLoan);
    const e = await attach(leader, d, amount, reference);
    const s = await submit(leader, d, e);
    const before = await api(root, '/loans/' + targetLoan + '/financial-summary');
    await run(
      assistant,
      'verification',
      'Review payment',
      { verdict: 'VERIFIED' },
      { id: s.submissionId },
    );
    const verified = await api(root, '/repayment-submissions/' + s.submissionId);
    expect(
      (await api(root, '/loans/' + targetLoan + '/financial-summary')).scheduledUnpaidTotal,
    ).toBe(before.scheduledUnpaidTotal);
    const fields = {
      expectedDraftVersion: verified.currentDraftVersion,
      expectedPlanRevision: 0,
      lines: [{ installmentId: installment.id, amount: unapplied === '25.00' ? '50.00' : amount }],
      unappliedAmount: unapplied,
      advanceRequested: false,
      bankSourceReference: 'SAMPLE-BANK-ALLOCATION',
    };
    await run(root, 'plans', 'Preview allocation', fields, {
      context: { submissionId: s.submissionId, currentDraftVersion: verified.currentDraftVersion },
    });
    const plan = await run(root, 'plans', 'Prepare allocation plan', fields, {
      context: { submissionId: s.submissionId, currentDraftVersion: verified.currentDraftVersion },
    });
    expect(
      (await api(root, '/loans/' + targetLoan + '/financial-summary')).scheduledUnpaidTotal,
    ).toBe(before.scheduledUnpaidTotal);
    const approved = await run(
      finalAdmin,
      'approvals',
      'Final Admin decision',
      {
        verdict: 'APPROVED',
        planId: plan.planId,
        expectedPlanRevision: plan.revision,
        bankAllocationConfirmed: true,
        advanceApproved: false,
      },
      { id: s.submissionId },
    );
    const event = {
      submissionId: s.submissionId,
      draftId: d.draftId,
      planId: plan.planId,
      batchId: approved.ledgerBatchId,
      amount,
      reference,
      loanId: targetLoan,
    };
    posted.push(event);
    return event;
  }
  await step('Repayment draft cancellation and non-posting boundary', async () => {
    const d = await draft(leader, '10.00', 'UAT-CANCEL');
    await run(leader, 'payments', 'Cancel draft', {}, { id: d.draftId });
    expect((await summary(root, loan, 'cancelled-draft')).scheduledUnpaidTotal).toBe('1000.00');
  });
  await step(
    'Receipt required, real PNG/PDF scan, return/correct/resubmit and rejection',
    async () => {
      const d = await draft(leader, '50.00', 'UAT-RETURN');
      await api(
        leader,
        '/repayment-drafts/' + d.draftId + '/submissions',
        'POST',
        { expectedVersion: d.version, evidenceIds: [], reason },
        400,
        crypto.randomUUID(),
      );
      let e = await attach(leader, d, '50.00', 'uat-return-pdf');
      let s = await submit(leader, d, e);
      await api(
        leader,
        '/repayment-submissions/' + s.submissionId + '/verification-decisions',
        'POST',
        { verdict: 'VERIFIED', expectedVersion: s.draftVersion, reason },
        403,
        crypto.randomUUID(),
      );
      await run(
        assistant,
        'verification',
        'Review payment',
        { verdict: 'RETURNED_FOR_CORRECTION' },
        { id: s.submissionId },
      );
      const revised = await run(
        leader,
        'payments',
        'Correct payment',
        { 'facts.amount': '51.00' },
        { id: d.draftId },
      );
      expect(
        (await api(leader, '/repayment-drafts/' + d.draftId + '/evidence-requirement'))
          .uploadRequirementSatisfied,
      ).toBe(false);
      e = await attach(leader, revised, '51.00', 'uat-corrected');
      s = await submit(leader, revised, e);
      await run(
        assistant,
        'verification',
        'Review payment',
        { verdict: 'REJECTED' },
        { id: s.submissionId },
      );
      expect((await summary(root, loan, 'rejected-payment')).scheduledUnpaidTotal).toBe('1000.00');
    },
  );
  let original;
  await step('Payment approval and official ledger posting with independent actors', async () => {
    original = await postPayment('400.00', 'UAT-P1', installments[0]);
    expect((await summary(root, loan, 'first-approved')).scheduledUnpaidTotal).toBe('600.00');
    await workspace(root, 'ledger', { submissionId: original.submissionId });
    await shot(root, 'approved-ledger');
  });
  let reversal;
  await step(
    'Full reversal: bank proof, second Admin approval and compensating ledger',
    async () => {
      const request = await run(
        root,
        'ledger',
        'Request full reversal',
        {
          originalBatchId: original.batchId,
          expectedRequestRevision: 0,
          bankEvidenceReference: 'UAT-REV1',
        },
        { context: { submissionId: original.submissionId } },
      );
      const context = {
        submissionId: original.submissionId,
        requestId: request.requestId,
        revision: 1,
      };
      const e = await run(
        root,
        'reversal-proof',
        'Upload bank evidence',
        { file: await proof('uat-reversal', '400.00') },
        { context },
      );
      await run(root, 'reversal-proof', 'Scan evidence', {}, { context, id: e.id });
      await api(
        root,
        '/repayment-submissions/' +
          original.submissionId +
          '/reversal-requests/' +
          request.requestId +
          '/decisions',
        'POST',
        {
          verdict: 'APPROVED',
          expectedRequestRevision: 1,
          evidenceIds: [e.id],
          bankReversalConfirmed: true,
          reason,
        },
        403,
        crypto.randomUUID(),
      );
      reversal = await run(
        finalAdmin,
        'reversals',
        'Decide reversal',
        { verdict: 'APPROVED', evidenceIds: [e.id], bankReversalConfirmed: true },
        { context: { submissionId: original.submissionId }, id: request.requestId },
      );
      expect((await summary(root, loan, 'reversed')).scheduledUnpaidTotal).toBe('1000.00');
      await workspace(root, 'reversal-ledger', {
        submissionId: original.submissionId,
        requestId: request.requestId,
      });
    },
  );
  await step(
    'Replacement and partial repayments settle the approved schedule exactly',
    async () => {
      await postPayment('400.00', 'UAT-P1-REPLACED', installments[0]);
      await postPayment('250.00', 'UAT-P2-PART', installments[1]);
      expect((await summary(root, loan, 'partial')).scheduledUnpaidTotal).toBe('350.00');
      await postPayment('350.00', 'UAT-P2-FINAL', installments[1]);
      const s = await summary(root, loan, 'fully-paid');
      expect(s.scheduledUnpaidTotal).toBe('0.00');
      expect(s.netReceiptTotal).toBe('1000.00');
      expect(s.reversedReceiptTotal).toBe('400.00');
    },
  );
  await step('Unapplied funds remain separate and prevent premature closure', async () => {
    const row = (await api(root, '/loans/' + secondary + '/financial-installments')).items[0];
    await postPayment('75.00', 'UAT-UNAPPLIED', row, '25.00', secondary);
    const s = await summary(root, secondary, 'unapplied-secondary');
    expect(s.scheduledUnpaidTotal).toBe('200.00');
    expect(s.unappliedTotal).toBe('25.00');
    const eligibility = await api(root, '/loans/' + secondary + '/closure-eligibility');
    expect(eligibility.blockers.length).toBeGreaterThan(0);
  });
  await step(
    'Bank reconciliation: preview/import, independent matching, unlink/rematch and zero movement difference',
    async () => {
      const entries = [
        ...posted
          .filter((x) => x.loanId === loan)
          .map((x, i) => ({
            id: 'UAT-TX-' + i,
            kind: 'PAYMENT',
            amount: x.amount,
            reference: x.reference,
            event: x.batchId,
          })),
        {
          id: 'UAT-TX-REV',
          kind: 'PAYMENT_REVERSAL',
          amount: '400.00',
          reference: 'UAT-REV1',
          event: reversal.reversalBatchId,
        },
      ];
      const csv =
        [
          'transaction_id,booking_date,value_date,kind,amount,currency,reference',
          ...entries.map((e) =>
            [e.id, today, today, e.kind, e.amount, 'INR', e.reference].join(','),
          ),
        ].join('\r\n') + '\r\n';
      const file = join(output, 'fixtures', 'sample-bank-statement.csv');
      await writeFile(file, csv);
      const values = {
        file,
        periodFrom: today,
        periodTo: today,
        expectedImportRevision: 0,
        statementReference: 'SAMPLE-BANK-STATEMENT',
        bankIdentityConfirmed: true,
      };
      const preview = await run(root, 'statements', 'Preview statement', values, {
        context: { loanId: loan },
      });
      expect(preview.canImport).toBe(true);
      await run(root, 'statements', 'Import statement', values, { context: { loanId: loan } });
      const transactions = (await api(root, '/loans/' + loan + '/bank-transactions?size=100'))
        .items;
      for (const entry of entries) {
        const transaction = transactions.find((t) => t.transactionId === entry.id);
        await run(
          reconciler,
          'transactions',
          'Match bank transaction',
          { eventId: entry.event, bankEvidenceConfirmed: true },
          { context: { loanId: loan }, id: transaction.id },
        );
      }
      const transaction = transactions[0];
      const matches = await api(
        reconciler,
        '/loans/' + loan + '/bank-transactions/' + transaction.id + '/matches',
      );
      await run(
        reconciler,
        'matches',
        'Unlink match',
        {},
        { context: { loanId: loan, transactionId: transaction.id }, id: matches.items[0].id },
      );
      await run(
        reconciler,
        'transactions',
        'Match bank transaction',
        {
          eventId: entries.find((e) => e.id === transaction.transactionId).event,
          bankEvidenceConfirmed: true,
        },
        { context: { loanId: loan }, id: transaction.id },
      );
      const s = await api(
        root,
        '/loans/' + loan + '/reconciliation-summary?from=' + today + '&to=' + today,
      );
      evidence.snapshots.reconciliation = s;
      expect(s.unmatchedBankTransactions).toBe(0);
      expect(s.unmatchedInternalEvents).toBe(0);
      expect(s.periodMovementDifference).toBe('0.00');
      expect(s.bankBalanceCertified).toBe(false);
    },
  );
  await step(
    'Loan closure: eligibility, real bank PDF, three different staff and final immutable state',
    async () => {
      const eligible = await api(leader, '/loans/' + loan + '/closure-eligibility');
      expect(eligible.blockers).toEqual([]);
      const request = await run(
        leader,
        'closure',
        'Request closure',
        {
          expectedRequestRevision: 0,
          expectedLoanVersion: eligible.loanVersion,
          bankClosureReference: 'SAMPLE-ZERO-BALANCE-LETTER',
          bankClosureDate: today,
          bankOutstandingAmount: '0.00',
        },
        { context: { loanId: loan } },
      );
      const context = { loanId: loan, requestId: request.requestId, revision: 1 };
      const file = await run(
        leader,
        'closure-proof',
        'Upload bank evidence',
        { file: await proof('uat-bank-closure-pdf', '0.00', true) },
        { context },
      );
      await run(leader, 'closure-proof', 'Scan evidence', {}, { context, id: file.id });
      const flags = {
        bankZeroBalanceConfirmed: true,
        allChargesSettled: true,
        bankStatementReconciled: true,
      };
      await run(
        assistant,
        'closure',
        'Verify closure',
        { verdict: 'VERIFIED', evidenceIds: [file.id], ...flags },
        { context: { loanId: loan }, id: request.requestId },
      );
      await run(
        finalAdmin,
        'closure',
        'Final Admin closure decision',
        { verdict: 'APPROVED', ...flags },
        { context: { loanId: loan }, id: request.requestId },
      );
      expect((await api(root, '/loans/' + loan)).status).toBe('CLOSED');
      expect((await api(root, '/groups/' + group.id)).status).toBe('ACTIVE');
      await api(
        leader,
        '/loans/' + loan + '/repayment-drafts',
        'POST',
        { facts: { paymentDate: today, amount: '1.00', paymentMode: 'BANK_TRANSFER' }, reason },
        409,
        crypto.randomUUID(),
      );
      await shot(finalAdmin, 'loan-closure');
    },
  );
  await step('Reports, audited CSV exports and scoped dashboard', async () => {
    for (const key of ['report-loans', 'report-payments']) {
      const result = await run(root, key, 'Export CSV');
      expect((await readFile(result.file, 'utf8')).length).toBeGreaterThan(100);
    }
    const scoped = await api(leader, '/reports/loans');
    expect(scoped.items.every((r) => r.groupId === group.id)).toBe(true);
    expect(scoped.items.length).toBe(2);
    await root.page.goto(base + '/dashboard');
    await expect(root.page.getByRole('heading', { name: 'Dashboard', exact: true })).toBeVisible();
    await shot(root, 'final-dashboard');
  });
  await step('User activation/deactivation and assisted password recovery', async () => {
    const user = await run(root, 'users', 'Create user', {
      login: 'uat-recovery',
      temporaryPassword: temporary,
    });
    await run(root, 'users', 'Deactivate user', {}, { id: user.id });
    await run(root, 'users', 'Activate user', {}, { id: user.id });
    const grant = await run(
      root,
      'users',
      'Issue password reset',
      { currentPassword: root.password },
      { id: user.id },
    );
    const recovering = await actor('uat-recovery');
    await recovering.page.goto(base + '/reset-password');
    await recovering.page.getByLabel('Reset token', { exact: true }).fill(grant.token);
    await recovering.page.getByLabel('New password', { exact: true }).fill(samplePassword);
    await recovering.page.getByLabel('Confirm new password', { exact: true }).fill(samplePassword);
    await recovering.page.getByRole('button', { name: 'Save password', exact: true }).click();
    await expect(recovering.page).toHaveURL(/\/login$/);
    await login(recovering);
  });
  await step('Every implemented workspace loads with a valid record context', async () => {
    const last = posted.filter((p) => p.loanId === loan).at(-1);
    const approval = await api(root, '/loans/' + loan + '/approval');
    const member = (await api(root, '/members?groupId=' + group.id)).items[0];
    const followup = (await api(root, '/loans/' + loan + '/followups')).items[0];
    const closing = (await api(root, '/loans/' + loan + '/closure-requests')).items[0];
    const reversalRequest = (
      await api(root, '/repayment-submissions/' + original.submissionId + '/reversal-requests')
    ).items[0];
    const statement = (await api(root, '/loans/' + loan + '/bank-statements')).items[0];
    const transaction = (await api(root, '/loans/' + loan + '/bank-transactions')).items[0];
    const shared = {
      groupId: group.id,
      loanId: loan,
      bankId: bank.id,
      memberId: member.id,
      followupId: followup.id,
      userId: leader.id,
      scheduleId: approval.scheduleVersionId,
      draftId: last.draftId,
      submissionId: last.submissionId,
      planId: last.planId,
      importId: statement.id,
      transactionId: transaction.id,
      recipientId: leader.id,
      category: 'INSTALLMENTS',
      version: 4,
      revision: 1,
    };
    evidence.workspaceCoverage = [];
    for (const resource of resources) {
      const context = { ...shared };
      if (['reversals', 'reversal-proof', 'reversal-ledger'].includes(resource.key)) {
        context.submissionId = original.submissionId;
        context.requestId = reversalRequest.id;
      }
      if (['closure', 'closure-proof'].includes(resource.key))
        context.requestId = closing.requestId;
      await workspace(root, resource.key, context);
      if (resource.filters?.some((f) => f.required)) {
        for (const field of resource.filters.filter((f) => f.required))
          await fill(root.page.locator('main'), field, today);
        await root.page.getByRole('button', { name: 'Apply filters', exact: true }).click();
        await expect(root.page.locator('.loading')).toHaveCount(0);
        await expect(root.page.locator('main .error')).toHaveCount(0);
      }
      evidence.workspaceCoverage.push({ key: resource.key, title: resource.title, status: 'PASS' });
      await save();
    }
    expect(evidence.workspaceCoverage.length).toBe(resources.length);
  });
  await step(
    'English/Tamil, light/dark, responsive layout and no sensitive local storage',
    async () => {
      await leader.page.goto(base + '/work/payments');
      await leader.page.setViewportSize({ width: 390, height: 844 });
      await leader.page.getByRole('button', { name: 'Switch language' }).click();
      await leader.page.getByRole('button', { name: 'Use dark mode' }).click();
      await expect(leader.page.locator('html')).toHaveAttribute('lang', 'ta');
      expect(
        await leader.page.evaluate(() => document.documentElement.scrollWidth <= innerWidth),
      ).toBe(true);
      await shot(leader, 'mobile-tamil-dark');
      const keys = await leader.page.evaluate(() => Object.keys(localStorage));
      expect(keys.every((k) => ['namma-shg.theme', 'namma-shg.locale'].includes(k))).toBe(true);
    },
  );
  expect(evidence.errors).toEqual([]);
  evidence.finishedAt = new Date().toISOString();
  evidence.status = 'PASS';
  await save();
  console.log('FULL CYCLE PASSED: ' + evidence.steps.length + ' feature scenarios.');
} catch (error) {
  evidence.status = 'FAIL';
  evidence.finishedAt = new Date().toISOString();
  await save();
  console.error(safe(error.stack ?? error));
  process.exitCode = 1;
} finally {
  await browser.close();
}
