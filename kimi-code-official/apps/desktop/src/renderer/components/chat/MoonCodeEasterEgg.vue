<script setup lang="ts">
import { onMounted, onUnmounted, ref } from 'vue';
import LongEasterScenes from './LongEasterScenes.vue';
import { registerLongEntry, tryRandomLongEaster } from './easterLongBus';

interface MoonCell {
  nx: number;
  ny: number;
  rn: number;
  h2: number;
  delay: number;
  fadeDur: number;
  outDelay: number;
  outDur: number;
  p1: number;
  p2: number;
}

interface TurbWave {
  kx: number;
  ky: number;
  w: number;
  phase: number;
  omega: number;
}

interface MoonInstance {
  cx: number;
  cy: number;
  r: number;
  born: number;
  darkBg: boolean;
  cells: MoonCell[];
  flowX: number;
  flowY: number;
  flowAdv: number;
  gradCos: number;
  gradSin: number;
  waves: TurbWave[];
}

const FADE_START_SECONDS = 3.9;
const TOTAL_SECONDS = 5;
const GRID_N = 48;

const canvasRef = ref<HTMLCanvasElement | null>(null);
const miniCanvasRef = ref<HTMLCanvasElement | null>(null);
const teleportTarget = ref<string | HTMLElement>('body');
const cssW = ref(560);
const cssH = ref(1100);
const moonRef: { current: MoonInstance | null } = { current: null };

let rafId: number | null = null;
let unregMoonLong: (() => void) | null = null;
let ctx: CanvasRenderingContext2D | null = null;
let vw = 0;
let vh = 0;
let dpr = 1;
const PALETTE_N = 64;
const dotPaletteCache: Partial<Record<'dark' | 'light', HTMLCanvasElement[]>> = {};

const DARK_STOPS: Array<[number, number, number]> = [
  [12, 50, 170],
  [20, 96, 226],
  [34, 136, 246],
  [58, 174, 250],
  [92, 198, 255],
];

const LIGHT_STOPS: Array<[number, number, number]> = [
  [9, 42, 152],
  [14, 78, 206],
  [24, 118, 232],
  [40, 154, 242],
  [62, 178, 248],
];

function sampleStops(stops: Array<[number, number, number]>, t: number): [number, number, number] {
  const x = Math.max(0, Math.min(1, t)) * (stops.length - 1);
  const i = Math.min(stops.length - 2, Math.floor(x));
  const f = x - i;
  const s = f * f * (3 - 2 * f);
  const a = stops[i];
  const b = stops[i + 1];
  return [
    Math.round(a[0] + (b[0] - a[0]) * s),
    Math.round(a[1] + (b[1] - a[1]) * s),
    Math.round(a[2] + (b[2] - a[2]) * s),
  ];
}

function getDotPalette(dark: boolean): HTMLCanvasElement[] {
  const key = dark ? 'dark' : 'light';
  const cached = dotPaletteCache[key];
  if (cached) return cached;
  const stops = dark ? DARK_STOPS : LIGHT_STOPS;
  const list: HTMLCanvasElement[] = [];
  for (let i = 0; i < PALETTE_N; i++) {
    const c = document.createElement('canvas');
    c.width = 64;
    c.height = 64;
    const g = c.getContext('2d');
    if (g) {
      const [r, gg, b] = sampleStops(stops, i / (PALETTE_N - 1));
      g.fillStyle = `rgb(${r},${gg},${b})`;
      g.beginPath();
      g.arc(32, 32, 29, 0, Math.PI * 2);
      g.fill();
    }
    list.push(c);
  }
  dotPaletteCache[key] = list;
  return list;
}

