// Alphonse Mucha style SVG art toolkit: geometry, curves, ribbons, ornaments, easings.

export const NS = 'http://www.w3.org/2000/svg';

export type Pt = [number, number];

export interface MuchaSceneCtx {
  svg: SVGSVGElement;
  defs: SVGElement;
  root: SVGGElement;
  vw: number;
  vh: number;
  T: number;
  isLight: boolean;
  themeMode?: 'light' | 'dark' | 'phantom';
}

export interface MuchaSceneHandle {
  update: (t: number) => void;
  dispose?: () => void;
}

export type MuchaSceneBuilder = (ctx: MuchaSceneCtx) => MuchaSceneHandle;

export interface MuchaTone {
  ink: string;
  inkSoft: string;
  gold: string;
  goldHi: string;
  goldDeep: string;
  cream: string;
  ivory: string;
  parchment: string;
}

export function makeTone(isLight: boolean): MuchaTone {
  return isLight
    ? {
        ink: '#472B3B',
        inkSoft: '#6E4856',
        gold: '#B9852F',
        goldHi: '#E8C46A',
        goldDeep: '#7E551F',
        cream: '#FBF3DF',
        ivory: '#FFF8EA',
        parchment: '#F3E4C4',
      }
    : {
        ink: '#1C1533',
        inkSoft: '#3C2F5E',
        gold: '#F2CD72',
        goldHi: '#FFE9A8',
        goldDeep: '#B98632',
        cream: '#F7E9C9',
        ivory: '#FFF6DF',
        parchment: '#EAD7AF',
      };
}

const ATTR_CAMEL: Record<string, string> = {
  viewBox: 'viewBox',
  preserveAspectRatio: 'preserveAspectRatio',
  pathLength: 'pathLength',
};

export function el<K extends string>(
  tag: K,
  attrs?: Record<string, string | number | undefined>,
  parent?: Element | null,
): SVGElement {
  const node = document.createElementNS(NS, tag) as unknown as SVGElement;
  if (attrs) {
    for (const k of Object.keys(attrs)) {
      const v = attrs[k];
      if (v === undefined || v === null) continue;
      const name = ATTR_CAMEL[k] || k.replace(/[A-Z]/g, (m) => '-' + m.toLowerCase());
      node.setAttribute(name, String(v));
    }
  }
  if (parent) parent.appendChild(node);
  return node;
}

export function g(parent?: Element | null, attrs?: Record<string, string | number>): SVGGElement {
  return el('g', attrs, parent) as SVGGElement;
}

export function path(d: string, attrs: Record<string, string | number>, parent?: Element | null): SVGElement {
  return el('path', { d, ...attrs }, parent);
}

export function clamp01(v: number): number {
  return v < 0 ? 0 : v > 1 ? 1 : v;
}

export function lerp(a: number, b: number, u: number): number {
  return a + (b - a) * u;
}

export function smoothstep(e0: number, e1: number, x: number): number {
  const t = clamp01((x - e0) / (e1 - e0));
  return t * t * (3 - 2 * t);
}

export function easeOutCubic(x: number): number {
  const t = clamp01(x);
  return 1 - Math.pow(1 - t, 3);
}

export function easeInCubic(x: number): number {
  const t = clamp01(x);
  return t * t * t;
}

export function easeInOutCubic(x: number): number {
  const t = clamp01(x);
  return t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2;
}

export function easeOutBack(x: number, s = 1.35): number {
  const t = clamp01(x) - 1;
  return 1 + t * t * ((s + 1) * t + s);
}

export function easeOutElasticSoft(x: number): number {
  const t = clamp01(x);
  if (t === 0 || t === 1) return t;
  return Math.pow(2, -8 * t) * Math.sin((t * 10 - 0.75) * ((2 * Math.PI) / 3.4)) + 1;
}

export function seg(t: number, a: number, b: number): number {
  return clamp01((t - a) / Math.max(1e-4, b - a));
}

export function n1(v: number): string {
  return String(Math.round(v * 10) / 10);
}

export function polar(cx: number, cy: number, r: number, a: number): Pt {
  return [cx + r * Math.cos(a), cy + r * Math.sin(a)];
}

