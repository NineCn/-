<script setup lang="ts">
import { onMounted, onUnmounted, ref } from 'vue';
import { LONG_DURATIONS_SEC, registerLongEntry } from './easterLongBus';
import { el, g, bgWashOpacity, rootGuardOpacity } from './muchaArtLib';
import type { MuchaSceneCtx, MuchaSceneHandle } from './muchaArtLib';
import { buildZodiacMucha, buildAuroraMucha, buildJellyMucha } from './muchaScenesA';
import { buildGalaxyMucha } from './muchaScenesB';
import { buildGoldenReveMucha, reveBgOpacity } from './muchaGoldenReveScene';

const svgRef = ref<SVGSVGElement | null>(null);
const videoRef = ref<HTMLVideoElement | null>(null);
const veilRef = ref<HTMLElement | null>(null);
const ring1Ref = ref<HTMLElement | null>(null);
const ring2Ref = ref<HTMLElement | null>(null);
const teleportTarget = ref<string | HTMLElement>('body');
const cssW = ref(412);
const cssH = ref(842);

const BUILDERS: Record<number, (ctx: MuchaSceneCtx) => MuchaSceneHandle> = {
  1: buildZodiacMucha,
  2: buildAuroraMucha,
  3: buildJellyMucha,
  4: buildGalaxyMucha,
  5: buildGoldenReveMucha,
};

let handle: MuchaSceneHandle | null = null;
let rafId: number | null = null;
let born = 0;
let dur = 7.5;
let curKind = -1;
let frozenT: number | null = null;
let unreg: (() => void) | null = null;
let startToken = 0;

function getThemeMode(): 'light' | 'dark' | 'phantom' {
  const s = (document.documentElement.dataset.colorScheme || '').toLowerCase();
  if (s === 'dark') return 'dark';
  if (s === 'phantom') return 'phantom';
  if (s === 'light') return 'light';
  const logo = document.querySelector('.empty-logo');
  if (logo) {
    const m = getComputedStyle(logo).color.match(/(\d+)[,\s]+(\d+)[,\s]+(\d+)/);
    if (m && (0.299 * Number(m[1]) + 0.587 * Number(m[2]) + 0.114 * Number(m[3])) / 255 > 0.5) return 'dark';
  }
  return 'light';
}

let rootGroupEl: SVGGElement | null = null;
let bgWashEl: SVGElement | null = null;
let lastRootOp = '';
let lastBgOp = '';

function applyEnvelopes(t: number): void {
  if (!rootGroupEl) return;
  const rOp = rootGuardOpacity(t, dur, curKind === 5 ? 0.3 : 0.45).toFixed(3);
  if (rOp !== lastRootOp) {
    lastRootOp = rOp;
    rootGroupEl.setAttribute('opacity', rOp);
  }
  if (bgWashEl) {
    const peak = Number(bgWashEl.getAttribute('data-peak') || '0.94');
    const bOp = (curKind === 5 ? reveBgOpacity(t, dur, peak) : bgWashOpacity(t, dur, peak, 1.05, 2.45)).toFixed(3);
    if (bOp !== lastBgOp) {
      lastBgOp = bOp;
      bgWashEl.setAttribute('opacity', bOp);
    }
  }
}

function clearSvg(): void {
  const svg = svgRef.value;
  if (svg) {
    svg.replaceChildren();
    delete svg.dataset.activeKind;
  }
  if (typeof document !== 'undefined') delete document.documentElement.dataset.kimiLongSvg;
}

function releaseVideoSrc(v: HTMLVideoElement): void {
  try {
    v.pause();
    if (v.getAttribute('src')) {
      v.removeAttribute('src');
      v.load();
    }
  } catch { /* noop */ }
}

function resetOverlayMedia(): void {
  const v = videoRef.value;
  if (v) {
    releaseVideoSrc(v);
    v.style.opacity = '0';
    v.style.display = 'none';
  }
  const vl = veilRef.value;
  if (vl) {
    vl.style.opacity = '0';
    vl.style.display = 'none';
  }
  for (const r of [ring1Ref.value, ring2Ref.value]) {
    if (r) {
      r.style.opacity = '0';
      r.style.display = 'none';
    }
  }
}

function freshVideoForScene(): HTMLVideoElement {
  const old = videoRef.value;
  const next = document.createElement('video');
  next.className = 'mucha-poster-video';
  next.setAttribute('aria-hidden', 'true');
  next.setAttribute('playsinline', '');
  next.setAttribute('webkit-playsinline', '');
  next.setAttribute('preload', 'auto');
  next.muted = true;
  next.defaultMuted = true;
  next.playsInline = true;
  if (old && old.parentNode) {
    const parent = old.parentNode;
    parent.replaceChild(next, old);
    releaseVideoSrc(old);
  } else {
    const host = (teleportTarget.value as HTMLElement | null) || document.body;
    host.appendChild(next);
  }
  videoRef.value = next;
  return next;
}

function stopScene(): void {
  startToken++;
  if (rafId !== null) cancelAnimationFrame(rafId);
  rafId = null;
  const h = handle;
  handle = null;
  curKind = -1;
  rootGroupEl = null;
  bgWashEl = null;
  if (h && h.dispose) {
    try { h.dispose(); } catch { /* noop */ }
  }
  resetOverlayMedia();
  clearSvg();
}

function tick(now: number): void {
  rafId = null;
  const h = handle;
  if (!h || curKind < 0) return;
  if (frozenT !== null) return;
  const t = (now - born) / 1000;
  try {
    if (t >= dur) {
      h.update(dur);
      stopScene();
      return;
    }
    h.update(t);
    applyEnvelopes(t);
  } catch (err) {
    console.error('[MuchaLongEaster] frame error, scene stopped', err);
    stopScene();
    return;
  }
  rafId = requestAnimationFrame(tick);
}