function buildTurbulence(): Pick<MoonInstance, 'flowX' | 'flowY' | 'flowAdv' | 'gradCos' | 'gradSin' | 'waves'> {
  const flowAngle = Math.random() * Math.PI * 2;
  const dirAngle = flowAngle + (Math.random() - 0.5) * 1.6;
  const baseFreq = 2.7 + Math.random() * 1.3;
  const defs = [
    { angleOff: 0, freq: baseFreq, w: 0.4 },
    { angleOff: 1.1 + Math.random() * 0.8, freq: baseFreq * (1.45 + Math.random() * 0.25), w: 0.28 },
    { angleOff: -1.4 - Math.random() * 0.8, freq: baseFreq * (1.95 + Math.random() * 0.35), w: 0.2 },
    { angleOff: 2.4 + Math.random() * 1.1, freq: baseFreq * (2.7 + Math.random() * 0.6), w: 0.12 },
  ];
  const waves: TurbWave[] = defs.map((d) => {
    const a = dirAngle + d.angleOff + (Math.random() - 0.5) * 0.5;
    const k = d.freq * (0.9 + Math.random() * 0.2);
    return {
      kx: Math.cos(a) * k,
      ky: Math.sin(a) * k,
      w: d.w,
      phase: Math.random() * Math.PI * 2,
      omega: (Math.random() - 0.5) * 2.4,
    };
  });
  const gradAngle = flowAngle + (Math.random() - 0.5) * 1.2;
  return {
    flowX: Math.cos(flowAngle),
    flowY: Math.sin(flowAngle),
    flowAdv: 0.34 + Math.random() * 0.24,
    gradCos: Math.cos(gradAngle),
    gradSin: Math.sin(gradAngle),
    waves,
  };
}

