interface SpringRunOptions {
  from: number;
  to: number;
  stiffness: number;
  damping: number;
  settleSec?: number;
  apply: (value: number) => void;
  onFinish?: () => void;
}

interface SpringHandle {
  cancel: () => void;
}

interface SpringStats {
  enterCount: number;
  leaveCount: number;
  pageCount: number;
  lastDir: string;
  lastDurMs: number;
  lastDoneAt: number;
}

function stats(): SpringStats | null {
  if (typeof window === 'undefined') return null;
  const w = window as unknown as { __kcCardSpring?: SpringStats };
  if (!w.__kcCardSpring) {
    w.__kcCardSpring = { enterCount: 0, leaveCount: 0, pageCount: 0, lastDir: '', lastDurMs: 0, lastDoneAt: 0 };
  }
  return w.__kcCardSpring;
}

function reducedMotion(): boolean {
  return typeof window !== 'undefined' && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
}

function runPhysicsSpring(opts: SpringRunOptions): SpringHandle {
  let rafId = 0;
  let done = false;
  const startAt = performance.now();
  let fallbackTimer: ReturnType<typeof setTimeout> | undefined;
  const settleSec = opts.settleSec ?? 0.62;

  const wn = Math.sqrt(opts.stiffness);
  const alpha = opts.damping / 2;
  const wd = Math.sqrt(Math.max(0.01, wn * wn - alpha * alpha));
  const span = opts.from - opts.to;

  const evalAt = (tSec: number): number => {
    const env = Math.exp(-alpha * tSec);
    const cosT = Math.cos(wd * tSec);
    const sinT = Math.sin(wd * tSec);
    return opts.to + span * env * (cosT + (alpha / wd) * sinT);
  };

  const finish = (completed: boolean) => {
    if (done) return;
    done = true;
    if (rafId) cancelAnimationFrame(rafId);
    rafId = 0;
    if (fallbackTimer !== undefined) clearTimeout(fallbackTimer);
    const st = stats();
    if (st && completed) {
      st.lastDurMs = Math.round(performance.now() - startAt);
      st.lastDoneAt = Date.now();
    }
    if (completed && opts.onFinish) opts.onFinish();
  };

  const step = (now: number) => {
    if (done) return;
    const elapsedSec = Math.max(0, (now - startAt) / 1000);
    if (elapsedSec >= settleSec) {
      opts.apply(opts.to);
      finish(true);
      return;
    }
    opts.apply(evalAt(elapsedSec));
    rafId = requestAnimationFrame(step);
  };

  opts.apply(opts.from);
  rafId = requestAnimationFrame(step);
  fallbackTimer = setTimeout(() => {
    if (!done) {
      opts.apply(opts.to);
      finish(true);
    }
  }, settleSec * 1000 + 400);

  return {
    cancel: () => finish(false),
  };
}

function setImportant(el: HTMLElement, prop: string, value: string): void {
  el.style.setProperty(prop, value, 'important');
}

function clearInlineProps(el: HTMLElement, props: string[]): void {
  for (const p of props) el.style.removeProperty(p);
}

const cardHandles = new WeakMap<HTMLElement, SpringHandle>();

function cardOrigin(el: HTMLElement): string {
  if (el.classList.contains('model-dropdown')) return '72% 100%';
  const r = el.getBoundingClientRect();
  if (r.height > 0) {
    return r.top > window.innerHeight * 0.5 ? '50% 100%' : '50% 0%';
  }
  return '50% 100%';
}

export function runCardSpringEnter(el: Element, done: () => void): void {
  if (!(el instanceof HTMLElement) || reducedMotion()) {
    done();
    return;
  }
  cardHandles.get(el)?.cancel();
  const origin = cardOrigin(el);
  const st = stats();
  if (st) {
    st.enterCount += 1;
    st.lastDir = 'card-enter';
  }
  let finished = false;
  const onceDone = () => {
    if (finished) return;
    finished = true;
    done();
  };
  const handle = runPhysicsSpring({
    from: 0,
    to: 1,
    stiffness: 380,
    damping: 26,
    settleSec: 0.52,
    apply: (s) => {
      const scale = 0.95 + 0.05 * s;
      const ty = 7 * (1 - s);
      const op = Math.max(0, Math.min(1, s * 1.8));
      setImportant(el, 'transition', 'none');
      setImportant(el, 'transform-origin', origin);
      setImportant(el, 'transform', `translate3d(0, ${ty.toFixed(2)}px, 0) scale(${scale.toFixed(4)})`);
      setImportant(el, 'opacity', op.toFixed(3));
    },
    onFinish: () => {
      clearInlineProps(el, ['transform', 'opacity', 'transition', 'transform-origin']);
      cardHandles.delete(el);
      onceDone();
    },
  });
  cardHandles.set(el, {
    cancel: () => {
      handle.cancel();
      clearInlineProps(el, ['transform', 'opacity', 'transition', 'transform-origin']);
    },
  });
}