function startScene(kind: number): void {
  stopScene();
  frozenT = null;
  const svg = svgRef.value;
  const build = BUILDERS[kind];
  if (!svg || !build) return;

  const w = window.innerWidth;
  const h = window.innerHeight;
  cssW.value = w;
  cssH.value = h;
  svg.style.width = `${w}px`;
  svg.style.height = `${h}px`;
  svg.setAttribute('width', String(w));
  svg.setAttribute('height', String(h));
  svg.setAttribute('viewBox', `0 0 ${w} ${h}`);

  const defs = el('defs', {}, svg);
  const rootG = g(svg, { class: 'mucha-scene-root' });
  rootGroupEl = rootG;
  bgWashEl = null;
  lastRootOp = '';
  lastBgOp = '';
  document.documentElement.dataset.kimiLongSvg = '1';
  dur = LONG_DURATIONS_SEC[kind] ?? 7.5;
  curKind = kind;
  svg.dataset.activeKind = String(kind);
  const themeMode = getThemeMode();
  const rings = [ring1Ref.value, ring2Ref.value].filter((r): r is HTMLElement => !!r);
  const posterVideo = kind === 5 ? freshVideoForScene() : null;
  const ctx: MuchaSceneCtx & { posterVideo?: HTMLVideoElement | null; posterVeil?: HTMLElement | null; posterRings?: HTMLElement[] } = {
    svg, defs, root: rootG, vw: w, vh: h, T: dur, isLight: themeMode === 'light', themeMode,
    posterVideo,
    posterVeil: kind === 5 ? veilRef.value : null,
    posterRings: kind === 5 ? rings : [],
  };
  handle = build(ctx);
  bgWashEl = (rootG.querySelector('.mucha-bg-wash') as SVGElement | null) || null;
  born = performance.now();
  handle.update(0);
  applyEnvelopes(0);
  rafId = requestAnimationFrame(tick);
}

function onResize(): void {
  cssW.value = window.innerWidth;
  cssH.value = window.innerHeight;
}

onMounted(() => {
  const isAndroid = typeof window !== 'undefined' && Boolean((window as unknown as { KimiAndroid?: unknown }).KimiAndroid);
  if (!isAndroid) return;
  (window as unknown as { __kimiFreezeMuchaAt?: (t: number) => boolean | Promise<boolean> }).__kimiFreezeMuchaAt = (t: number) => {
    if (!handle || curKind < 0 || !Number.isFinite(t)) return false;
    frozenT = t;
    if (rafId !== null) cancelAnimationFrame(rafId);
    rafId = null;
    (handle as MuchaSceneHandle & { setFrozen?: (flag: boolean) => void }).setFrozen?.(true);
    handle.update(t);
    applyEnvelopes(t);
    const hExt = handle as MuchaSceneHandle & { freezeAt?: (t: number) => Promise<void> };
    if (curKind === 5 && hExt.freezeAt) {
      return hExt.freezeAt(t).then(() => {
        applyEnvelopes(t);
        return true;
      });
    }
    return true;
  };
  teleportTarget.value = (document.querySelector('.panes.chat-scroll') as HTMLElement | null) || document.body;
  cssW.value = window.innerWidth;
  cssH.value = window.innerHeight;
  const offs = [1, 2, 3, 4, 5].map((k) => registerLongEntry(k, () => startScene(k), stopScene));
  unreg = () => { offs.forEach((f) => f()); };
  window.addEventListener('resize', onResize, { passive: true });
});

onUnmounted(() => {
  if (unreg) unreg();
  stopScene();
  window.removeEventListener('resize', onResize);
});
</script>

<template>
  <Teleport :to="teleportTarget">
    <svg
      ref="svgRef"
      class="mucha-svg-layer"
      aria-hidden="true"
      :width="cssW"
      :height="cssH"
      :viewBox="`0 0 ${cssW} ${cssH}`"
      preserveAspectRatio="xMinYMin meet"
      :style="{ width: `${cssW}px`, height: `${cssH}px` }"
    />
    <video ref="videoRef" class="mucha-poster-video" aria-hidden="true" muted playsinline preload="auto" />
    <div ref="ring1Ref" class="mucha-reve-ring" aria-hidden="true" />
    <div ref="ring2Ref" class="mucha-reve-ring" aria-hidden="true" />
    <div ref="veilRef" class="mucha-poster-veil" aria-hidden="true" />
  </Teleport>
</template>

<style>
.mucha-svg-layer {
  position: fixed !important;
  top: 0 !important;
  left: 0 !important;
  margin: 0 !important;
  padding: 0 !important;
  pointer-events: none !important;
  z-index: 1 !important;
  overflow: hidden !important;
}
.mucha-poster-video,
.mucha-poster-veil,
.mucha-reve-ring {
  position: fixed !important;
  margin: 0 !important;
  padding: 0 !important;
  pointer-events: none !important;
  z-index: 1 !important;
  display: none;
  background: transparent;
  will-change: transform, opacity;
}
.mucha-poster-video {
  object-fit: cover;
}
.mucha-reve-ring {
  border-radius: 50%;
  background: radial-gradient(circle, rgba(248,224,140,0) 54%, rgba(248,224,140,0.34) 62%, rgba(255,246,214,0.62) 66%, rgba(232,188,86,0.24) 71%, rgba(248,224,140,0) 80%);
}
</style>
