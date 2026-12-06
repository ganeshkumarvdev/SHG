import { chromium } from '@playwright/test';
import { readFile, mkdir } from 'node:fs/promises';
const browser = await chromium.launch(process.platform === 'win32' ? { channel: 'chrome' } : {});
try {
  const svg = await readFile(new URL('../public/branding/namma-shg-app-icon.svg', import.meta.url), 'utf8');
  await mkdir(new URL('../public/icons', import.meta.url), { recursive: true });
  for (const size of [192, 512]) {
    const page = await browser.newPage({ viewport: { width: size, height: size }, deviceScaleFactor: 1 });
    await page.setContent(`<style>html,body{margin:0}svg{display:block;width:100vw;height:100vh}</style>${svg}`);
    await page.screenshot({ path: new URL(`../public/icons/icon-${size}.png`, import.meta.url).pathname.replace(/^\/(?=[A-Za-z]:)/, '') });
    await page.close();
  }
} finally { await browser.close(); }
