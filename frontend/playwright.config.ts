import { defineConfig, devices } from '@playwright/test';
export default defineConfig({
  testDir: './e2e',
  fullyParallel: false,
  retries: 0,
  timeout: 30000,
  reporter: [['list']],
  use: {
    baseURL: process.env['SHG_FRONTEND_URL'] ?? 'http://127.0.0.1:4300',
    ignoreHTTPSErrors: true,
    trace: 'retain-on-failure',
    launchOptions: process.platform === 'win32' ? { channel: 'chrome' } : {},
  },
  projects: [
    { name: 'desktop', use: { ...devices['Desktop Chrome'] } },
    { name: 'mobile', use: { ...devices['Pixel 7'], defaultBrowserType: 'chromium' } },
  ],
  webServer: process.env['SHG_FRONTEND_URL']
    ? undefined
    : {
        command: 'npm run start:http -- --port 4300',
        url: 'http://127.0.0.1:4300/login',
        reuseExistingServer: !process.env['CI'],
      },
});