export function catmullPath(pts: Pt[], closed = false, fast = false): string {
  const n = pts.length;
  if (n === 0) return '';
  const f = fast ? (v: number) => String(Math.round(v)) : n1;
  if (n === 1) return `M ${f(pts[0][0])} ${f(pts[0][1])}`;
  if (n === 2) return `M ${f(pts[0][0])} ${f(pts[0][1])} L ${f(pts[1][0])} ${f(pts[1][1])}`;
  let d = `M ${f(pts[0][0])} ${f(pts[0][1])}`;
  const count = closed ? n : n - 1;
  for (let i = 0; i < count; i++) {
    const p0 = pts[closed ? (i - 1 + n) % n : Math.max(0, i - 1)];
    const p1 = pts[i];
    const p2 = pts[closed ? (i + 1) % n : i + 1];
    const p3 = pts[closed ? (i + 2) % n : Math.min(n - 1, i + 2)];
    const c1x = p1[0] + (p2[0] - p0[0]) / 6;
    const c1y = p1[1] + (p2[1] - p0[1]) / 6;
    const c2x = p2[0] - (p3[0] - p1[0]) / 6;
    const c2y = p2[1] - (p3[1] - p1[1]) / 6;
    d += ` C${f(c1x)} ${f(c1y)} ${f(c2x)} ${f(c2y)} ${f(p2[0])} ${f(p2[1])}`;
  }
  return closed ? d + 'Z' : d;
}

export function ribbonPath(pts: Pt[], wFn: (u: number) => number, fast = false): string {
  const n = pts.length;
  if (n < 2) return '';
  const left: Pt[] = new Array(n);
  const right: Pt[] = new Array(n);
  for (let i = 0; i < n; i++) {
    const pPrev = pts[Math.max(0, i - 1)];
    const pNext = pts[Math.min(n - 1, i + 1)];
    let dx = pNext[0] - pPrev[0];
    let dy = pNext[1] - pPrev[1];
    const len = Math.hypot(dx, dy) || 1;
    dx /= len;
    dy /= len;
    const nx = -dy;
    const ny = dx;
    const hw = Math.max(0.05, wFn(i / (n - 1)) * 0.5);
    left[i] = [pts[i][0] + nx * hw, pts[i][1] + ny * hw];
    right[i] = [pts[i][0] - nx * hw, pts[i][1] - ny * hw];
  }
  const f = fast ? (v: number) => String(Math.round(v)) : n1;
  let d = catmullPath(left, false, fast);
  const rl = right[n - 1];
  d += `L${f(rl[0])} ${f(rl[1])}`;
  const rrev: Pt[] = new Array(n);
  for (let i = 0; i < n; i++) rrev[i] = right[n - 1 - i];
  const rcFull = catmullPath(rrev, false, fast);
  const idx = rcFull.indexOf('C');
  if (idx >= 0) d += rcFull.slice(idx);
  return d + 'Z';
}

export function bez3(p0: Pt, p1: Pt, p2: Pt, p3: Pt, u: number): Pt {
  const v = 1 - u;
  const a = v * v * v, b = 3 * v * v * u, c = 3 * v * u * u, d = u * u * u;
  return [a * p0[0] + b * p1[0] + c * p2[0] + d * p3[0], a * p0[1] + b * p1[1] + c * p2[1] + d * p3[1]];
}

export function bez2(p0: Pt, p1: Pt, p2: Pt, u: number): Pt {
  const v = 1 - u;
  return [v * v * p0[0] + 2 * v * u * p1[0] + u * u * p2[0], v * v * p0[1] + 2 * v * u * p1[1] + u * u * p2[1]];
}

export function waveCurvePts(
  p0: Pt,
  p1: Pt,
  p2: Pt,
  p3: Pt,
  n: number,
  t: number,
  amp: number,
  freq: number,
  phase = 0,
  grow = 1,
): Pt[] {
  const out: Pt[] = [];
  for (let i = 0; i <= n; i++) {
    const u = (i / n) * grow;
    const uc = Math.min(1, Math.max(0, u));
    const [x, y] = bez3(p0, p1, p2, p3, uc);
    const [xa, ya] = bez3(p0, p1, p2, p3, Math.max(0, uc - 0.02));
    const [xb, yb] = bez3(p0, p1, p2, p3, Math.min(1, uc + 0.02));
    const dx = xb - xa, dy = yb - ya;
    const len = Math.hypot(dx, dy) || 1;
    const nx = -dy / len, ny = dx / len;
    const s = Math.sin(uc * freq - t * 2.2 + phase) * amp * uc;
    const s2 = Math.sin(uc * freq * 1.7 + t * 1.4 + phase * 1.3) * amp * 0.35 * uc;
    out.push([x + nx * (s + s2), y + ny * (s + s2)]);
  }
  return out;
}

