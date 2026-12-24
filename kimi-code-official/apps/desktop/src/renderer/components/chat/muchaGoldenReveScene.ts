import type { MuchaSceneCtx, MuchaSceneHandle } from './muchaArtLib';
import {
  el, seg, n1, clamp01,
  getViewportMaps, addAdaptiveBgGrad,
} from './muchaArtLib';
import goldenReveMp4Url from './assets/muchaGoldenReve.mp4?url';

export interface GoldenReveHandle extends MuchaSceneHandle {
  freezeAt: (t: number) => Promise<void>;
  setFrozen: (flag: boolean) => void;
}

type GoldenReveCtx = MuchaSceneCtx & {
  posterVideo?: HTMLVideoElement | null;
  posterVeil?: HTMLElement | null;
  posterRings?: HTMLElement[];
};

// Quintic smootherstep: C2 continuous, zero 1st & 2nd derivative at endpoints.
function sstep5(x: number): number {
  const u = clamp01(x);
  return u * u * u * (u * (u * 6 - 15) + 10);
}

const OUT_DUR_BG = 2.6;

export function reveBgOpacity(t: number, T: number, peak = 1): number {
  const inP = sstep5(seg(t, 0, 1.35));
  const outP = sstep5(seg(t, T - OUT_DUR_BG, T - 0.02));
  return peak * inP * (1 - outP);
}

function bell(uRaw: number): number {
  const u = clamp01(uRaw);
  return Math.pow(Math.sin(Math.PI * u), 1.25);
}

const POSTER_MEDIA_SRC = goldenReveMp4Url;

