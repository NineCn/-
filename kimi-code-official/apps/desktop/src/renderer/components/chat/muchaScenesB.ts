import {
  Pt, MuchaSceneBuilder, makeTone,
  el, g, path, clamp01, lerp, smoothstep, easeOutCubic, easeInCubic, easeInOutCubic, easeOutBack,
  seg, n1, polar, catmullPath, ribbonPath, bez2, bez3, waveCurvePts, arcWedge, petalShape, sakuraPetalShape,
  fourStarPath, spiralPts, addLinearGrad, addRadialGrad, addGlow, addBeadRing, setStrokeDraw, prepDraw,
  sa, mixHex, buildFlameRayRing, braidRing, muchaCloudBand, haloMandala, posterFrame, getViewportMaps, addAdaptiveBgGrad, haloJewelCenter,
  goldRayHalo, goldTickRing,
} from './muchaArtLib';

// ================= Scene 6: Spiral Galaxy & Peacock Comets (refined striated tails) =================
export const buildGalaxyMucha: MuchaSceneBuilder = (ctx) => {
  const { defs, root, vw, vh, isLight } = ctx;
  const tone = makeTone(isLight);
  const vm = getViewportMaps(ctx);
  const T = 8.4;
  const cx = vw * 0.5;
  const skyAvailH = Math.max(100, (vm.logoTop - 14) - 40);
  const cy = 40 + skyAvailH * 0.5;
  const galR = Math.min(vw * 0.3, skyAvailH / 1.32);
  const flat = 0.58;
  const tilt = -0.24;

  const bgMode = ctx.themeMode || (isLight ? 'light' : 'dark');
  const bgFill = bgMode === 'light'
    ? addAdaptiveBgGrad(defs, 'ms6-bg', '#D5D7F2', '#ECE6F7', '#D3D7F2', '#F8EFDA', vm.logoTop, vh)
    : bgMode === 'phantom'
      ? addAdaptiveBgGrad(defs, 'ms6-bg', '#0E1234', '#1E1A4E', '#0B1432', '#152044', vm.logoTop, vh)
      : addAdaptiveBgGrad(defs, 'ms6-bg', '#101538', '#231E57', '#0E1838', '#1B2652', vm.logoTop, vh);
  const bg = el('rect', { class: 'mucha-bg-wash', 'data-peak': '0.95', x: 0, y: 0, width: vw, height: vh, fill: bgFill, opacity: 0 }, root);

  // Ornamental star field
  const ornStars: Array<{ node: SVGGElement; x: number; y: number; ph: number }> = [];
  for (let i = 0; i < 24; i++) {
    const sg = g(root);
    const r = 4.5 + (i % 3) * 3;
    path(fourStarPath(r * 1.5, r * 0.35), { fill: tone.gold, opacity: 0.82 }, sg);
    path(fourStarPath(r * 0.8, r * 0.25), { fill: tone.goldHi, transform: 'rotate(45)' }, sg);
    el('circle', { cx: 0, cy: 0, r: r * 0.2, fill: tone.cream }, sg);
    const x = 20 + ((i * 127) % (vw - 40));
    const y = i % 2 === 0 ? vm.skyY(24 + ((i * 41) % 228)) : vm.ly(508 + ((i * 67) % 318));
    ornStars.push({ node: sg, x, y, ph: i * 0.9 });
  }

  const galRoot = g(root, { transform: `translate(${n1(cx)} ${n1(cy)})` });

  const ARM_TURNS = 4.7;
  const armPhase = (m: number, u: number) => m * ((Math.PI * 2) / 3) + 0.15 + Math.pow(u, 0.85) * ARM_TURNS;

  interface Arm { band: SVGElement; fil: SVGElement[] }
  const arms: Arm[] = [];
  const armCols = [
    ['#B48BF0', '#6B8DF2', '#EAF8FF'],
    ['#54C8E8', '#7E7CE8', '#F7D8F2'],
    ['#F2A6CE', '#9C7BE8', '#C8F2FF'],
  ];
  for (let m = 0; m < 3; m++) {
    const col = armCols[m];
    const fill = addLinearGrad(defs, `ms6-arm${m}`, [[0, col[0], 0.94], [0.55, col[1], 0.92], [1, col[2], 0.9]], 0, 0, 1, 0.6);
    arms.push({
      band: path('', { fill, stroke: tone.goldHi, 'stroke-width': 1.15 }, galRoot),
      fil: [0, 1].map(() => path('', { fill: 'none', stroke: tone.cream, 'stroke-width': 0.85, opacity: 0.7 }, galRoot)),
    });
  }

  const hairFil: SVGElement[] = [];
  for (let i = 0; i < 12; i++) {
    hairFil.push(path('', { fill: 'none', stroke: isLight ? '#C9983E' : tone.goldHi, 'stroke-width': 0.8 }, galRoot));
  }

  const coreG = g(galRoot);
  addGlow(defs, coreG, 'ms6-coreglow', 0, 0, galR * 1.05, isLight ? '#B5B9FF' : '#8C7BFF', isLight ? 0.55 : 0.65);
  const coreGrad = addRadialGrad(defs, 'ms6-core', [[0, '#FFFDF0'], [0.42, '#FFE6A8'], [0.8, '#EBA86E'], [1, '#C47EC8']], 0.45, 0.4, 0.6);
  el('circle', { cx: 0, cy: 0, r: galR * 0.2, fill: coreGrad, stroke: tone.goldDeep, 'stroke-width': 1.6 }, coreG);
  haloMandala(coreG, 0, 0, galR * 0.17, tone.goldDeep, 10);
  braidRing(coreG, 0, 0, galR * 0.23, tone, 3.2);
  addBeadRing(coreG, 0, 0, galR * 0.27, 26, 1.3, tone.cream, tone.goldDeep);
  goldRayHalo(coreG, 0, 0, galR * 0.3, galR * 0.42, 24, tone);

  const ripples = [0, 1, 2].map(() => el('ellipse', { cx: 0, cy: 0, rx: 10, ry: 6, fill: 'none', stroke: tone.goldHi, 'stroke-width': 1.4 }, galRoot));

  interface Gem { node: SVGGElement; rr: number; uArm: number; a0: number; onArm: boolean; ph: number }
  const gems: Gem[] = [];
  for (let i = 0; i < 24; i++) {
    const gg = g(galRoot);
    path(fourStarPath(4.8 + (i % 3), 1.2), { fill: i % 2 ? tone.goldHi : tone.cream, stroke: tone.goldDeep, 'stroke-width': 0.5 }, gg);
    const onArm = i % 2 === 0;
    gems.push({ node: gg, rr: 0.26 + ((i * 37) % 70) / 100, uArm: 0.12 + ((i * 29) % 84) / 100, a0: (i * 2.399) % (Math.PI * 2), onArm, ph: i * 0.7 });
  }

  // Lower celestial crescent & orbital wreath
  const lowerG = g(root);
  const lowRibBands: SVGElement[] = [];
  const lowRibFill = addLinearGrad(defs, 'ms6-lrb', [[0, '#B4B0F0', 0.12], [0.5, '#E9C8F2', 0.55], [1, '#B4B0F0', 0.12]], 0, 0, 1, 0);
  for (let i = 0; i < 2; i++) lowRibBands.push(path('', { fill: lowRibFill, stroke: tone.gold, 'stroke-width': 0.9 }, lowerG));
  const cresMoonG = g(lowerG);
  const cresFill = addLinearGrad(defs, 'ms6-cres', [[0, tone.goldHi], [1, tone.gold]], 0, 0, 1, 1);
  path('M 22 -34 A 42 42 0 1 0 22 34 A 32 32 0 1 1 22 -34 Z', { fill: cresFill, stroke: tone.goldDeep, 'stroke-width': 1.4 }, cresMoonG);
  el('circle', { cx: -26, cy: -14, r: 2.2, fill: tone.goldDeep, opacity: 0.65 }, cresMoonG);
  el('circle', { cx: -31, cy: 1, r: 2.6, fill: tone.goldDeep, opacity: 0.65 }, cresMoonG);
  el('circle', { cx: -25, cy: 16, r: 2, fill: tone.goldDeep, opacity: 0.65 }, cresMoonG);
  const lowGoldLine = path('', { fill: 'none', stroke: tone.goldHi, 'stroke-width': 1, 'stroke-linecap': 'round', opacity: 0.8 }, lowerG);
  const orbitRingsG = g(lowerG);
  el('ellipse', { cx: 0, cy: 0, rx: 112, ry: 34, fill: 'none', stroke: tone.gold, 'stroke-width': 1.2, transform: 'rotate(-10)' }, orbitRingsG);
  el('ellipse', { cx: 0, cy: 0, rx: 136, ry: 44, fill: 'none', stroke: tone.goldHi, 'stroke-width': 0.9, transform: 'rotate(8)' }, orbitRingsG);
  const orbitSat: Array<{ node: SVGGElement; rx: number; ry: number; ph: number; a0: number }> = [];
  for (let i = 0; i < 4; i++) {
    const sg = g(lowerG);
    path(fourStarPath(8 + (i % 2) * 3, 2.2), { fill: tone.goldHi, stroke: tone.goldDeep, 'stroke-width': 0.8 }, sg);
    orbitSat.push({ node: sg, rx: i % 2 ? 112 : 136, ry: i % 2 ? 34 : 44, ph: i * 1.6, a0: i * 1.7 });
  }

  // Refined comet tail rig: userSpaceOnUse gradients always aligned from head -> tail (any direction)
  interface CometTailRig {
    veilA: SVGElement; veilB: SVGElement; ion: SVGElement;
    filA: SVGElement; filB: SVGElement; stars: SVGElement;
    headGlow: SVGElement; coma: SVGElement; head: SVGGElement;
    gVeilA: SVGElement; gVeilB: SVGElement; gIon: SVGElement;
  }
  const makeTailGrad = (id: string, stops: Array<[number, string, number]>): { url: string; node: SVGElement } => {
    const lg = el('linearGradient', { id, gradientUnits: 'userSpaceOnUse', x1: 0, y1: 0, x2: 100, y2: 0 }, defs);
    for (const [off, col, op] of stops) el('stop', { offset: off, 'stop-color': col, 'stop-opacity': op }, lg);
    return { url: `url(#${id})`, node: lg };
  };

  const makeCometTailRig = (parent: Element, tag: string, widthK: number): CometTailRig => {
    const ga = makeTailGrad(`${tag}-va`, bgMode === 'light'
      ? [[0, '#FFE08A', 0.82], [0.26, '#4ED8C4', 0.62], [0.62, '#8B7CF2', 0.34], [1, '#9B8CF5', 0]]
      : [[0, '#FFF0C2', 0.68], [0.28, '#7CE8D8', 0.52], [0.64, '#9C8CF5', 0.26], [1, '#B69CF5', 0]]);
    const gb = makeTailGrad(`${tag}-vb`, bgMode === 'light'
      ? [[0, '#FFF8DC', 0.76], [0.45, '#5AC0F5', 0.5], [1, '#8B9CF5', 0]]
      : [[0, '#F2FEFF', 0.62], [0.45, '#7CC8F8', 0.38], [1, '#8B9CF5', 0]]);
    const gi = makeTailGrad(`${tag}-ion`, [[0, '#FFFFFF', 0.96], [0.3, '#C8FBFF', 0.82], [0.72, '#8AD8FF', 0.36], [1, '#9CB8FF', 0]]);
    const veilA = path('', { fill: ga.url, stroke: 'none' }, parent);
    const veilB = path('', { fill: gb.url, stroke: 'none' }, parent);
    const ion = path('', { fill: gi.url, stroke: 'none' }, parent);
    const filA = path('', { fill: 'none', stroke: isLight ? '#C99332' : tone.goldHi, 'stroke-width': isLight ? 0.85 : 0.75, 'stroke-linecap': 'round' }, parent);
    const filB = path('', { fill: 'none', stroke: isLight ? '#F2A868' : '#E6FCFF', 'stroke-width': isLight ? 0.8 : 0.65, 'stroke-linecap': 'round' }, parent);
    const stars = path('', { fill: isLight ? '#E8A33A' : tone.goldHi }, parent);
    const headGlowFill = addRadialGrad(defs, `${tag}-hg`, [[0, '#FFFBE6', 0.9], [0.34, '#9CF2FF', 0.44], [1, '#7AA8FF', 0]], 0.5, 0.5, 0.5);
    const headGlow = el('circle', { cx: 0, cy: 0, r: n1(32 * widthK), fill: headGlowFill }, parent);
    const comaFill = addRadialGrad(defs, `${tag}-coma`, [[0, '#FFFFFF', 0.95], [0.38, '#E4FCFF', 0.72], [0.7, '#8CEAD8', 0.3], [1, '#7AD8FF', 0]], 0.5, 0.5, 0.5);
    const coma = el('circle', { cx: 0, cy: 0, r: n1(17 * widthK), fill: comaFill }, parent);
    const head = g(parent);
    const eyeGrad = addRadialGrad(defs, `${tag}-eye`, [[0, '#FFFDF0'], [0.42, '#F6D57E'], [0.78, '#38AE9A'], [1, '#2A4F9C']], 0.5, 0.5, 0.5);
    el('ellipse', { cx: 0, cy: 0, rx: n1(8.5 * widthK), ry: n1(5.4 * widthK), fill: eyeGrad, stroke: tone.goldHi, 'stroke-width': 1.1 }, head);
    el('ellipse', { cx: n1(1.2 * widthK), cy: 0, rx: n1(4 * widthK), ry: n1(2.5 * widthK), fill: '#FFFBE6', opacity: 0.92 }, head);
    path(fourStarPath(6.2 * widthK, 1.8 * widthK), { fill: '#FFFFFF' }, head);
    return { veilA, veilB, ion, filA, filB, stars, headGlow, coma, head, gVeilA: ga.node, gVeilB: gb.node, gIon: gi.node };
  };

  const hideRig = (rig: CometTailRig) => {
    sa(rig.head, { opacity: '0' });
    sa(rig.headGlow, { opacity: '0' });
    sa(rig.coma, { opacity: '0' });
    sa(rig.veilA, { opacity: '0' });
    sa(rig.veilB, { opacity: '0' });
    sa(rig.ion, { opacity: '0' });
    sa(rig.filA, { opacity: '0' });
    sa(rig.filB, { opacity: '0' });
    sa(rig.stars, { opacity: '0' });
  };

  const tinyStarD = (x: number, y: number, r: number): string => {
    const k = r * 0.28;
    return `M${n1(x)} ${n1(y - r)}L${n1(x + k)} ${n1(y - k)}L${n1(x + r)} ${n1(y)}L${n1(x + k)} ${n1(y + k)}L${n1(x)} ${n1(y + r)}L${n1(x - k)} ${n1(y + k)}L${n1(x - r)} ${n1(y)}L${n1(x - k)} ${n1(y - k)}Z`;
  };

  const renderCometTail = (rig: CometTailRig, spine: Pt[], headAngDeg: number, alpha: number, t: number, widthK: number, headScale = 1): void => {
    if (alpha <= 0.002) {
      hideRig(rig);
      return;
    }
    const n = spine.length;
    const N = n - 1;
    const hx = spine[0][0], hy = spine[0][1];
    const tip = spine[N];
    for (const ge of [rig.gVeilA, rig.gVeilB, rig.gIon]) {
      sa(ge, { x1: n1(hx), y1: n1(hy), x2: n1(tip[0]), y2: n1(tip[1]) });
    }

    sa(rig.veilA, {
      d: ribbonPath(spine, (u) => 33 * widthK * Math.pow(1 - u, 1.08) * (0.86 + 0.14 * Math.sin(u * 12 - t * 6.2)) + 0.2, true),
      opacity: n1(alpha),
    });
    const ptsB: Pt[] = spine.map((p, i) => {
      const u = i / N;
      const pPrev = spine[Math.max(0, i - 1)], pNext = spine[Math.min(N, i + 1)];
      const dx = pNext[0] - pPrev[0], dy = pNext[1] - pPrev[1];
      const l = Math.hypot(dx, dy) || 1;
      return [p[0] + (-dy / l) * 7.5 * widthK * Math.sin(u * Math.PI), p[1] + (dx / l) * 7.5 * widthK * Math.sin(u * Math.PI)];
    });
    sa(rig.veilB, { d: ribbonPath(ptsB, (u) => 18 * widthK * Math.pow(1 - u, 1.18) + 0.15, true), opacity: n1(alpha) });
    sa(rig.ion, { d: ribbonPath(spine, (u) => 7 * widthK * Math.pow(1 - u, 1.25) + 0.1, true), opacity: n1(alpha) });

    let fdA = '', fdB = '';
    for (let f = 0; f < 13; f++) {
      const sideFrac = (f - 6) / 6;
      const i0 = 1 + (f % 3);
      const iEnd = Math.max(i0 + 3, Math.min(N - 1, Math.round(N * (0.5 + (f % 5) * 0.11))));
      const fPts: Pt[] = [];
      for (let i = i0; i <= iEnd; i++) {
        const u = i / N;
        const pPrev = spine[Math.max(0, i - 1)], pNext = spine[Math.min(N, i + 1)];
        const dx = pNext[0] - pPrev[0], dy = pNext[1] - pPrev[1];
        const l = Math.hypot(dx, dy) || 1;
        const nx = -dy / l, ny = dx / l;
        const spread = 15.5 * widthK * Math.pow(u, 0.85) * sideFrac * (1 - u * 0.45);
        const wave = Math.sin(u * 16 - t * 7.5 + f * 1.4) * 1.5 * widthK * u;
        fPts.push([spine[i][0] + nx * (spread + wave), spine[i][1] + ny * (spread + wave)]);
      }
      const sub = catmullPath(fPts, false, true) + ' ';
      if (f % 2 === 0) fdA += sub; else fdB += sub;
    }
    sa(rig.filA, { d: fdA, opacity: n1(0.78 * alpha) });
    sa(rig.filB, { d: fdB, opacity: n1(0.82 * alpha) });

    let sd = '';
    for (let st = 0; st < 9; st++) {
      const idx = Math.min(N - 1, 2 + st * 2);
      const u = idx / N;
      const pPrev = spine[Math.max(0, idx - 1)], pNext = spine[Math.min(N, idx + 1)];
      const dx = pNext[0] - pPrev[0], dy = pNext[1] - pPrev[1];
      const l = Math.hypot(dx, dy) || 1;
      const nx = -dy / l, ny = dx / l;
      const off = Math.sin(st * 4.7) * 13 * widthK * u;
      const x = spine[idx][0] + nx * off, y = spine[idx][1] + ny * off;
      const r = (3.6 * (1 - u * 0.72) * widthK) * (0.68 + 0.32 * Math.sin(t * 8.5 + st * 2.3));
      sd += tinyStarD(x, y, Math.max(0.5, r));
    }
    sa(rig.stars, { d: sd, opacity: n1(0.92 * alpha) });
    sa(rig.headGlow, { cx: n1(hx), cy: n1(hy), opacity: n1(alpha) });
    sa(rig.coma, { cx: n1(hx), cy: n1(hy), opacity: n1(alpha) });
    sa(rig.head, { transform: `translate(${n1(hx)} ${n1(hy)}) rotate(${n1(headAngDeg)}) scale(${n1(headScale)})`, opacity: n1(alpha) });
  };

  // 3 comets crossing sky & lower field edge-to-edge with full natural lifetimes
  const comets: Array<{ rig: CometTailRig; t0: number; dur: number; p0: Pt; p1: Pt; p2: Pt; ph: number }> = [];
  const cPaths: Array<[number, number, Pt, Pt, Pt, boolean]> = [
    [0.5, 3.25, [-95, 42], [vw * 0.5, 4], [vw + 125, 72], true],
    [2.35, 2.95, [-100, 620], [vw * 0.5, 566], [vw + 125, 588], false],
    [4.1, 2.65, [vw + 120, 720], [vw * 0.5, 648], [-120, 692], false],
  ];
  for (let ci = 0; ci < cPaths.length; ci++) {
    const [t0, dur, rawP0, rawP1, rawP2, inSky] = cPaths[ci];
    const mpC = (p: Pt): Pt => [p[0], inSky ? vm.skyY(p[1]) : vm.ly(p[1])];
    comets.push({ rig: makeCometTailRig(root, `ms6-c${ci}`, 0.92), t0, dur, p0: mpC(rawP0), p1: mpC(rawP1), p2: mpC(rawP2), ph: ci * 2.1 });
  }

  // Final grand comet rising from condensed galaxy pearl straight off the top of the sky
  const megaG = g(root);
  const megaRig = makeCometTailRig(megaG, 'ms6-mega', 1.45);
  const megaPathRaw = (u: number): Pt => bez3([cx, cy], [cx - 85, 58], [vw * 0.88, 72], [vw * 0.74, -150], u);
  const megaPath = (u: number): Pt => megaPathRaw(u);

  const projectLocal = (lx: number, ly: number, spin: number): Pt => {
    const c = Math.cos(spin), s = Math.sin(spin);
    const ox = lx * c - ly * s;
    const oy = lx * s + ly * c;
    const ex = ox, ey = oy * flat;
    return [ex * Math.cos(tilt) - ey * Math.sin(tilt), ex * Math.sin(tilt) + ey * Math.cos(tilt)];
  };

  return {
    update(t: number) {
      for (const s of ornStars) {
        const tw = 0.5 + 0.5 * Math.sin(t * 3.2 + s.ph);
        const sc = lerp(0.2, 1, easeOutBack(seg(t, 0.3 + (s.ph % 0.6), 1.3 + (s.ph % 0.6)))) * (1 - easeInOutCubic(seg(t, 5.65, 6.65)));
        sa(s.node, {
          transform: `translate(${n1(s.x)} ${n1(s.y)}) rotate(${n1(t * 14 + s.ph * 40)}) scale(${n1(Math.max(0.001, sc * (0.85 + 0.2 * tw)))})`,
          opacity: n1(smoothstep(0.2, 0.9, t) * (1 - smoothstep(6.0, 6.7, t))),
        });
      }

      // Galaxy spiral weave entrance, smooth coil-in finale
      const coilU = easeInOutCubic(seg(t, 5.5, 6.92));
      const spin = -0.35 + t * 0.12 + coilU * 4.6;
      const shrink = lerp(1, 0.06, coilU);
      const armVis = 1 - smoothstep(6.52, 6.96, t);

      for (let m = 0; m < 3; m++) {
        const arm = arms[m];
        const growU = easeOutCubic(seg(t, 0.2 + m * 0.12, 1.85 + m * 0.1));
        const N = 44;
        const total = Math.max(3, Math.round(N * growU));
        const centerPts: Pt[] = [];
        for (let k = 0; k <= total; k++) {
          const u = k / N;
          const a = armPhase(m, u) + coilU * (1 - u) * 2.2;
          const rPx = (0.14 + u * 1.12) * galR * shrink;
          const weave = (1 - growU) * 12 * Math.sin(u * 9 - t * 5);
          centerPts.push(projectLocal(Math.cos(a) * rPx + Math.cos(a + 1.5) * weave, Math.sin(a) * rPx + Math.sin(a + 1.5) * weave, spin));
        }
        sa(arm.band, {
          d: ribbonPath(centerPts, (u) => {
            const globalU = clamp01(u * growU);
            const knots = 0.8 + 0.24 * Math.sin(globalU * 27 + m * 2.1) + 0.1 * Math.sin(globalU * 53);
            return (galR * 0.22 * Math.pow(Math.sin(Math.PI * Math.pow(globalU, 0.72)), 0.85) * (1 - globalU * 0.3) + 1.2) * knots;
          }, true),
          opacity: n1(armVis * smoothstep(0, 0.22, growU)),
        });
        for (let f = 0; f < 2; f++) {
          const offA = (f === 0 ? -1 : 1) * 0.055;
          const fPts: Pt[] = [];
          for (let k = 0; k <= total; k++) {
            const u = k / N;
            const a = armPhase(m, u) + offA + coilU * (1 - u) * 2.2;
            const rPx = (0.14 + u * 1.12) * galR * shrink;
            fPts.push(projectLocal(Math.cos(a) * rPx, Math.sin(a) * rPx, spin));
          }
          sa(arm.fil[f], { d: catmullPath(fPts, false, true), opacity: n1((isLight ? 0.48 : 0.7) * armVis) });
        }
      }

      for (let i = 0; i < hairFil.length; i++) {
        const armIdx = i % 3;
        const phOff = (Math.floor(i / 3) - 1.5) * 0.14 + (i % 2 === 0 ? 0.36 : -0.36);
        const grow = easeOutCubic(seg(t, 0.45 + (i % 4) * 0.08, 1.9 + (i % 4) * 0.06));
        const uStart = 0.18 + (i % 3) * 0.07;
        const uEnd = uStart + 0.36 * grow;
        const steps = 12;
        const pts: Pt[] = [];
        for (let k = 0; k <= steps; k++) {
          const u = lerp(uStart, Math.max(uStart + 0.02, uEnd), k / steps);
          const a = armPhase(armIdx, u) + phOff + coilU * (1 - u) * 2.2;
          const rPx = (0.14 + u * 1.12) * galR * shrink * 0.92;
          pts.push(projectLocal(Math.cos(a) * rPx, Math.sin(a) * rPx, spin));
        }
        sa(hairFil[i], { d: catmullPath(pts, false, true), opacity: n1(0.42 * smoothstep(0.3, 1.2, grow) * (1 - smoothstep(6.35, 6.85, t))) });
      }

      const coreIn = easeOutBack(seg(t, 0.1, 1.05), 1.3);
      const coreShrink = lerp(1, 0.62, easeInOutCubic(seg(t, 6.5, 7.08)));
      const coreVis = 1 - smoothstep(6.88, 7.12, t);
      sa(coreG, { transform: `scale(${n1(Math.max(0.0001, coreIn * (1 + 0.04 * Math.sin(t * 3.5)) * coreShrink))})`, opacity: n1(coreVis) });

      for (const gm of gems) {
        let lx: number, ly: number;
        const aOrb = gm.a0 + t * 0.16;
        if (gm.onArm) {
          const m = Math.floor(gm.uArm * 3) % 3;
          const u = gm.uArm;
          const a = armPhase(m, u) + coilU * (1 - u) * 2.2 + t * 0.06;
          const rPx = (0.14 + u * 1.12) * galR * shrink;
          lx = Math.cos(a) * rPx; ly = Math.sin(a) * rPx;
        } else {
          const rPx = gm.rr * galR * lerp(lerp(0.25, 1, easeOutCubic(seg(t, 0.3, 1.6))), 0.06, coilU);
          lx = Math.cos(aOrb) * rPx; ly = Math.sin(aOrb) * rPx;
        }
        const [px, py] = projectLocal(lx, ly, spin);
        const sc = smoothstep(0.35 + gm.rr * 0.6, 1.2 + gm.rr * 0.6, t) * (1 - smoothstep(6.4, 6.9, t));
        sa(gm.node, { transform: `translate(${n1(px)} ${n1(py)}) rotate(${n1(t * 30)}) scale(${n1(Math.max(0.001, sc))})` });
      }

      for (let i = 0; i < ripples.length; i++) {
        const ru = seg(t, 0.15 + i * 0.24, 1.45 + i * 0.24);
        const rx = lerp(galR * 0.2, galR * 1.5, easeOutCubic(ru));
        const rOp = smoothstep(0, 0.22, ru) * (1 - smoothstep(0.48, 1, ru)) * 0.8;
        sa(ripples[i], { rx: n1(rx), ry: n1(rx * flat), transform: `rotate(${n1((tilt * 180) / Math.PI)})`, opacity: n1(rOp) });
      }

      // Lower crescent moon & orbital wreath (soft entrance & exit)
      const lIn = easeOutCubic(seg(t, 0.35, 1.45));
      const lOut = smoothstep(5.4, 6.45, t);
      sa(lowerG, { opacity: n1(smoothstep(0.2, 0.85, t) * (1 - smoothstep(5.85, 6.6, t))) });
      for (let i = 0; i < lowRibBands.length; i++) {
        const pts: Pt[] = [];
        for (let k = 0; k <= 18; k++) {
          const u = k / 18;
          pts.push([lerp(-60, vw + 60, u), vm.ly(672 + i * 44) + Math.sin(u * Math.PI * 2 + t * 1.3 + i * 1.5) * 24 * vm.lowScale]);
        }
        sa(lowRibBands[i], { d: ribbonPath(pts, (u) => (26 - i * 6) * Math.sin(Math.PI * (0.05 + 0.9 * u)), true), opacity: n1(smoothstep(0.35, 1.3, t)) });
        if (i === 0) sa(lowGoldLine, { d: catmullPath(pts.map((p) => [p[0], p[1] + 5] as Pt), false, true) });
      }
      const lScale = Math.max(0.001, lIn * (1 - lOut * 0.85));
      sa(cresMoonG, { transform: `translate(${n1(vw * 0.5 + (1 - lIn) * -70)} ${n1(vm.ly(666) + Math.sin(t * 1.4) * 6 - lOut * 24)}) rotate(${n1(-18 + Math.sin(t * 0.8) * 5)}) scale(${n1(lScale)})` });
      sa(orbitRingsG, { transform: `translate(${n1(vw * 0.5)} ${n1(vm.ly(666) - lOut * 24)}) scale(${n1(lScale)}) rotate(${n1(Math.sin(t * 0.6) * 6)})` });
      for (const s of orbitSat) {
        const a = s.a0 + t * 0.45;
        sa(s.node, { transform: `translate(${n1(vw * 0.5 + Math.cos(a) * s.rx * lScale)} ${n1(vm.ly(666) - lOut * 24 + Math.sin(a) * s.ry * lScale * vm.lowScale)}) rotate(${n1(t * 24)}) scale(${n1(lScale)})` });
      }

      // Peacock comets with refined multi-layer striated tails
      for (const c of comets) {
        const uRaw = (t - c.t0) / c.dur;
        if (uRaw <= -0.04 || uRaw >= 1.05) {
          hideRig(c.rig);
          continue;
        }
        const posAt = (uu: number): Pt => bez2(c.p0, c.p1, c.p2, uu);
        const pNow = posAt(uRaw);
        const pAhead = posAt(uRaw + 0.02);
        const headAng = (Math.atan2(pAhead[1] - pNow[1], pAhead[0] - pNow[0]) * 180) / Math.PI;
        const baseSpan = Math.min(0.38, Math.max(0.07, uRaw + 0.18));
        const spanU = baseSpan * (1 - 0.6 * smoothstep(0.74, 1.05, uRaw));
        const spine: Pt[] = [];
        for (let k = 0; k <= 22; k++) {
          const uk = uRaw - (k / 22) * spanU;
          const p = posAt(uk);
          const uT = k / 22;
          const wig = Math.sin(uT * 7.5 - t * 8 + c.ph) * 3 * uT;
          spine.push([p[0], p[1] + wig]);
        }
        const alpha = smoothstep(-0.03, 0.12, uRaw) * (1 - smoothstep(0.88, 1.03, uRaw));
        renderCometTail(c.rig, spine, headAng, alpha, t, 0.92);
      }

      // Grand finale comet: pearl -> stardust comet rising cleanly off top of screen (tail follows head off-screen)
      const megaAppear = smoothstep(6.88, 7.12, t);
      if (megaAppear <= 0.001) {
        hideRig(megaRig);
      } else {
        const mU = seg(t, 6.96, 8.38);
        const uHead = Math.pow(mU, 0.8) * 1.42;
        const growTail = smoothstep(0, 0.24, mU);
        const spanU = (0.04 + 0.53 * growTail) * (1 - 0.2 * smoothstep(0.72, 1, mU));
        const spine: Pt[] = [];
        for (let k = 0; k <= 24; k++) {
          const u = uHead - (k / 24) * spanU;
          const p = megaPath(u);
          spine.push([p[0], p[1] + Math.sin((k / 24) * 8 - t * 6) * 2.5 * (k / 24)]);
        }
        const pN = megaPath(uHead), pA = megaPath(uHead + 0.015);
        const headAng = (Math.atan2(pA[1] - pN[1], pA[0] - pN[0]) * 180) / Math.PI;
        const flare = 1 + 0.3 * Math.exp(-Math.pow((mU - 0.1) / 0.08, 2));
        renderCometTail(megaRig, spine, headAng, megaAppear * (1 - smoothstep(0.97, 1, mU)), t, 1.48 * (0.45 + 0.55 * growTail), flare);
      }
      void T;
    },
  };
};
