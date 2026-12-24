import fs from 'node:fs';
import path from 'node:path';
import childProcess from 'node:child_process';

const proc = process as unknown as { platform: string };
if (proc.platform === 'android') {
  Object.defineProperty(process, 'platform', { value: 'linux' });
}

type SpawnFn = (...args: unknown[]) => unknown;

function resolveAndroidBinary(command: unknown, env: NodeJS.ProcessEnv | undefined): string | undefined {
  if (typeof command !== 'string' || command.length === 0 || command.includes('/')) return undefined;
  const pathEnv =
    (env !== undefined && typeof env.PATH === 'string' ? env.PATH : undefined) ||
    process.env.PATH ||
    '/system/bin:/system/xbin';
  for (const dir of pathEnv.split(':')) {
    if (!dir) continue;
    const candidate = path.join(dir, command);
    try {
      fs.accessSync(candidate, fs.constants.X_OK);
      if (fs.statSync(candidate).isFile()) return candidate;
    } catch {
      continue;
    }
  }
  return `/system/bin/${command}`;
}

function normalizeShellOption(opts: Record<string, unknown> | undefined): Record<string, unknown> | undefined {
  if (opts === undefined || opts === null) return opts;
  if (opts.shell === '/bin/sh' || opts.shell === true) {
    return { ...opts, shell: '/system/bin/sh' };
  }
  return opts;
}

function optsIndexOf(rest: unknown[]): number {
  return rest.length > 0 && Array.isArray(rest[0]) ? 1 : 0;
}

function wrapFileSpawner(fn: SpawnFn): SpawnFn {
  return function (this: unknown, ...args: unknown[]): unknown {
    const next = [...args];
    const rest = next.slice(1);
    const oi = optsIndexOf(rest);
    const rawOpts = rest[oi] as Record<string, unknown> | undefined;
    const command = resolveAndroidBinary(next[0], rawOpts?.env as NodeJS.ProcessEnv | undefined);
    if (command !== undefined) next[0] = command;
    const opts = normalizeShellOption(rawOpts);
    if (opts !== rawOpts) {
      if (oi < rest.length) next[oi + 1] = opts;
      else next.push(opts);
    }
    return Reflect.apply(fn, this, next);
  };
}

function wrapShellExec(fn: SpawnFn): SpawnFn {
  return function (this: unknown, ...args: unknown[]): unknown {
    const next = [...args];
    if (next.length >= 2 && typeof next[1] === 'function') {
      next.splice(1, 0, { shell: '/system/bin/sh' });
    } else if (next.length === 1) {
      next.push({ shell: '/system/bin/sh' });
    } else {
      next[1] = normalizeShellOption(next[1] as Record<string, unknown> | undefined) ?? { shell: '/system/bin/sh' };
    }
    return Reflect.apply(fn, this, next);
  };
}

const cp = childProcess as unknown as Record<string, SpawnFn>;
cp.spawn = wrapFileSpawner(cp.spawn);
cp.spawnSync = wrapFileSpawner(cp.spawnSync);
cp.execFile = wrapFileSpawner(cp.execFile);
cp.execFileSync = wrapFileSpawner(cp.execFileSync);
cp.exec = wrapShellExec(cp.exec);
cp.execSync = wrapShellExec(cp.execSync);

interface SegmentPart {
  segment: string;
  index: number;
  input: string;
  isWordLike?: boolean;
}

const combiningRe = /[\p{Mark}\uFE0E\uFE0F\u200D]|[\u{1F3FB}-\u{1F3FF}]/u;
const wordRe = /[\p{L}\p{N}_]/u;

function graphemeParts(input: string): SegmentPart[] {
  const parts: SegmentPart[] = [];
  let index = 0;
  let cur = '';
  let start = 0;
  for (const ch of input) {
    if (cur === '') {
      cur = ch;
      start = index;
    } else if (combiningRe.test(ch) || cur.endsWith('\u200D')) {
      cur += ch;
    } else {
      parts.push({ segment: cur, index: start, input });
      cur = ch;
      start = index;
    }
    index += ch.length;
  }
  if (cur !== '') parts.push({ segment: cur, index: start, input });
  return parts;
}

function wordParts(input: string): SegmentPart[] {
  const parts: SegmentPart[] = [];
  const re = /[\p{L}\p{N}_]+|[^\p{L}\p{N}_]+/gu;
  let m: RegExpExecArray | null;
  while ((m = re.exec(input)) !== null) {
    const s = m[0];
    parts.push({ segment: s, index: m.index, input, isWordLike: wordRe.test(s) });
  }
  return parts;
}

function sentenceParts(input: string): SegmentPart[] {
  const parts: SegmentPart[] = [];
  const re = /[^.!?。！？\n]+[.!?。！？]*|\n+/g;
  let m: RegExpExecArray | null;
  while ((m = re.exec(input)) !== null) {
    parts.push({ segment: m[0], index: m.index, input });
  }
  return parts;
}

class SafeSegmenter {
  readonly granularity: string;

  constructor(_locales?: unknown, options?: { granularity?: string }) {
    this.granularity = options?.granularity || 'grapheme';
  }

  resolvedOptions() {
    return { locale: 'en', granularity: this.granularity };
  }

  segment(input: string) {
    const str = String(input ?? '');
    const parts =
      this.granularity === 'word'
        ? wordParts(str)
        : this.granularity === 'sentence'
          ? sentenceParts(str)
          : graphemeParts(str);
    return {
      [Symbol.iterator](): Iterator<SegmentPart> {
        return parts[Symbol.iterator]();
      },
      containing(index: number): SegmentPart | undefined {
        const i = Math.trunc(index);
        return parts.find((p, idx) => {
          const end = idx + 1 < parts.length ? parts[idx + 1]!.index : str.length;
          return i >= p.index && i < end;
        });
      },
    };
  }
}

try {
  Object.defineProperty(Intl, 'Segmenter', {
    value: SafeSegmenter,
    configurable: true,
    writable: true,
  });
} catch {
  (Intl as unknown as Record<string, unknown>).Segmenter = SafeSegmenter;
}