export function buildGoldenReveMucha(rawCtx: MuchaSceneCtx): GoldenReveHandle {
  const ctx = rawCtx as GoldenReveCtx;
  const { defs, root, vw, vh } = ctx;
  const T = 9.0;
  const mode = ctx.themeMode || (ctx.isLight ? 'light' : 'dark');
  const vm = getViewportMaps(ctx);

  const skyFill = mode === 'light'
    ? addAdaptiveBgGrad(defs, 'ms5-reve-sky', '#6FA09E', '#DCE3C6', '#F0D8AE', '#9EBDB7', vm.logoTop, vh)
    : mode === 'phantom'
      ? addAdaptiveBgGrad(defs, 'ms5-reve-sky', '#0E2E3C', '#1C354D', '#2E4055', '#172C45', vm.logoTop, vh)
      : addAdaptiveBgGrad(defs, 'ms5-reve-sky', '#102C38', '#1D3445', '#2B3F4D', '#152C3E', vm.logoTop, vh);
  el('rect', { class: 'mucha-bg-wash', 'data-peak': '1', x: 0, y: 0, width: vw, height: vh, fill: skyFill, opacity: 0 }, root);

  const logoEl = typeof document !== 'undefined' ? document.querySelector('.empty-logo') : null;
  const lr = logoEl ? logoEl.getBoundingClientRect() : null;
  const logoCx = lr && lr.width > 0 ? lr.left + lr.width / 2 : vw / 2;
  const logoTop = lr && lr.height > 0 ? lr.top : vm.logoTop;
  const logoBottom = lr && lr.height > 0 ? lr.bottom : logoTop + 62;
  const logoCy = (logoTop + logoBottom) / 2;

  const videoEl = ctx.posterVideo || null;
  const veilEl = ctx.posterVeil || null;
  const rings = (ctx.posterRings || []).filter((r): r is HTMLElement => !!r);

  if (veilEl) {
    veilEl.style.top = `${n1(logoTop - 58)}px`;
    veilEl.style.height = `${n1(logoBottom - logoTop + 116)}px`;
    veilEl.style.width = `${n1(vw)}px`;
    veilEl.style.background = mode === 'light'
      ? 'linear-gradient(180deg, rgba(251,242,222,0) 0%, rgba(251,242,222,0.42) 26%, rgba(252,245,228,0.52) 50%, rgba(251,242,222,0.42) 74%, rgba(251,242,222,0) 100%)'
      : mode === 'phantom'
        ? 'linear-gradient(180deg, rgba(17,26,54,0) 0%, rgba(17,26,54,0.56) 26%, rgba(20,30,62,0.66) 50%, rgba(17,26,54,0.56) 74%, rgba(17,26,54,0) 100%)'
        : 'linear-gradient(180deg, rgba(21,34,50,0) 0%, rgba(21,34,50,0.60) 26%, rgba(23,37,55,0.70) 50%, rgba(21,34,50,0.60) 74%, rgba(21,34,50,0) 100%)';
    veilEl.style.opacity = '0';
    veilEl.style.display = 'block';
  }

  const ringSize = Math.min(vw, vh) * 0.96;
  for (const rEl of rings) {
    rEl.style.width = `${n1(ringSize)}px`;
    rEl.style.height = `${n1(ringSize)}px`;
    rEl.style.left = `${n1(logoCx - ringSize / 2)}px`;
    rEl.style.top = `${n1(logoCy - ringSize / 2)}px`;
    rEl.style.transformOrigin = '50% 50%';
    rEl.style.opacity = '0';
    rEl.style.display = 'block';
  }

  if (videoEl) {
    videoEl.muted = true;
    videoEl.defaultMuted = true;
    videoEl.playsInline = true;
    videoEl.style.left = '0px';
    videoEl.style.top = '0px';
    videoEl.style.width = `${n1(vw)}px`;
    videoEl.style.height = `${n1(vh)}px`;
    videoEl.style.objectFit = 'cover';
    videoEl.style.transformOrigin = '50% 35.8%';
    videoEl.style.opacity = '0';
    videoEl.style.transform = 'scale(1.09)';
    videoEl.style.display = 'block';
  }

  let liveToken = 1;
  let disposed = false;
  let modeFrozen = false;
  let playStartedPerfMs: number | null = null;
  let lastTf = '';
  let lastOp = '';
  let lastVeilOp = '';
  const lastRingTf: string[] = [];
  const lastRingOp: string[] = [];

  function envelopes(tScene: number, tVideo: number): void {
    const ts = Math.max(0, Math.min(tScene, T));
    const tv = Math.max(0, tVideo);
    const outP = sstep5(seg(ts, T - OUT_DUR_BG, T - 0.02));

    const inPVideo = sstep5(seg(tv, 0.1, 1.75));
    const op = clamp01(inPVideo * (1 - outP));

    const zoomIn = sstep5(seg(tv, 0, 2.0));
    const push = 0.012 * sstep5(seg(tv, 2.0, 6.5));
    const sc = (1.09 - 0.09 * zoomIn) + push + 0.04 * outP;
    const dy = (1 - zoomIn) * 6;

    if (videoEl) {
      const tfStr = `translate3d(0, ${n1(dy)}px, 0) scale(${sc.toFixed(4)})`;
      if (tfStr !== lastTf) { lastTf = tfStr; videoEl.style.transform = tfStr; }
      const opStr = op.toFixed(4);
      if (opStr !== lastOp) { lastOp = opStr; videoEl.style.opacity = opStr; }
    }
    if (veilEl) {
      const vOp = clamp01(sstep5(seg(ts, 0.2, 1.5)) * (1 - outP));
      const vStr = vOp.toFixed(4);
      if (vStr !== lastVeilOp) { lastVeilOp = vStr; veilEl.style.opacity = vStr; }
    }

    for (let i = 0; i < rings.length; i++) {
      let rOp = 0;
      let rSc = 0.3;
      if (i === 0) {
        const uIn = seg(ts, 0.0, 1.95);
        const uOut = seg(ts, T - 2.55, T - 0.05);
        if (ts > 0 && uIn < 1) {
          rSc = 0.35 + 1.95 * sstep5(uIn);
          rOp = bell(uIn) * 0.8;
        } else if (uOut > 0 && uOut < 1) {
          rSc = 1.15 + 2.0 * sstep5(uOut);
          rOp = bell(uOut) * 0.5;
        }
      } else {
        const uIn = seg(ts, 0.3, 2.3);
        const uOut = seg(ts, T - 2.2, T - 0.08);
        if (ts > 0.3 && uIn < 1) {
          rSc = 0.25 + 2.3 * sstep5(uIn);
          rOp = bell(uIn) * 0.62;
        } else if (uOut > 0 && uOut < 1) {
          rSc = 0.8 + 1.8 * sstep5(uOut);
          rOp = bell(uOut) * 0.36;
        }
      }
      rOp = clamp01(rOp);
      const rTf = `scale(${rSc.toFixed(4)})`;
      const rOpS = rOp.toFixed(4);
      if (lastRingTf[i] !== rTf) { lastRingTf[i] = rTf; rings[i].style.transform = rTf; }
      if (lastRingOp[i] !== rOpS) { lastRingOp[i] = rOpS; rings[i].style.opacity = rOpS; }
    }
  }

  async function startPlayback(token: number): Promise<void> {
    if (!videoEl) return;
    try {
      // Feed direct local HTTP asset URL (WebView Blob pipe starves H.264 decode at ~7Mbps -> 0.5x speed).
      if (videoEl.getAttribute('src') !== POSTER_MEDIA_SRC) videoEl.setAttribute('src', POSTER_MEDIA_SRC);
      if (disposed || token !== liveToken || modeFrozen) return;
      const playPromise = videoEl.play();
      if (playPromise && typeof playPromise.then === 'function') {
        await playPromise.then(() => {
          if (!disposed && token === liveToken && !modeFrozen) playStartedPerfMs = performance.now();
        }).catch(() => undefined);
      }
    } catch {
      /* noop */
    }
  }

  envelopes(0, 0);
  void startPlayback(liveToken);

  return {
    setFrozen(flag: boolean): void {
      modeFrozen = flag;
      if (flag && videoEl) {
        try { videoEl.pause(); } catch { /* noop */ }
      }
    },
    update(t: number): void {
      let tv = t;
      if (!modeFrozen) {
        // Before play() resolves tv stays 0 -> video invisible until frames are actually flowing.
        tv = playStartedPerfMs === null ? 0 : Math.max(0, (performance.now() - playStartedPerfMs) / 1000);
      }
      envelopes(t, tv);
    },
    freezeAt(t: number): Promise<void> {
      modeFrozen = true;
      if (!videoEl || disposed) return Promise.resolve();
      try { videoEl.pause(); } catch { /* noop */ }
      const dur = Number.isFinite(videoEl.duration) && videoEl.duration > 0 ? videoEl.duration : 9.0;
      const target = Math.max(0, Math.min(t, dur - 0.02));
      return new Promise<void>((resolve) => {
        let settled = false;
        const finish = (): void => {
          if (settled) return;
          settled = true;
          videoEl.removeEventListener('seeked', finish);
          resolve();
        };
        videoEl.addEventListener('seeked', finish);
        setTimeout(finish, 1800);
        try {
          if (videoEl.readyState >= 1 && Math.abs(videoEl.currentTime - target) < 0.015) {
            finish();
          } else {
            videoEl.currentTime = target;
          }
        } catch {
          finish();
        }
      });
    },
    dispose(): void {
      disposed = true;
      liveToken++;
      if (videoEl) {
        try { videoEl.pause(); } catch { /* noop */ }
        videoEl.style.opacity = '0';
        videoEl.style.display = 'none';
      }
      if (veilEl) {
        veilEl.style.opacity = '0';
        veilEl.style.display = 'none';
      }
      for (const rEl of rings) {
        rEl.style.opacity = '0';
        rEl.style.display = 'none';
      }
    },
  };
}
