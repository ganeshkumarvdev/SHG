import { chromium, expect } from '@playwright/test';
import { readFile, writeFile } from 'node:fs/promises';
import { join } from 'node:path';

const state = JSON.parse(
  await readFile(new URL('../../.local/full-cycle-state.json', import.meta.url), 'utf8'),
);
if (!state.project.startsWith('shg-uat-'))
  throw new Error('Only isolated acceptance data is permitted');
const base = state.url;
const evidence = { startedAt: new Date().toISOString(), checks: [] };
const browser = await chromium.launch({ channel: 'chrome', args: ['--ignore-certificate-errors'] });
const context = await browser.newContext({ ignoreHTTPSErrors: true, serviceWorkers: 'block' });
context.setDefaultTimeout(20000);
const page = await context.newPage();
async function check(name, task) {
  console.log('EXTRA ' + name);
  const item = { name };
  evidence.checks.push(item);
  try {
    await task();
    item.status = 'PASS';
  } catch (error) {
    item.status = 'FAIL';
    item.error = error.message;
    throw error;
  } finally {
    await writeFile(
      join(state.report, 'additional-evidence.json'),
      JSON.stringify(evidence, null, 2),
    );
  }
}
async function request(path, method = 'GET', data, status = 200, client = context.request) {
  const headers = {};
  if (method !== 'GET') {
    const csrf = await (await client.get(base + '/api/v1/auth/csrf')).json();
    headers[csrf.headerName] = csrf.token;
    headers['Idempotency-Key'] = crypto.randomUUID();
  }
  const response = await client.fetch(base + '/api/v1' + path, { method, data, headers });
  expect(response.status(), method + ' ' + path).toBe(status);
  return response.headers()['content-type']?.includes('json') ? response.json() : response.body();
}
const reason = 'SAMPLE ONLY: supplemental acceptance';
try {
  await page.goto(base + '/login');
  await page.getByLabel('Login', { exact: true }).fill('uat-admin');
  await page.getByLabel('Password', { exact: true }).fill('Uat-Root-Password-2026');
  await page.getByRole('button', { name: 'Sign in', exact: true }).click();
  await expect(page).toHaveURL(/\/dashboard$/);
  await check('Dynamic custom role create, edit, disable and reenable', async () => {
    let role = await request(
      '/roles',
      'POST',
      {
        code: 'UAT_CUSTOM_' + crypto.randomUUID().replaceAll('-', '').slice(0, 8).toUpperCase(),
        name: 'Sample custom role',
        reason,
      },
      201,
    );
    role = await request('/roles/' + role.id + '/permissions', 'PUT', {
      permissions: ['GROUP_VIEW'],
      expectedVersion: role.version,
      reason,
    });
    role = await request('/roles/' + role.id, 'PATCH', {
      name: 'Sample custom role revised',
      enabled: false,
      expectedVersion: role.version,
      reason,
    });
    expect(role.enabled).toBe(false);
    role = await request('/roles/' + role.id, 'PATCH', {
      name: role.name,
      enabled: true,
      expectedVersion: role.version,
      reason,
    });
    expect(role.enabled).toBe(true);
    const user = (await request('/users?size=100')).items.find((u) => u.login === 'uat-recovery');
    const group = (await request('/groups?size=100')).items.find((g) => g.code === 'UAT-G1');
    const assignment = await request(
      '/users/' + user.id + '/role-assignments',
      'POST',
      {
        roleId: role.id,
        scopeKind: 'GEOGRAPHY',
        scopeId: group.villageId,
        includeDescendants: true,
        reason,
      },
      201,
    );
    const restricted = await browser.newContext({ ignoreHTTPSErrors: true });
    await request(
      '/auth/login',
      'POST',
      { login: user.login, password: 'Uat-Staff-Password-2026' },
      200,
      restricted.request,
    );
    expect(
      (await request('/groups', 'GET', undefined, 200, restricted.request)).items.map((g) => g.id),
    ).toEqual([group.id]);
    await request(
      '/users/' + user.id + '/role-assignments/' + assignment.id + '/revocation',
      'POST',
      { reason },
      204,
    );
    await request('/groups', 'GET', undefined, 401, restricted.request);
    await request(
      '/auth/login',
      'POST',
      { login: user.login, password: 'Uat-Staff-Password-2026' },
      200,
      restricted.request,
    );
    let account = await request('/users/' + user.id);
    account = await request('/users/' + user.id + '/deactivation', 'POST', {
      expectedVersion: account.version,
      reason,
    });
    await request('/auth/me', 'GET', undefined, 401, restricted.request);
    await request(
      '/auth/login',
      'POST',
      { login: user.login, password: 'Uat-Staff-Password-2026' },
      401,
      restricted.request,
    );
    await request('/users/' + user.id + '/activation', 'POST', {
      expectedVersion: account.version,
      reason,
    });
    await restricted.close();
  });
  await check('Byte-exact protected PDF download and rendered PNG preview', async () => {
    const drafts = (await request('/repayment-drafts?size=100')).items;
    let pdf = false,
      png = false;
    for (const draft of drafts) {
      for (const proof of (await request('/repayment-drafts/' + draft.id + '/evidence')).items) {
        const isPdf = proof.originalName.endsWith('.pdf');
        if ((isPdf && pdf) || (!isPdf && png)) continue;
        const content = await request(
          '/repayment-drafts/' + draft.id + '/evidence/' + proof.id + '/content',
        );
        expect(
          Buffer.compare(
            content,
            await readFile(join(state.report, 'fixtures', proof.originalName)),
          ),
        ).toBe(0);
        await page.goto(base + '/work/evidence?draftId=' + draft.id);
        await page
          .locator('tbody tr')
          .filter({ hasText: proof.originalName })
          .getByRole('button', { name: /^Open/ })
          .click();
        await page.getByRole('button', { name: 'View evidence', exact: true }).click();
        const dialog = page.getByRole('dialog');
        await expect(dialog.locator('.error')).toHaveCount(0);
        if (isPdf) {
          await expect(dialog.locator('iframe')).toHaveCount(0);
          const pending = page.waitForEvent('download');
          await dialog.getByRole('link', { name: 'Download evidence', exact: true }).click();
          const download = await pending;
          const path = join(state.report, 'fixtures', 'downloaded-' + proof.originalName);
          await download.saveAs(path);
          expect(Buffer.compare(await readFile(path), content)).toBe(0);
          pdf = true;
        } else {
          await expect
            .poll(() =>
              dialog.locator('img').evaluate((img) => img.complete && img.naturalWidth > 0),
            )
            .toBe(true);
          png = true;
        }
        await page.screenshot({
          path: join(
            state.report,
            'screenshots',
            isPdf ? 'receipt-pdf-download.png' : 'receipt-image-preview.png',
          ),
          fullPage: true,
          animations: 'disabled',
        });
        await dialog.getByRole('button', { name: 'Close', exact: true }).click();
      }
    }
    expect(pdf && png).toBe(true);
  });
  await check('Missing CSRF token is denied for an authenticated mutation', async () => {
    const response = await context.request.post(base + '/api/v1/groups', { data: {} });
    expect(response.status()).toBe(403);
  });
  await check('Signed-out protected API and logout lifecycle', async () => {
    await request('/auth/logout', 'POST', {}, 204);
    await request('/auth/me', 'GET', undefined, 401);
    await request('/groups', 'GET', undefined, 401);
  });
  await check('PWA registration, public-only caching and offline shell', async () => {
    const pwa = await browser.newContext({ ignoreHTTPSErrors: true, serviceWorkers: 'allow' });
    const tab = await pwa.newPage();
    await tab.goto(base + '/login');
    expect((await (await pwa.request.get(base + '/manifest.webmanifest')).json()).display).toBe(
      'standalone',
    );
    await expect
      .poll(
        () => tab.evaluate(async () => (await navigator.serviceWorker.getRegistrations()).length),
        { timeout: 60000 },
      )
      .toBeGreaterThan(0);
    await tab.evaluate(() => navigator.serviceWorker.ready);
    await tab.reload();
    await expect
      .poll(() => tab.evaluate(() => !!navigator.serviceWorker.controller), { timeout: 30000 })
      .toBe(true);
    const cached = await tab.evaluate(async () => {
      const urls = [];
      for (const key of await caches.keys())
        for (const req of await (await caches.open(key)).keys()) urls.push(req.url);
      return urls;
    });
    expect(cached.length).toBeGreaterThan(0);
    expect(cached.some((url) => new URL(url).pathname.startsWith('/api/'))).toBe(false);
    await pwa.setOffline(true);
    await tab.reload();
    await expect(tab.getByRole('button', { name: 'Sign in', exact: true })).toBeVisible();
    await expect(tab.getByRole('button', { name: 'Sign in', exact: true })).toBeDisabled();
    await pwa.close();
  });
  evidence.status = 'PASS';
} catch (error) {
  evidence.status = 'FAIL';
  console.error(error.message);
  process.exitCode = 1;
} finally {
  evidence.finishedAt = new Date().toISOString();
  await writeFile(
    join(state.report, 'additional-evidence.json'),
    JSON.stringify(evidence, null, 2),
  );
  await browser.close();
}
