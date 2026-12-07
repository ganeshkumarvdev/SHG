// Called only by ops/smoke.py against its disposable HTTPS stack. No route mocks.
import { chromium, expect } from '@playwright/test';
import { mkdir } from 'node:fs/promises';
const base = process.env.SHG_FRONTEND_URL;
if (!base || !/^https:\/\/localhost:\d+$/.test(base)) throw new Error('Disposable localhost HTTPS URL required.');
const browser = await chromium.launch(process.platform === 'win32' ? { channel: 'chrome', args: ['--ignore-certificate-errors'] } : { args: ['--ignore-certificate-errors'] });
try {
  const context = await browser.newContext({ ignoreHTTPSErrors: true, viewport: { width: 1440, height: 1000 } });
  const page = await context.newPage(); const errors = [];
  page.on('pageerror', error => errors.push(error.message));
  const response = await page.goto(base + '/login');
  expect(response.headers()['content-security-policy']).toContain("frame-ancestors 'none'");
  await page.getByLabel('Login', { exact: true }).fill('smoke-admin');
  await page.getByLabel('Password', { exact: true }).fill('Smoke-Changed-Password-2026');
  await page.getByRole('button', { name: 'Sign in', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Dashboard', exact: true })).toBeVisible();
  await expect(page.getByText('Synthetic group', { exact: true })).toBeVisible();
  await expect.poll(() => page.locator('.sidebar').evaluate(element => getComputedStyle(element).position)).toBe('fixed');
  await expect.poll(() => page.locator('.sidebar svg').first().evaluate(element => Math.round(element.getBoundingClientRect().width))).toBe(19);
  await expect.poll(() => page.locator('.metrics').evaluate(element => getComputedStyle(element).display)).toBe('grid');
  await mkdir(new URL('../test-results/runtime/', import.meta.url), { recursive: true });
  await page.screenshot({ path: new URL('../test-results/runtime/dashboard-desktop.png', import.meta.url).pathname.replace(/^\/(?=[A-Za-z]:)/, ''), fullPage: true });
  for (const [resource, heading] of [['groups','Groups'],['loans','Loans'],['payments','Payments'],['users','Users'],['roles','Roles'],['banks','Banks'],['geography','Geography'],['notifications','Notifications'],['report-loans','Loan report'],['report-payments','Payment report']]) {
    await page.goto(base + '/work/' + resource);
    await expect(page.getByRole('heading', { name: heading, exact: true })).toBeVisible();
    await expect(page.locator('.loading')).toHaveCount(0);
    await expect(page.getByRole('alert')).toHaveCount(0);
  }
  // Exercise an actual reviewed write through cookie/CSRF authentication.
  await page.goto(base + '/work/groups'); await page.getByRole('button', { name: 'Create group', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('Code', { exact: false }).fill('BROWSER-G'); await dialog.getByLabel('Name', { exact: false }).fill('Synthetic browser group');
  await expect(dialog.getByLabel('Village', { exact: false }).locator('option')).toHaveCount(2);
  const village = await dialog.getByLabel('Village', { exact: false }).locator('option').nth(1).getAttribute('value');
  await dialog.getByLabel('Village', { exact: false }).selectOption(village); await dialog.getByLabel('Reason', { exact: false }).fill('Disposable browser acceptance');
  await dialog.getByRole('button', { name: 'Review', exact: true }).click(); await dialog.getByRole('button', { name: 'Confirm', exact: true }).click();
  await expect(dialog.getByRole('status')).toContainText('Saved successfully'); await dialog.getByRole('button', { name: 'Close', exact: true }).click();
  await expect(page.getByText('Synthetic browser group', { exact: true })).toBeVisible();
  // Verify real user creation as well as group creation; no request interception or test-only API.
  await page.goto(base + '/work/users'); await page.getByRole('button', { name: 'Create user', exact: true }).click();
  const userDialog = page.getByRole('dialog');
  await userDialog.getByLabel('Login', { exact: false }).fill('browser-test-staff');
  await userDialog.getByLabel('Temporary password', { exact: false }).fill('Browser-Staff-Temporary-2026');
  await userDialog.getByLabel('Reason', { exact: false }).fill('Disposable user creation acceptance');
  await userDialog.getByRole('button', { name: 'Review', exact: true }).click();
  await userDialog.getByRole('button', { name: 'Confirm', exact: true }).click();
  await expect(userDialog.getByRole('status')).toContainText('Saved successfully');
  await userDialog.getByRole('button', { name: 'Close', exact: true }).click();
  await expect(page.getByText('browser-test-staff', { exact: true })).toBeVisible();
  // Navigate a real loan into private evidence and preserve the quarantine gate.
  await page.goto(base + '/work/loans'); await page.getByRole('button', { name: /Open/ }).first().click();
  await page.getByRole('navigation', { name: 'Record workflows' }).getByRole('link', { name: 'Payments', exact: true }).click();
  await page.getByRole('button', { name: /Open/ }).first().click();
  await page.getByRole('link', { name: 'Receipt files', exact: true }).click();
  await expect(page.getByText('QUARANTINED', { exact: true })).toBeVisible();
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto(base + '/work/payments');
  await expect(page.getByRole('navigation', { name: 'Mobile navigation' })).toBeVisible();
  await expect.poll(() => page.locator('.mobile-nav').evaluate(element => getComputedStyle(element).position)).toBe('fixed');
  await expect.poll(() => page.locator('.sidebar').evaluate(element => element.getBoundingClientRect().right <= 0)).toBe(true);
  await expect(page.getByRole('heading', { name: 'Payments', exact: true })).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  await page.getByRole('button', { name: 'Switch language' }).click();
  await expect(page.locator('html')).toHaveAttribute('lang','ta');
  await page.getByRole('button', { name: 'Use dark mode' }).click();
  await expect(page.locator('html')).toHaveAttribute('data-theme','dark');
  await expect.poll(() => page.locator('body').evaluate(element => getComputedStyle(element).backgroundColor)).toBe('rgb(16, 24, 32)');
  await page.screenshot({ path: new URL('../test-results/runtime/payments-mobile-tamil-dark.png', import.meta.url).pathname.replace(/^\/(?=[A-Za-z]:)/, ''), fullPage: true });
  await page.getByRole('button', { name: 'Switch language' }).click();
  // Wait for production SW registration and verify no private API caching.
  await page.evaluate(async () => { await Promise.race([navigator.serviceWorker.ready, new Promise((_, reject) => setTimeout(() => reject(new Error('Service worker did not activate on the disposable TLS origin.')), 45000))]); });
  const cached = await page.evaluate(async () => { const urls = []; for (const name of await caches.keys()) for (const req of await (await caches.open(name)).keys()) urls.push(req.url); return urls; });
  expect(cached.some(url => new URL(url).pathname.startsWith('/api/'))).toBe(false);
  const manifest = await (await context.request.get(base + '/manifest.webmanifest')).json();
  expect(manifest.display).toBe('standalone');
  expect((await context.request.get(base + '/icons/icon-192.png')).status()).toBe(200);
  expect((await context.request.get(base + '/icons/icon-512.png')).status()).toBe(200);
  expect(errors).toEqual([]);
  console.log('Real HTTPS browser acceptance passed: login/CSRF, scoped reads, reviewed group creation, private proof quarantine, responsive mobile, Tamil/dark, manifest/icons and no API SW caching.');
  await context.close();
} finally { await browser.close(); }
