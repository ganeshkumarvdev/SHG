import { readFile } from 'node:fs/promises';
import assert from 'node:assert/strict';
const root = new URL('../dist/namma-shg/browser/', import.meta.url);
const html = await readFile(new URL('index.html', root), 'utf8');
assert(!/\bon[a-z]+\s*=/.test(html), 'Inline event loaders break the deployed script CSP.');
assert(!/<link[^>]+media=["']print/.test(html), 'Styles must not depend on an inline onload handler.');
assert(/<link rel="stylesheet" href="styles-[^" ]+\.css">/.test(html), 'A blocking production stylesheet is required.');
const worker = JSON.parse(await readFile(new URL('ngsw.json', root), 'utf8'));
assert.equal(worker.dataGroups.length, 0, 'Authenticated API data must not have SW caches.');
for (const group of worker.assetGroups) for (const url of group.urls) assert(!url.startsWith('/api/'), 'Private API response in public assets.');
const manifest = JSON.parse(await readFile(new URL('manifest.webmanifest', root), 'utf8'));
for (const icon of manifest.icons) {
  const png = await readFile(new URL(icon.src.slice(1), root));
  const [width, height] = icon.sizes.split('x').map(Number);
  assert.equal(png.readUInt32BE(16), width); assert.equal(png.readUInt32BE(20), height);
}
console.log('Production artifact passed CSP stylesheet-loader, API-cache exclusion and PWA icon-size checks.');
