import esbuild from 'esbuild';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const outfile = path.resolve(
  __dirname,
  '../site/src/jsMain/resources/public/blog-editor.bundle.js'
);

await esbuild.build({
  entryPoints: [path.resolve(__dirname, 'src/index.js')],
  bundle: true,
  minify: true,
  format: 'iife',
  target: ['es2020'],
  outfile,
  legalComments: 'none',
});

console.log(`Built ${outfile}`);