export function arcWedge(cx: number, cy: number, r1: number, r2: number, a0: number, a1: number): string {
  const p1 = polar(cx, cy, r2, a0);
  const p2 = polar(cx, cy, r2, a1);
  const p3 = polar(cx, cy, r1, a1);
  const p4 = polar(cx, cy, r1, a0);
  const large = a1 - a0 > Math.PI ? 1 : 0;
  return `M ${n1(p1[0])} ${n1(p1[1])} A ${n1(r2)} ${n1(r2)} 0 ${large} 1 ${n1(p2[0])} ${n1(p2[1])} L ${n1(p3[0])} ${n1(p3[1])} A ${n1(r1)} ${n1(r1)} 0 ${large} 0 ${n1(p4[0])} ${n1(p4[1])} Z`;
}

export function petalShape(len: number, wid: number): string {
  return `M 0 0 C ${n1(-wid)} ${n1(-len * 0.2)}, ${n1(-wid * 1.05)} ${n1(-len * 0.78)}, 0 ${n1(-len)} C ${n1(wid * 1.05)} ${n1(-len * 0.78)}, ${n1(wid)} ${n1(-len * 0.2)}, 0 0 Z`;
}

export function sakuraPetalShape(len: number, wid: number): string {
  return `M 0 0 C ${n1(-wid * 0.95)} ${n1(-len * 0.18)}, ${n1(-wid * 1.05)} ${n1(-len * 0.76)}, ${n1(-wid * 0.4)} ${n1(-len)} L 0 ${n1(-len * 0.82)} L ${n1(wid * 0.4)} ${n1(-len)} C ${n1(wid * 1.05)} ${n1(-len * 0.76)}, ${n1(wid * 0.95)} ${n1(-len * 0.18)}, 0 0 Z`;
}

export function fourStarPath(rOut: number, rIn: number): string {
  const k = rIn;
  return `M 0 ${n1(-rOut)} Q ${n1(k)} ${n1(-k)} ${n1(rOut)} 0 Q ${n1(k)} ${n1(k)} 0 ${n1(rOut)} Q ${n1(-k)} ${n1(k)} ${n1(-rOut)} 0 Q ${n1(-k)} ${n1(-k)} 0 ${n1(-rOut)} Z`;
}

export function spiralPts(cx: number, cy: number, r0: number, r1: number, turns: number, a0: number, n = 28): Pt[] {
  const pts: Pt[] = [];
  for (let i = 0; i <= n; i++) {
    const u = i / n;
    const r = lerp(r0, r1, u);
    const a = a0 + u * turns * Math.PI * 2;
    pts.push([cx + Math.cos(a) * r, cy + Math.sin(a) * r]);
  }
  return pts;
}

export function addLinearGrad(
  defs: Element,
  id: string,
  stops: Array<[number, string, number?]>,
  x1 = 0, y1 = 0, x2 = 0, y2 = 1,
): string {
  const lg = el('linearGradient', { id, x1, y1, x2, y2 }, defs);
  for (const [off, col, op] of stops) {
    el('stop', { offset: off, 'stop-color': col, 'stop-opacity': op === undefined ? 1 : op }, lg);
  }
  return `url(#${id})`;
}

export function addRadialGrad(
  defs: Element,
  id: string,
  stops: Array<[number, string, number?]>,
  cx = 0.5, cy = 0.45, r = 0.55,
): string {
  const rg = el('radialGradient', { id, cx, cy, r }, defs);
  for (const [off, col, op] of stops) {
    el('stop', { offset: off, 'stop-color': col, 'stop-opacity': op === undefined ? 1 : op }, rg);
  }
  return `url(#${id})`;
}

export function addGlow(defs: Element, root: Element, id: string, cx: number, cy: number, r: number, color: string, opacity: number): SVGCircleElement {
  const grad = addRadialGrad(defs, id + '-g', [[0, color, 1], [0.5, color, 0.45], [1, color, 0]], 0.5, 0.5, 0.5);
  return el('circle', { cx, cy, r, fill: grad, opacity }, root) as SVGCircleElement;
}

export function addBeadRing(parent: Element, cx: number, cy: number, r: number, count: number, beadR: number, fill: string, stroke: string): SVGGElement {
  const grp = g(parent);
  for (let i = 0; i < count; i++) {
    const a = (i / count) * Math.PI * 2;
    const [x, y] = polar(cx, cy, r, a);
    el('circle', { cx: n1(x), cy: n1(y), r: beadR, fill, stroke, 'stroke-width': 0.6 }, grp);
  }
  return grp;
}

