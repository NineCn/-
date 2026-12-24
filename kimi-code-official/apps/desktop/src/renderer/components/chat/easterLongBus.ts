export type LongEasterKind = 0 | 1 | 2 | 3 | 4 | 5;

// 0: 月亮点阵(5s, 51%)，1~4: 星盘/极光/水母/银河(无孔雀羽)各 9.8%，5: 慕夏金色幻想曲风景(9s, 9.8%) — 合计 100%
export const LONG_DURATIONS_SEC: readonly number[] = [5, 8.2, 7.4, 8.0, 8.4, 9];

interface LongEntry {
  start: () => void;
  stop: () => void;
}

const entries = new Map<number, LongEntry>();
let busyUntilMs = 0;

export function registerLongEntry(kind: number, start: () => void, stop: () => void): () => void {
  entries.set(kind, { start, stop });
  return () => {
    const cur = entries.get(kind);
    if (cur && cur.start === start) entries.delete(kind);
  };
}

export function isLongEasterBusy(): boolean {
  return performance.now() < busyUntilMs;
}

export function pickUniformLongKind(): LongEasterKind {
  if (Math.random() < 0.51) return 0;
  return (1 + Math.floor(Math.random() * 5)) as LongEasterKind;
}

function recordTrigger(kind: LongEasterKind, dur: number): void {
  if (typeof window === 'undefined') return;
  const w = window as unknown as {
    __kimiEasterStats?: {
      triggers: number[];
      history: Array<{ kind: number; born: number; dur: number }>;
      activeKind: number;
      lastBorn: number;
      lastDurationSec: number;
    };
  };
  if (!w.__kimiEasterStats) {
    w.__kimiEasterStats = { triggers: [0, 0, 0, 0, 0, 0], history: [], activeKind: -1, lastBorn: 0, lastDurationSec: 0 };
  }
  const s = w.__kimiEasterStats;
  const born = performance.now();
  s.triggers[kind] = (s.triggers[kind] || 0) + 1;
  s.activeKind = kind;
  s.lastBorn = born;
  s.lastDurationSec = dur;
  s.history.push({ kind, born, dur });
  if (s.history.length > 80) s.history.splice(0, s.history.length - 80);
}

export function tryRandomLongEaster(): LongEasterKind | null {
  if (isLongEasterBusy()) return null;
  const kind = pickUniformLongKind();
  const dur = LONG_DURATIONS_SEC[kind] ?? 6;
  busyUntilMs = performance.now() + dur * 1000 + 120;
  recordTrigger(kind, dur);
  entries.get(kind)?.start();
  return kind;
}

export function forceLongEaster(kind: LongEasterKind): boolean {
  for (const e of entries.values()) e.stop();
  busyUntilMs = 0;
  const dur = LONG_DURATIONS_SEC[kind] ?? 6;
  busyUntilMs = performance.now() + dur * 1000 + 120;
  recordTrigger(kind, dur);
  entries.get(kind)?.start();
  return true;
}

if (typeof window !== 'undefined') {
  (window as unknown as { __kimiTestLongEaster?: (k?: number) => number }).__kimiTestLongEaster = (k?: number) => {
    if (typeof k === 'number' && k >= 0 && k <= 5) {
      forceLongEaster(k as LongEasterKind);
      return k;
    }
    const r = tryRandomLongEaster();
    return r === null ? -1 : r;
  };
}

if (typeof window !== 'undefined') {
  const w = window as unknown as { __kimiSampleLongKinds?: (n: number) => number[]; __kimiStopLongEaster?: () => void };
  w.__kimiSampleLongKinds = (n: number) => Array.from({ length: n }, () => pickUniformLongKind());
  w.__kimiStopLongEaster = () => {
    for (const e of entries.values()) e.stop();
    busyUntilMs = 0;
  };
}
