import path from 'node:path';
import fs from 'node:fs';
import { createRequire } from 'node:module';
import { pathToFileURL } from 'node:url';

const repo = 'D:/Kimi工作区-重生/kimi-code-official';
const esbuildPath = path.join(repo, 'node_modules/.pnpm/esbuild@0.25.12/node_modules/esbuild/lib/main.js');
const esbuild = await import(pathToFileURL(esbuildPath).href);

const outDir = 'D:/Kimi工作区-重生/kimi-android-stage/server-bundle';
fs.mkdirSync(outDir, { recursive: true });

const rawPlugin = {
  name: 'raw-text',
  setup(build) {
    build.onResolve({ filter: /\?raw$/ }, (args) => ({
      path: path.resolve(args.resolveDir, args.path.replace(/\?raw$/, '')),
      namespace: 'raw-text',
    }));
    build.onLoad({ filter: /.*/, namespace: 'raw-text' }, (args) => ({
      contents: fs.readFileSync(args.path, 'utf8'),
      loader: 'text',
    }));

    build.onResolve({ filter: /^#/ }, (args) => {
      let dir = args.resolveDir;
      while (dir) {
        const pj = path.join(dir, 'package.json');
        if (fs.existsSync(pj)) {
          const j = JSON.parse(fs.readFileSync(pj, 'utf8'));
          const imports = j.imports || {};
          for (const [pattern, target] of Object.entries(imports)) {
            const t = typeof target === 'string' ? target : target?.default;
            if (typeof t !== 'string') continue;
            let candidate = null;
            if (pattern === args.path && !pattern.includes('*')) {
              candidate = path.resolve(dir, t.replace(/^\.\//, ''));
            } else if (pattern.includes('*')) {
              const [pre, post] = pattern.split('*');
              if (args.path.startsWith(pre) && args.path.endsWith(post || '')) {
                const star = args.path.slice(pre.length, args.path.length - (post ? post.length : 0));
                candidate = path.resolve(dir, t.replace('*', star).replace(/^\.\//, ''));
              }
            }
            if (candidate !== null) {
              const opts = [candidate, candidate + '.ts', candidate + '.js', path.join(candidate, 'index.ts'), path.join(candidate, 'index.js')];
              const found = opts.find((c) => fs.existsSync(c) && fs.statSync(c).isFile());
              return { path: found || candidate };
            }
          }
        }
        const parent = path.dirname(dir);
        if (parent === dir) break;
        dir = parent;
      }
      throw new Error('Cannot resolve hash import ' + args.path + ' from ' + args.resolveDir);
    });
  },
};

const result = await esbuild.build({
  entryPoints: [path.join(repo, 'apps/kimi-code/android-server-entry.mts')],
  bundle: true,
  platform: 'node',
  mainFields: ['module', 'main'],
  format: 'esm',
  target: 'node22',
  tsconfigRaw: {
    compilerOptions: {
      experimentalDecorators: true,
      useDefineForClassFields: true,
    },
  },
  outfile: path.join(outDir, 'server.mjs'),
  banner: {
    js: "import { createRequire as __createRequire } from 'node:module'; const require = __createRequire(import.meta.url);",
  },
  plugins: [rawPlugin],
  loader: {
    '.md': 'text',
    '.txt': 'text',
    '.wasm': 'binary',
  },
  logLevel: 'warning',
  metafile: true,
});

fs.writeFileSync(path.join(outDir, 'metafile.json'), JSON.stringify(result.metafile, null, 2));
const outputs = Object.entries(result.metafile.outputs).sort((a, b) => b[1].bytes - a[1].bytes);
console.log('Bundle outputs:', outputs.map(([k, v]) => `${k}: ${(v.bytes / 1024 / 1024).toFixed(2)} MB`));
console.log('Warnings count:', result.warnings.length);
for (const w of result.warnings.slice(0, 20)) console.log(w.text);