export function setStrokeDraw(node: SVGElement, p: number): void {
  const u = clamp01(p);
  sa(node, { strokeDasharray: '100 100', strokeDashoffset: n1((1 - u) * 100) });
}

export function prepDraw(node: SVGElement): void {
  node.setAttribute('pathLength', '100');
}

export function transformOrigin(cx: number, cy: number, scale: number, deg = 0, dx = 0, dy = 0): string {
  return `translate(${n1(cx + dx)} ${n1(cy + dy)}) rotate(${n1(deg)}) scale(${n1(scale)}) translate(${n1(-cx)} ${n1(-cy)})`;
}

export interface ViewMaps {
  ly: (refY: number) => number;
  skyY: (refY: number) => number;
  lowScale: number;
  groundY: number;
  compBottom: number;
  logoTop: number;
  skyScale: number;
}

// Responsive phone vertical mapping: reference viewport 412x842 (composerBottom=485, logoTop=270)
export function getViewportMaps(ctx: MuchaSceneCtx): ViewMaps {
  const compEl = typeof document !== 'undefined' ? document.querySelector('.composer-card') : null;
  const logoEl = typeof document !== 'undefined' ? document.querySelector('.empty-logo') : null;
  const compBottom = compEl ? compEl.getBoundingClientRect().bottom : ctx.vh * 0.576;
  const logoTop = logoEl ? logoEl.getBoundingClientRect().top : ctx.vh * 0.32;
  const refSpan = 373;
  const dstTop = compBottom + 2;
  const dstSpan = (ctx.vh + 22) - dstTop;
  const s = dstSpan / refSpan;
  const ly = (refY: number) => dstTop + (refY - 485) * s;
  const skyScale = Math.max(0.62, Math.min(1.2, (logoTop - 8) / 262));
  const skyY = (refY: number) => refY * skyScale;
  return { ly, skyY, lowScale: s, groundY: ctx.vh + 16, compBottom, logoTop, skyScale };
}

export function addAdaptiveBgGrad(
  defs: Element,
  id: string,
  cTop: string,
  cMid: string,
  cBot: string,
  logoBand: string,
  logoTop: number,
  vh: number,
): string {
  const yA = clamp01((logoTop - 10) / Math.max(1, vh));
  const yB = clamp01((logoTop + 72) / Math.max(1, vh));
  const cand: Array<[number, string]> = [
    [0, cTop],
    [Math.max(0.02, yA * 0.55), cMid],
    [Math.max(0.05, yA - 0.045), mixHex(cMid, logoBand, 0.6)],
    [Math.max(0.06, yA), logoBand],
    [Math.min(0.9, yB), logoBand],
    [Math.min(0.94, yB + 0.05), mixHex(logoBand, cBot, 0.55)],
    [Math.min(0.98, yB + 0.12), cBot],
    [1, cBot],
  ];
  cand.sort((a, b) => a[0] - b[0]);
  const out: Array<[number, string]> = [[0, cand[0][1]]];
  for (let i = 1; i < cand.length - 1; i++) {
    const prevOff = out[out.length - 1][0];
    if (cand[i][0] - prevOff >= 0.014 && cand[i][0] <= 0.986) out.push([cand[i][0], cand[i][1]]);
  }
  out.push([1, cBot]);
  return addLinearGrad(defs, id, out, 0, 0, 0, 1);
}

export function bgWashOpacity(t: number, T: number, peak = 0.94, inEnd = 1.05, outDur = 2.45): number {
  const inP = easeInOutCubic(seg(t, 0, inEnd));
  const outStart = Math.max(inEnd + 0.2, T - outDur);
  const outP = easeInOutCubic(seg(t, outStart, T - 0.06));
  return peak * inP * (1 - outP);
}

export function rootGuardOpacity(t: number, T: number, guardSec = 0.45): number {
  return 1 - easeInOutCubic(seg(t, T - guardSec, T));
}

// Cached batch attribute writer: skips setAttribute when value unchanged
const attrCache = new WeakMap<Element, Map<string, string>>();

export function sa(node: Element, attrs: Record<string, string | number | undefined>): void {
  let m = attrCache.get(node);
  if (!m) {
    m = new Map<string, string>();
    attrCache.set(node, m);
  }
  for (const k of Object.keys(attrs)) {
    const v = attrs[k];
    if (v === undefined || v === null) continue;
    const s = String(v);
    if (m.get(k) === s) continue;
    m.set(k, s);
    const name = ATTR_CAMEL[k] || k.replace(/[A-Z]/g, (ch) => '-' + ch.toLowerCase());
    node.setAttribute(name, s);
  }
}