export function runCardSpringLeave(el: Element, done: () => void): void {
  if (!(el instanceof HTMLElement) || reducedMotion()) {
    done();
    return;
  }
  cardHandles.get(el)?.cancel();
  const origin = cardOrigin(el);
  const st = stats();
  if (st) {
    st.leaveCount += 1;
    st.lastDir = 'card-leave';
  }
  let finished = false;
  const onceDone = () => {
    if (finished) return;
    finished = true;
    done();
  };
  const handle = runPhysicsSpring({
    from: 0,
    to: 1,
    stiffness: 430,
    damping: 32,
    settleSec: 0.36,
    apply: (s) => {
      const scale = 1 - 0.06 * s;
      const ty = 5 * s;
      const op = Math.max(0, Math.min(1, 1 - s * 1.5));
      setImportant(el, 'transition', 'none');
      setImportant(el, 'transform-origin', origin);
      setImportant(el, 'transform', `translate3d(0, ${ty.toFixed(2)}px, 0) scale(${scale.toFixed(4)})`);
      setImportant(el, 'opacity', op.toFixed(3));
    },
    onFinish: () => {
      clearInlineProps(el, ['transform', 'opacity', 'transition', 'transform-origin']);
      cardHandles.delete(el);
      onceDone();
    },
  });
  cardHandles.set(el, {
    cancel: () => {
      handle.cancel();
      clearInlineProps(el, ['transform', 'opacity', 'transition', 'transform-origin']);
    },
  });
}

const PAGE_TARGET_PROPS = ['transform', 'opacity', 'transition'];

interface PageSession {
  handle: SpringHandle;
  root: HTMLElement;
  targets: HTMLElement[];
}

let activePageSession: PageSession | null = null;

function cleanupPageSession(session: PageSession, restoreRoot: boolean): void {
  session.handle.cancel();
  for (const t of session.targets) clearInlineProps(t, PAGE_TARGET_PROPS);
  if (restoreRoot) clearInlineProps(session.root, ['height', 'overflow', 'transition']);
}

export function cancelMenuPageSpring(): void {
  if (activePageSession) {
    cleanupPageSession(activePageSession, true);
    activePageSession = null;
  }
}

export function startMenuPageSpring(root: HTMLElement, direction: 'forward' | 'back', prevH: number, targets: HTMLElement[]): void {
  cancelMenuPageSpring();
  if (reducedMotion() || !root.isConnected) return;

  const newH = root.offsetHeight;
  const doHeight = prevH > 0 && newH > 0 && Math.abs(prevH - newH) > 3;
  const cleanTargets = targets.filter((t) => t.isConnected);

  setImportant(root, 'transition', 'none');
  setImportant(root, 'overflow', 'hidden');
  for (const t of cleanTargets) {
    setImportant(t, 'transition', 'none');
    if (t.style.opacity !== '' && getComputedStyle(t).opacity === '0' && direction === 'forward') {
      setImportant(t, 'opacity', '1');
    }
  }

  const st = stats();
  if (st) {
    st.pageCount += 1;
    st.lastDir = direction;
  }

  const session: PageSession = {
    root,
    targets: cleanTargets,
    handle: { cancel: () => {} },
  };

  const handle = runPhysicsSpring({
    from: 0,
    to: 1,
    stiffness: 390,
    damping: 27,
    settleSec: 0.48,
    apply: (s) => {
      if (doHeight) {
        const rawH = prevH + (newH - prevH) * s;
        const minH = Math.max(56, Math.min(prevH, newH) - 4);
        const maxH = Math.max(prevH, newH) + 4;
        const h = Math.max(minH, Math.min(maxH, rawH));
        setImportant(root, 'height', `${h.toFixed(1)}px`);
      }
      const tx = direction === 'forward' ? 11 * (1 - s) : -10 * (1 - s);
      const op = Math.max(0, Math.min(1, s * 2.0));
      for (const t of cleanTargets) {
        setImportant(t, 'transform', `translate3d(${tx.toFixed(2)}px, 0, 0)`);
        setImportant(t, 'opacity', op.toFixed(3));
      }
    },
    onFinish: () => {
      for (const t of cleanTargets) clearInlineProps(t, PAGE_TARGET_PROPS);
      clearInlineProps(root, ['height', 'overflow', 'transition']);
      if (activePageSession === session) activePageSession = null;
    },
  });
  session.handle = handle;
  activePageSession = session;
}
