import { readFile, readdir } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { resources } from '../src/app/features/workspace/catalog.ts';
const root = new URL('../../backend/src/main/java/org/shg/', import.meta.url);
async function files(dir) {
  const entries = await readdir(dir, { withFileTypes: true });
  return (await Promise.all(entries.map(e => e.isDirectory() ? files(new URL(e.name + '/', dir)) : [new URL(e.name, dir)]))).flat();
}
const canonical = path => path.split('?')[0].replace(/\{[^}]+\}/g, '{}');
const endpoints = new Set();
for (const file of await files(root)) {
  if (!fileURLToPath(file).endsWith('Controller.java')) continue;
  const text = await readFile(file, 'utf8');
  const prefix = text.match(/@RequestMapping\("([^"]*)"\)/)?.[1] ?? '';
  for (const match of text.matchAll(/@(Get|Post|Patch|Put|Delete)Mapping(?:\((?:value\s*=\s*)?"([^"]*)"[^)]*\))?/g)) endpoints.add(match[1].toUpperCase() + ' ' + canonical(prefix + (match[2] ?? '')));
}
let count = 0;
function check(method, path, name) {
  const route = method + ' ' + canonical('/api/v1' + path);
  if (!endpoints.has(route)) throw new Error('No backend controller for ' + name + ': ' + route);
  count++;
}
function fields(list, name) { for (const field of list) { if (field.source) check('GET', field.source, name + ': ' + field.label); if (field.children) fields(field.children, name); } }
for (const resource of resources) {
  check('GET', resource.path, resource.title);
  fields(resource.filters ?? [], resource.title);
  for (const action of [...resource.actions ?? [], ...resource.rowActions ?? []]) {
    check(action.method ?? (action.read && action.download ? 'GET' : 'POST'), action.path, action.label);
    fields(action.fields, action.label);
  }
}
console.log(`${resources.length} workspaces and ${count} endpoint/lookup references match backend controllers.`);
