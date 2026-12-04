import { build } from 'esbuild';
import { mkdir, writeFile } from 'node:fs/promises';
import { dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

const name = process.argv[3] || 'catalog';
const { outputFiles } = await build({
  entryPoints: [fileURLToPath(new URL(name + '.ts', import.meta.url))],
  bundle: true, format: 'esm', write: false,
});
const data = await import('data:text/javascript;base64,' + Buffer.from(outputFiles[0].contents).toString('base64'));
const output = process.argv[2];
await mkdir(dirname(output), { recursive: true });
await writeFile(output, JSON.stringify(data[name]));