export function mixHex(c1: string, c2: string, u: number): string {
  const t = clamp01(u);
  const a = parseInt(c1.slice(1), 16);
  const b = parseInt(c2.slice(1), 16);
  const r = Math.round(((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * t);
  const gch = Math.round(((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * t);
  const bl = Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
  return `rgb(${r},${gch},${bl})`;
}

// Flame-petal ray growing along -y from origin (Mucha rounded flame sun-ray)
export function flameRayPath(len: number, wid: number): string {
  const l = len, w = wid;
  return `M 0 0 C ${n1(-w)} ${n1(-l * 0.28)}, ${n1(-w * 0.62)} ${n1(-l * 0.78)}, 0 ${n1(-l)} C ${n1(w * 0.62)} ${n1(-l * 0.78)}, ${n1(w)} ${n1(-l * 0.28)}, 0 0 Z`;
}

export function buildFlameRayRing(
  parent: Element,
  cx: number, cy: number,
  count: number,
  rInner: number,
  lenA: number, lenB: number,
  wid: number,
  fillA: string, fillB: string,
  tone: MuchaTone,
): SVGGElement {
  const grp = g(parent);
  for (let i = 0; i < count; i++) {
    const deg = (i / count) * 360;
    const rg = g(grp, { transform: `translate(${n1(cx)} ${n1(cy)}) rotate(${n1(deg)}) translate(0 ${n1(-rInner)})` });
    path(flameRayPath(i % 2 === 0 ? lenA : lenB, i % 2 === 0 ? wid : wid * 0.78), {
      fill: i % 2 === 0 ? fillA : fillB, stroke: tone.goldDeep, 'stroke-width': 0.9, 'stroke-linejoin': 'round',
    }, rg);
  }
  return grp;
}

// Braided gold rope ring (Mucha twisted gold halo border)
export function braidRing(parent: Element, cx: number, cy: number, r: number, tone: MuchaTone, w = 4.5): SVGGElement {
  const grp = g(parent);
  el('circle', { cx, cy, r, fill: 'none', stroke: tone.goldDeep, 'stroke-width': w + 1.2 }, grp);
  el('circle', { cx, cy, r, fill: 'none', stroke: tone.goldHi, 'stroke-width': w }, grp);
  el('circle', { cx, cy, r, fill: 'none', stroke: tone.goldDeep, 'stroke-width': w - 0.6, 'stroke-dasharray': '2.6 3.4' }, grp);
  return grp;
}

// Mucha plump cumulus cloud band with rounded scallops, inner gold contours & embedded volutes
export function muchaCloudBand(
  parent: Element,
  w: number,
  fill: string,
  tone: MuchaTone,
  opts?: { h?: number; lineStroke?: string },
): SVGGElement {
  const grp = g(parent);
  const h = opts?.h ?? 20;
  const top: Pt[] = [];
  const bot: Pt[] = [];
  const N = 32;
  for (let i = 0; i <= N; i++) {
    const u = i / N;
    const x = lerp(-w / 2, w / 2, u);
    const env = Math.pow(Math.sin(Math.PI * u), 0.6);
    const puff1 = Math.pow(Math.abs(Math.sin(u * Math.PI * 4.6 + 0.2)), 0.55);
    const puff2 = Math.pow(Math.abs(Math.sin(u * Math.PI * 2.3 + 0.65)), 0.6);
    const puff3 = 0.5 + 0.5 * Math.sin(u * Math.PI * 7.2 - 0.4);
    const lobe = 0.5 * puff1 + 0.35 * puff2 + 0.15 * puff3;
    const yTop = -h * env * (0.32 + 0.95 * lobe);
    const yBot = -h * env * (0.05 + 0.08 * Math.sin(u * Math.PI * 3));
    top.push([x, yTop]);
    bot.push([x, yBot]);
  }
  const stripM0 = (s: string) => s.replace(/^M\s*-?[\d.]+\s*-?[\d.]+/, '');
  const dTop = catmullPath(top);
  const revBot = bot.slice().reverse();
  const dBot = stripM0(catmullPath(revBot));
  path(dTop + dBot + 'Z', { fill, stroke: tone.goldDeep, 'stroke-width': 1.15, 'stroke-linejoin': 'round' }, grp);
  const innerTop: Pt[] = [];
  for (let i = 1; i < top.length - 1; i += 2) innerTop.push([top[i][0] * 0.94, top[i][1] * 0.72 - h * 0.06]);
  const lc = opts?.lineStroke ?? tone.goldDeep;
  const vL = spiralPts(-w * 0.29, -h * 0.24, h * 0.24, 0.8, 1.15, 0.4, 10);
  const vR = spiralPts(w * 0.29, -h * 0.24, h * 0.24, 0.8, 1.15, Math.PI + 0.4, 10);
  path(catmullPath(innerTop) + ' ' + catmullPath(vL) + ' ' + catmullPath(vR), { fill: 'none', stroke: lc, 'stroke-width': 0.75, 'stroke-linecap': 'round', opacity: 0.78 }, grp);
  return grp;
}

export function haloJewelCenter(parent: Element, cx: number, cy: number, r: number, tone: MuchaTone): SVGGElement {
  const grp = g(parent);
  const defs = parent.ownerSVGElement ? (parent.ownerSVGElement.querySelector('defs') as Element) : null;
  const grad = defs
    ? addRadialGrad(defs, `jewel-${cx}-${cy}-${r}`.replace(/\./g, '_'), [[0, '#FFFDF0'], [0.55, tone.goldHi], [1, tone.gold]], 0.4, 0.35, 0.65)
    : tone.goldHi;
  el('circle', { cx, cy, r, fill: grad, stroke: tone.goldDeep, 'stroke-width': 0.9 }, grp);
  for (let i = 0; i < 8; i++) {
    const pg = g(grp, { transform: `translate(${n1(cx)} ${n1(cy)}) rotate(${i * 45})` });
    path(petalShape(r * 0.62, r * 0.24), { fill: i % 2 ? tone.goldHi : '#F2B880', stroke: tone.goldDeep, 'stroke-width': 0.5 }, pg);
  }
  el('circle', { cx, cy, r: n1(r * 0.3), fill: '#D94B74', stroke: tone.goldDeep, 'stroke-width': 0.7 }, grp);
  el('circle', { cx: n1(cx - r * 0.08), cy: n1(cy - r * 0.09), r: n1(r * 0.11), fill: '#FFE3EC', opacity: 0.85 }, grp);
  return grp;
}

// Art-nouveau scallop shell fan ornament (marine medallion); inner wedges fan out via update
export function muchaScallopShell(
  parent: Element,
  r: number,
  colA: string,
  colB: string,
  tone: MuchaTone,
): { root: SVGGElement; ribs: Array<{ node: SVGElement; deg: number }>; body: SVGElement } {
  const root = g(parent);
  const body = g(root);
  const grad = addLinearGrad(root.ownerSVGElement!.querySelector('defs') as Element, `shell-g-${Math.random().toString(36).slice(2, 8)}`, [[0, colA], [1, colB]], 0, 0, 0, 1);
  // Fan wedges built as 9 sectors in local coords: hinge at (0,0), opening upward to (-r..+r, -r*0.95)
  const ribs: Array<{ node: SVGElement; deg: number }> = [];
  const n = 9;
  for (let i = 0; i < n; i++) {
    const deg = lerp(-64, 64, i / (n - 1));
    const wedge = g(body);
    const a0 = ((deg - 6.5) * Math.PI) / 180, a1 = ((deg + 6.5) * Math.PI) / 180;
    const p0 = [Math.sin(a0) * r, -Math.cos(a0) * r];
    const p1 = [Math.sin(a1) * r, -Math.cos(a1) * r];
    const d = `M 0 0 L ${n1(p0[0])} ${n1(p0[1])} Q ${n1(Math.sin((deg * Math.PI) / 180) * r * 1.12)} ${n1(-Math.cos((deg * Math.PI) / 180) * r * 1.12)} ${n1(p1[0])} ${n1(p1[1])} Z`;
    const wpath = path(d, { fill: i % 2 === 0 ? grad : colB, stroke: tone.goldDeep, 'stroke-width': 0.85, 'stroke-linejoin': 'round' }, wedge);
    ribs.push({ node: wedge as unknown as SVGElement, deg });
    void wpath;
  }
  // hinge base cap & two ears
  path(`M ${n1(-r * 0.24)} 2 L ${n1(r * 0.24)} 2 L ${n1(r * 0.3)} -6 Q 0 ${n1(-r * 0.18)} ${n1(-r * 0.3)} -6 Z`, { fill: tone.goldHi, stroke: tone.goldDeep, 'stroke-width': 1 }, body);
  el('circle', { cx: 0, cy: -2, r: r * 0.06, fill: tone.goldDeep }, body);
  return { root, ribs, body: body as unknown as SVGElement };
}

export function haloMandala(parent: Element, cx: number, cy: number, r: number, color: string, petals = 12): SVGGElement {
  const grp = g(parent, { opacity: 0.5 });
  for (let i = 0; i < petals; i++) {
    const pg = g(grp, { transform: `translate(${n1(cx)} ${n1(cy)}) rotate(${n1((i / petals) * 360)})` });
    path(`M 0 ${n1(-r * 0.22)} C ${n1(-r * 0.13)} ${n1(-r * 0.42)}, ${n1(-r * 0.12)} ${n1(-r * 0.76)}, 0 ${n1(-r * 0.9)} C ${n1(r * 0.12)} ${n1(-r * 0.76)}, ${n1(r * 0.13)} ${n1(-r * 0.42)}, 0 ${n1(-r * 0.22)} Z`, {
      fill: 'none', stroke: color, 'stroke-width': 0.75,
    }, pg);
  }
  el('circle', { cx: n1(cx), cy: n1(cy), r: n1(r * 0.2), fill: 'none', stroke: color, 'stroke-width': 0.8 }, grp);
  return grp;
}

// Fine engraved gold aureole: alternating rays + hairline ring + bead-tipped outer crown (3 static nodes total)
export function goldRayHalo(
  parent: Element,
  cx: number,
  cy: number,
  rInner: number,
  rOuter: number,
  count: number,
  tone: MuchaTone,
): SVGGElement {
  const grp = g(parent);
  el('circle', { cx: n1(cx), cy: n1(cy), r: n1(rInner), fill: 'none', stroke: tone.gold, 'stroke-width': 0.85, opacity: 0.72 }, grp);
  let d = '';
  for (let i = 0; i < count; i++) {
    const a = (i / count) * Math.PI * 2;
    const r0 = rInner + 1.8;
    const r1 = i % 2 === 0 ? rOuter : lerp(rInner, rOuter, 0.68);
    const [x0, y0] = polar(cx, cy, r0, a);
    const [x1, y1] = polar(cx, cy, r1, a);
    d += `M${n1(x0)} ${n1(y0)}L${n1(x1)} ${n1(y1)}`;
  }
  path(d, { fill: 'none', stroke: tone.goldHi, 'stroke-width': 0.85, 'stroke-linecap': 'round', opacity: 0.78 }, grp);
  const rb = rOuter + 2.4;
  const step = (2 * Math.PI * rb) / count;
  el('circle', {
    cx: n1(cx), cy: n1(cy), r: n1(rb), fill: 'none', stroke: tone.gold, 'stroke-width': 2.2, 'stroke-linecap': 'round',
    'stroke-dasharray': `0.01 ${step.toFixed(2)}`, opacity: 0.85,
  }, grp);
  return grp;
}

// Fine concentric gold graduation ticks (engraved dial ring, single merged path)
export function goldTickRing(parent: Element, cx: number, cy: number, rIn: number, rOut: number, count: number, tone: MuchaTone, opacity = 0.62): SVGElement {
  let d = '';
  for (let i = 0; i < count; i++) {
    const a = (i / count) * Math.PI * 2;
    const r0 = i % 6 === 0 ? rIn - 1.6 : rIn;
    const [x0, y0] = polar(cx, cy, r0, a);
    const [x1, y1] = polar(cx, cy, rOut, a);
    d += `M${n1(x0)} ${n1(y0)}L${n1(x1)} ${n1(y1)}`;
  }
  return path(d, { fill: 'none', stroke: tone.goldHi, 'stroke-width': 0.75, opacity: n1(opacity) }, parent);
}

// Mucha peacock feather in local coords: quill at (0,0), feather pointing up (-y) of given length. Static nodes.
export function peacockFeather(parent: Element, len: number, tone: MuchaTone, isLight: boolean): SVGGElement {
  const grp = g(parent);
  const ey = -len * 0.86;
  const rx = len * 0.112, ry = len * 0.14;
  path(`M 0 0 Q ${n1(len * 0.05)} ${n1(-len * 0.45)} 0 ${n1(-len * 0.99)}`, { fill: 'none', stroke: tone.goldDeep, 'stroke-width': 0.95, 'stroke-linecap': 'round' }, grp);
  let barbs = '';
  let goldBarbs = '';
  for (let i = 0; i < 26; i++) {
    const u = i / 25;
    const by = lerp(-len * 0.18, -len * 0.985, u);
    const spread = Math.sin(Math.PI * Math.pow(u, 0.78)) * len * 0.135 * (u > 0.82 ? lerp(1, 0.45, (u - 0.82) / 0.18) : 1);
    const tipY = by - len * 0.085;
    barbs += `M0 ${n1(by)}Q${n1(-spread * 0.48)} ${n1(by - len * 0.04)} ${n1(-spread)} ${n1(tipY)} `;
    barbs += `M0 ${n1(by)}Q${n1(spread * 0.48)} ${n1(by - len * 0.04)} ${n1(spread)} ${n1(tipY)} `;
    if (i % 3 === 0) {
      const gs = spread * 0.62;
      goldBarbs += `M0 ${n1(by)}Q${n1(-gs * 0.5)} ${n1(by - len * 0.03)} ${n1(-gs)} ${n1(by - len * 0.06)} `;
      goldBarbs += `M0 ${n1(by)}Q${n1(gs * 0.5)} ${n1(by - len * 0.03)} ${n1(gs)} ${n1(by - len * 0.06)} `;
    }
  }
  path(barbs, { fill: 'none', stroke: isLight ? '#2F9484' : '#67DCC0', 'stroke-width': 0.72, 'stroke-linecap': 'round', opacity: 0.85 }, grp);
  path(goldBarbs, { fill: 'none', stroke: tone.goldHi, 'stroke-width': 0.6, 'stroke-linecap': 'round', opacity: 0.85 }, grp);
  el('ellipse', { cx: 0, cy: n1(ey), rx: n1(rx), ry: n1(ry), fill: '#23847C', stroke: tone.goldHi, 'stroke-width': 0.95 }, grp);
  el('ellipse', { cx: 0, cy: n1(ey - ry * 0.04), rx: n1(rx * 0.66), ry: n1(ry * 0.68), fill: '#3456B0', stroke: tone.gold, 'stroke-width': 0.5 }, grp);
  el('ellipse', { cx: 0, cy: n1(ey - ry * 0.06), rx: n1(rx * 0.34), ry: n1(ry * 0.37), fill: '#E8B85C' }, grp);
  el('ellipse', { cx: 0, cy: n1(ey - ry * 0.1), rx: n1(rx * 0.16), ry: n1(ry * 0.18), fill: '#B74C78' }, grp);
  return grp;
}

// Double gold arched poster frame with corner rosettes — returns outer draw paths + static details group
export function posterFrame(parent: Element, vw: number, vh: number, tone: MuchaTone): { g: SVGGElement; drawPaths: SVGElement[]; staticG: SVGGElement } {
  const fg = g(parent);
  const m = 8;
  const archY = 36;
  const archH = 26;
  const frameD = `M ${m} ${vh - m} L ${m} ${archY + archH} Q ${m} ${archY - 6} ${n1(vw * 0.18)} ${archY - 4} Q ${n1(vw * 0.5)} ${archY - 22} ${n1(vw * 0.82)} ${archY - 4} Q ${vw - m} ${archY - 6} ${vw - m} ${archY + archH} L ${vw - m} ${vh - m}`;
  const innerM = m + 4;
  const frameInnerD = `M ${innerM} ${vh - m - 4} L ${innerM} ${archY + archH + 2} Q ${innerM} ${archY + 1} ${n1(vw * 0.18)} ${archY + 3} Q ${n1(vw * 0.5)} ${archY - 14} ${n1(vw * 0.82)} ${archY + 3} Q ${vw - innerM} ${archY + 1} ${vw - innerM} ${archY + archH + 2} L ${vw - innerM} ${vh - m - 4}`;
  const p1 = path(frameD, { fill: 'none', stroke: tone.gold, 'stroke-width': 1.7, 'stroke-linecap': 'round' }, fg);
  const p2 = path(frameInnerD, { fill: 'none', stroke: tone.goldHi, 'stroke-width': 0.95, 'stroke-linecap': 'round' }, fg);
  prepDraw(p1); prepDraw(p2);
  const staticG = g(fg);
  for (const [cx, cy] of [[m + 4, archY + archH - 4], [vw - m - 4, archY + archH - 4]]) {
    for (let k = 0; k < 4; k++) {
      const rg = g(staticG, { transform: `translate(${n1(cx)} ${n1(cy)}) rotate(${k * 90})` });
      path(petalShape(9, 4), { fill: tone.goldHi, stroke: tone.goldDeep, 'stroke-width': 0.6 }, rg);
    }
    el('circle', { cx: n1(cx), cy: n1(cy), r: 2.2, fill: tone.goldDeep }, staticG);
  }
  return { g: fg, drawPaths: [p1, p2], staticG };
}