function isDarkBackground(): boolean {
  try {
    const chain: Array<Element | null> = [
      document.querySelector('.panes.chat-scroll'),
      document.querySelector('.chat-main'),
      document.body,
      document.documentElement,
    ];
    for (const el of chain) {
      if (!el) continue;
      const bg = getComputedStyle(el).backgroundColor;
      const m = bg.match(/rgba?\((\d+)[,\s]+(\d+)[,\s]+(\d+)(?:[,\s/]+([0-9.]+))?/);
      if (m) {
        const a = m[4] !== undefined ? Number(m[4]) : 1;
        if (a < 0.05) continue;
        const r = Number(m[1]);
        const g = Number(m[2]);
        const b = Number(m[3]);
        return (0.299 * r + 0.587 * g + 0.114 * b) < 128;
      }
    }
  } catch {
    // ignore
  }
  return false;
}

function visibleEl(el: Element | null): boolean {
  if (!el) return false;
  const st = window.getComputedStyle(el);
  if (st.display === 'none' || st.visibility === 'hidden' || Number(st.opacity) === 0) return false;
  const r = el.getBoundingClientRect();
  return r.width > 1 && r.height > 1;
}

function hasOpenOverlay(): boolean {
  const candidates = document.querySelectorAll('.ui-dialog, .settings-dialog, [role="dialog"], [role="menu"], [role="listbox"], [class*="api-models-modal"]');
  for (const el of Array.from(candidates)) {
    if (visibleEl(el)) return true;
  }
  return false;
}

function isHomeBlankTarget(target: EventTarget | null): boolean {
  if (!(target instanceof Element)) return false;
  const mainEl = document.querySelector('.chat-main');
  const logo = document.querySelector('.empty-hint .empty-logo') || document.querySelector('.empty-logo');
  const composer = document.querySelector('.empty-composer');
  if (!mainEl || !visibleEl(logo) || !visibleEl(composer)) return false;
  if (!mainEl.contains(target)) return false;
  const panes = document.querySelector('.panes.chat-scroll');
  if (panes?.classList.contains('is-transcript')) return false;
  let cur: Element | null = target;
  while (cur && cur !== mainEl) {
    if (cur.matches('button, a, input, textarea, select, label, [contenteditable="true"], [role="button"], [role="tab"], [role="switch"], [role="checkbox"], [role="menuitem"], .chip-trigger, .ws-pill-row, .empty-logo, .empty-hint, .empty-composer, [class*="composer"], [class*="mqm"], .perm-dropdown, dialog, .ui-dialog, [class*="api-models"]')) {
      return false;
    }
    cur = cur.parentElement;
  }
  return true;
}

function fixedMoonMetrics(): { cx: number; cy: number; r: number } {
  vw = window.innerWidth;
  vh = window.innerHeight;
  const cx = vw * 0.5;
  const cy = vh * 0.47;
  const r = Math.max(80, Math.min(vw * 0.43 * 1.15, vh * 0.225 * 1.15));
  return { cx, cy, r };
}

function buildCells(): MoonCell[] {
  const cells: MoonCell[] = [];
  const step = 2 / GRID_N;
  for (let gy = 0; gy < GRID_N; gy++) {
    for (let gx = 0; gx < GRID_N; gx++) {
      const nx = -1 + (gx + 0.5) * step;
      const ny = -1 + (gy + 0.5) * step;
      const rn = Math.sqrt(nx * nx + ny * ny);
      if (rn > 0.985) continue;
      cells.push({
        nx,
        ny,
        rn,
        h2: Math.random(),
        delay: Math.random() * 0.85,
        fadeDur: 0.25 + Math.random() * 0.2,
        outDelay: Math.random() * 0.6,
        outDur: 0.3 + Math.random() * 0.2,
        p1: Math.random() * Math.PI * 2,
        p2: Math.random() * Math.PI * 2,
      });
    }
  }
  return cells;
}

function resizeCanvas(): void {
  vw = window.innerWidth;
  vh = window.innerHeight;
  cssW.value = vw + 120;
  cssH.value = vh + 160;
  dpr = Math.min(window.devicePixelRatio || 1, 3);
  const canvas = canvasRef.value;
  if (!canvas) return;
  const w = Math.round(cssW.value * dpr);
  const h = Math.round(cssH.value * dpr);
  if (canvas.width !== w || canvas.height !== h) {
    canvas.width = w;
    canvas.height = h;
  }
  ctx = canvas.getContext('2d');
}

function smoothstep(e0: number, e1: number, x: number): number {
  const t = Math.max(0, Math.min(1, (x - e0) / (e1 - e0)));
  return t * t * (3 - 2 * t);
}

function drawFrame(now: number): void {
  rafId = null;
  const canvas = canvasRef.value;
  if (!canvas) return;
  if (!ctx) resizeCanvas();
  const c = ctx;
  if (!c) return;

  const m = moonRef.current;
  if (m) {
    const t = (now - m.born) / 1000;
    if (t >= TOTAL_SECONDS) moonRef.current = null;
  }

  c.setTransform(1, 0, 0, 1, 0, 0);
  c.clearRect(0, 0, canvas.width, canvas.height);
  const cur = moonRef.current;
  if (cur) {
    const rect = canvas.getBoundingClientRect();
    if (rect.width > 0 && rect.height > 0) {
      const scaleX = canvas.width / rect.width;
      const scaleY = canvas.height / rect.height;
      c.setTransform(scaleX, 0, 0, scaleY, -rect.left * scaleX, -rect.top * scaleY);

      const t = (now - cur.born) / 1000;
      const palette = getDotPalette(cur.darkBg);
      const stepPx = (2 * cur.r) / GRID_N;
      const fadeProgress = t > FADE_START_SECONDS ? Math.min(1, (t - FADE_START_SECONDS) / (TOTAL_SECONDS - FADE_START_SECONDS)) : 0;

      const wT = (0.72 + 0.12 * smoothstep(0, 1, fadeProgress)) * smoothstep(0.05, 1.15, t);
      const advDist = cur.flowAdv * t;
      const advX = cur.flowX * advDist;
      const advY = cur.flowY * advDist;

      const lx = 0.76;
      const ly = -0.25;
      const lz = 0.6;

      for (let i = 0; i < cur.cells.length; i++) {
        const cell = cur.cells[i];
        const u = (t - cell.delay) / cell.fadeDur;
        if (u <= 0) continue;
        const appearAlpha = u >= 1 ? 1 : smoothstep(0, 1, u);

        let outAlpha = 1;
        if (t > FADE_START_SECONDS) {
          const ou = (t - FADE_START_SECONDS - cell.outDelay) / cell.outDur;
          if (ou <= 0) outAlpha = 1;
          else if (ou >= 1) outAlpha = 0;
          else outAlpha = 1 - smoothstep(0, 1, ou);
        }
        const fadeAlpha = appearAlpha * outAlpha;
        if (fadeAlpha <= 0.008) continue;

        const nx = cell.nx;
        const ny = cell.ny;
        const nz = Math.sqrt(Math.max(0, 1 - Math.min(1, nx * nx + ny * ny)));

        const fx = nx - advX;
        const fy = ny - advY;
        let tn = 0;
        for (let j = 0; j < cur.waves.length; j++) {
          const wv = cur.waves[j];
          tn += wv.w * Math.sin(wv.kx * fx + wv.ky * fy + wv.phase + wv.omega * t);
        }
        const tv = Math.max(0, Math.min(1, 0.5 + 1.15 * (tn + (cell.p1 - 3.14159) * 0.02)));

        const px = cur.cx + nx * cur.r;
        const py = cur.cy + ny * cur.r;

        const wave = 0.025 * Math.sin(nx * 4.0 - t * 2.8 + ny * 2.2);
        const diff = nx * lx + ny * ly + nz * lz + wave;
        const v = 0.2 + 0.8 * smoothstep(-0.18, 0.66, diff);
        const mRaw = v * (1 - wT) + tv * wT;
        const m = smoothstep(0.12, 0.88, mRaw);

        const gLin = (nx * cur.gradCos + ny * cur.gradSin) * 0.5 + 0.5;
        const rawCT = m * 0.64 + gLin * 0.36 + (cell.p2 - 3.14159) * 0.008;
        const colorT = smoothstep(0.14, 0.86, rawCT);
        const sprite = palette[Math.min(PALETTE_N - 1, (colorT * PALETTE_N) | 0)];

        const sz = stepPx * (0.26 + 0.68 * m) * (0.98 + 0.04 * cell.h2);
        const edgeAlpha = 1 - 0.62 * smoothstep(0.74, 0.99, cell.rn);
        const baseAlpha = 0.7;
        c.globalAlpha = baseAlpha * edgeAlpha * fadeAlpha;
        c.drawImage(sprite, px - sz / 2, py - sz / 2, sz, sz);
      }
    }
  }
  c.setTransform(1, 0, 0, 1, 0, 0);
  c.globalAlpha = 1;

  if (moonRef.current) {
    rafId = requestAnimationFrame(drawFrame);
  }
}

function spawnMoon(): void {
  if (moonRef.current) return;
  if (hasOpenOverlay()) return;
  const { cx, cy, r } = fixedMoonMetrics();
  const turb = buildTurbulence();
  moonRef.current = {
    cx,
    cy,
    r,
    born: performance.now(),
    darkBg: isDarkBackground(),
    cells: buildCells(),
    ...turb,
  };
  (window as unknown as { __kimiMoonMeta?: unknown }).__kimiMoonMeta = {
    born: moonRef.current.born,
    flowDeg: (Math.atan2(turb.flowY, turb.flowX) * 180) / Math.PI,
    gradDeg: (Math.atan2(turb.gradSin, turb.gradCos) * 180) / Math.PI,
    flowAdv: turb.flowAdv,
    darkBg: moonRef.current.darkBg,
    waveDirsDeg: turb.waves.map((w) => Math.round((Math.atan2(w.ky, w.kx) * 180) / Math.PI)),
  };
  if (rafId !== null) cancelAnimationFrame(rafId);
  rafId = requestAnimationFrame(drawFrame);
}

interface MiniDot {
  ang: number;
  r0: number;
  r1: number;
  size: number;
  colorT: number;
  spin: number;
}

interface MiniBurst {
  id: number;
  x: number;
  y: number;
  born: number;
  darkBg: boolean;
  dots: MiniDot[];
}

const BURST_TOTAL_MS = 1000;
const miniBursts: MiniBurst[] = [];
let miniRafId: number | null = null;
let miniCtx: CanvasRenderingContext2D | null = null;
let miniSeq = 0;

function resizeMiniCanvas(): void {
  const canvas = miniCanvasRef.value;
  if (!canvas) return;
  const mdpr = Math.min(window.devicePixelRatio || 1, 3);
  const w = Math.round((window.innerWidth + 120) * mdpr);
  const h = Math.round((window.innerHeight + 160) * mdpr);
  if (canvas.width !== w || canvas.height !== h) {
    canvas.width = w;
    canvas.height = h;
  }
  miniCtx = canvas.getContext('2d');
}

function buildMiniDots(): MiniDot[] {
  const total = 20 + Math.floor(Math.random() * 11); // 20~30 个粒子
  const baseAng = Math.random() * Math.PI * 2;
  const baseR = 32 + Math.random() * 10; // 目标半径 32~42 CSS px，小范围
  const dots: MiniDot[] = [];
  for (let i = 0; i < total; i++) {
    const spd = 0.95 + Math.random() * 0.1; // 扩散速度为设定值的 95%~105%
    const ang = baseAng + (i / total) * Math.PI * 2 + (Math.random() - 0.5) * 0.045;
    dots.push({
      ang,
      r0: 3.5 * spd,
      r1: baseR * spd, // 末态半径差异仅 ±5%，形成规整圆形而非烟花乱炸
      size: 3.4 + Math.random() * 1.2,
      colorT: 0.35 + (i / total) * 0.5 + Math.random() * 0.15,
      spin: (Math.random() - 0.5) * 0.04,
    });
  }
  return dots;
}

function drawMiniFrame(now: number): void {
  miniRafId = null;
  const canvas = miniCanvasRef.value;
  if (!canvas) return;
  if (!miniCtx) resizeMiniCanvas();
  const c = miniCtx;
  if (!c) return;

  for (let i = miniBursts.length - 1; i >= 0; i--) {
    if (now - miniBursts[i].born >= BURST_TOTAL_MS) miniBursts.splice(i, 1);
  }

  c.setTransform(1, 0, 0, 1, 0, 0);
  c.clearRect(0, 0, canvas.width, canvas.height);

  if (miniBursts.length > 0) {
    const rect = canvas.getBoundingClientRect();
    if (rect.width > 0 && rect.height > 0) {
      const scaleX = canvas.width / rect.width;
      const scaleY = canvas.height / rect.height;
      c.setTransform(scaleX, 0, 0, scaleY, -rect.left * scaleX, -rect.top * scaleY);
      for (const b of miniBursts) {
        const u = (now - b.born) / BURST_TOTAL_MS;
        if (u <= 0 || u >= 1) continue;
        const ease = 1 - Math.pow(1 - u, 2.4);
        const fadeIn = Math.min(1, u / 0.07);
        const fadeOut = Math.pow(1 - u, 1.35);
        const alpha = 0.88 * fadeIn * fadeOut;
        if (alpha <= 0.005) continue;
        const palette = getDotPalette(b.darkBg);
        for (const d of b.dots) {
          const rad = d.r0 + (d.r1 - d.r0) * ease;
          const a = d.ang + d.spin * u;
          const px = b.x + Math.cos(a) * rad;
          const py = b.y + Math.sin(a) * rad;
          const sz = d.size * (1 - 0.52 * u);
          const idx = Math.min(PALETTE_N - 1, Math.max(0, (d.colorT * PALETTE_N) | 0));
          c.globalAlpha = alpha;
          c.drawImage(palette[idx], px - sz / 2, py - sz / 2, sz, sz);
        }
      }
    }
  }
  c.setTransform(1, 0, 0, 1, 0, 0);
  c.globalAlpha = 1;

  if (miniBursts.length > 0) {
    miniRafId = requestAnimationFrame(drawMiniFrame);
  }
}

function spawnMiniBurst(x: number, y: number): void {
  const now = performance.now();
  for (let i = miniBursts.length - 1; i >= 0; i--) {
    if (now - miniBursts[i].born >= BURST_TOTAL_MS) miniBursts.splice(i, 1);
  }
  const dots = buildMiniDots();
  const b: MiniBurst = { id: ++miniSeq, x, y, born: now, darkBg: isDarkBackground(), dots };
  if (miniBursts.length >= 40) miniBursts.shift();
  miniBursts.push(b);
  window.setTimeout(() => {
    const idx = miniBursts.findIndex((it) => it.id === b.id);
    if (idx >= 0) miniBursts.splice(idx, 1);
    if (miniBursts.length === 0 && miniCtx && miniCanvasRef.value) {
      miniCtx.setTransform(1, 0, 0, 1, 0, 0);
      miniCtx.clearRect(0, 0, miniCanvasRef.value.width, miniCanvasRef.value.height);
    }
  }, BURST_TOTAL_MS);
  const w = window as unknown as { __kimiMiniBurstLog?: Array<Record<string, unknown>>; __kimiMiniActive?: MiniBurst[] };
  if (!w.__kimiMiniBurstLog) w.__kimiMiniBurstLog = [];
  w.__kimiMiniBurstLog.push({ id: b.id, born: now, x, y, count: dots.length });
  if (w.__kimiMiniBurstLog.length > 50) w.__kimiMiniBurstLog.splice(0, w.__kimiMiniBurstLog.length - 50);
  w.__kimiMiniActive = miniBursts;
  resizeMiniCanvas();
  if (miniRafId === null) miniRafId = requestAnimationFrame(drawMiniFrame);
}

let downX = 0;
let downY = 0;
let downTime = 0;

function onPointerDown(ev: PointerEvent): void {
  downX = ev.clientX;
  downY = ev.clientY;
  downTime = performance.now();
}

function stopMoon(): void {
  if (rafId !== null) cancelAnimationFrame(rafId);
  rafId = null;
  moonRef.current = null;
  if (ctx && canvasRef.value) {
    ctx.setTransform(1, 0, 0, 1, 0, 0);
    ctx.clearRect(0, 0, canvasRef.value.width, canvasRef.value.height);
    ctx.globalAlpha = 1;
  }
}

function onPointerUp(ev: PointerEvent): void {
  const isTouch = ev.pointerType === 'touch' || ev.pointerType === 'pen';
  if (!isTouch && ev.button !== 0) return;
  const moved = Math.hypot(ev.clientX - downX, ev.clientY - downY);
  if (moved > 12 || performance.now() - downTime > 900) return;
  if (hasOpenOverlay()) return;
  if (!isHomeBlankTarget(ev.target)) return;
  spawnMiniBurst(ev.clientX, ev.clientY);
  tryRandomLongEaster();
}

function onResize(): void {
  resizeCanvas();
  resizeMiniCanvas();
}

onMounted(() => {
  const isAndroid = typeof window !== 'undefined' && Boolean((window as unknown as { KimiAndroid?: unknown }).KimiAndroid);
  if (!isAndroid) return;
  teleportTarget.value = (document.querySelector('.panes.chat-scroll') as HTMLElement | null) || document.body;
  resizeCanvas();
  unregMoonLong = registerLongEntry(0, () => { if (!moonRef.current) spawnMoon(); }, stopMoon);
  window.addEventListener('pointerdown', onPointerDown, true);
  window.addEventListener('pointerup', onPointerUp, true);
  window.addEventListener('resize', onResize);
});

onUnmounted(() => {
  if (unregMoonLong) unregMoonLong();
  if (rafId !== null) cancelAnimationFrame(rafId);
  rafId = null;
  if (miniRafId !== null) cancelAnimationFrame(miniRafId);
  miniRafId = null;
  miniBursts.length = 0;
  moonRef.current = null;
  window.removeEventListener('pointerdown', onPointerDown, true);
  window.removeEventListener('pointerup', onPointerUp, true);
  window.removeEventListener('resize', onResize);
});
</script>

<template>
  <Teleport :to="teleportTarget">
    <canvas
      ref="canvasRef"
      class="moon-easter-canvas"
      aria-hidden="true"
      :style="{ width: `${cssW}px`, height: `${cssH}px` }"
    />
    <canvas
      ref="miniCanvasRef"
      class="mini-burst-canvas"
      aria-hidden="true"
      :style="{ width: `${cssW}px`, height: `${cssH}px` }"
    />
  </Teleport>
  <LongEasterScenes />
</template>

<style scoped>
.moon-easter-canvas,
.mini-burst-canvas {
  position: fixed !important;
  top: -80px !important;
  left: -60px !important;
  pointer-events: none !important;
  margin: 0 !important;
  padding: 0 !important;
}
</style>

<style>
.panes.chat-scroll:not(.is-transcript) > .moon-easter-canvas {
  z-index: 1 !important;
}
.panes.chat-scroll:not(.is-transcript) > .mini-burst-canvas {
  z-index: 3 !important;
}
.panes.chat-scroll:not(.is-transcript) .content-wrap {
  position: relative !important;
  z-index: 2 !important;
  background: transparent !important;
}
</style>
