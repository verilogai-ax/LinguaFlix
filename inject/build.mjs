import { build } from 'esbuild';
import { mkdirSync } from 'node:fs';

const outfile = new URL('../android/app/src/main/assets/inject.js', import.meta.url).pathname;
mkdirSync(new URL('../android/app/src/main/assets/', import.meta.url).pathname, { recursive: true });
await build({
  entryPoints: [new URL('./src/main.ts', import.meta.url).pathname],
  bundle: true,
  format: 'iife',
  target: 'es2020',
  outfile,
  logLevel: 'info',
});
