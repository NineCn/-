import {
  Pt, MuchaSceneBuilder, MuchaTone, makeTone,
  el, g, path, clamp01, lerp, smoothstep, easeOutCubic, easeInCubic, easeInOutCubic, easeOutBack,
  seg, n1, polar, catmullPath, ribbonPath, bez2, bez3, waveCurvePts, arcWedge, petalShape,
  fourStarPath, spiralPts, addLinearGrad, addRadialGrad, addGlow, addBeadRing, setStrokeDraw, prepDraw,
  sa, mixHex, buildFlameRayRing, braidRing, muchaCloudBand, haloMandala, posterFrame, muchaScallopShell, getViewportMaps, addAdaptiveBgGrad, haloJewelCenter,
  goldRayHalo, goldTickRing,
} from './muchaArtLib';

interface PetalNode { outer: SVGGElement; deg: number; seed: number }

function buildMuchaFlower(
  parent: Element,
  tone: MuchaTone,
  opts: { outerLen: number; outerWid: number; outerFill: string; innerFill: string; petals?: number; innerPetals?: number; centerR: number; centerFill: string; stamens?: number },
): { root: SVGGElement; petals: PetalNode[]; centerG: SVGGElement } {
  const root = g(parent);
  const petals: PetalNode[] = [];
  const nOut = opts.petals ?? 5;
  const nIn = opts.innerPetals ?? 0;
  for (let i = 0; i < nOut; i++) {
    const deg = (i / nOut) * 360;
    const outer = g(root);
    path(petalShape(opts.outerLen, opts.outerWid), { fill: opts.outerFill, stroke: tone.ink, 'stroke-width': 1.3, 'stroke-linejoin': 'round' }, outer);
    let vd = '';
    for (const vx of [-0.32, 0, 0.32]) {
      vd += `M0 ${n1(-opts.outerLen * 0.14)}Q${n1(opts.outerWid * vx * 0.8)} ${n1(-opts.outerLen * 0.5)} ${n1(vx * opts.outerWid * 0.35)} ${n1(-opts.outerLen * 0.86)} `;
    }
    path(vd, { fill: 'none', stroke: tone.goldHi, 'stroke-width': 0.75, opacity: 0.8 }, outer);
    petals.push({ outer, deg, seed: i * 1.37 });
  }
  for (let i = 0; i < nIn; i++) {
    const deg = (i / nIn) * 360 + 180 / nIn;
    const outer = g(root);
    path(petalShape(opts.outerLen * 0.72, opts.outerWid * 0.86), { fill: opts.innerFill, stroke: tone.ink, 'stroke-width': 1.1 }, outer);
    petals.push({ outer, deg, seed: i * 2.1 + 5 });
  }
  const centerG = g(root);
  el('circle', { cx: 0, cy: 0, r: opts.centerR + 2.5, fill: tone.goldHi, stroke: tone.ink, 'stroke-width': 1 }, centerG);
  el('circle', { cx: 0, cy: 0, r: opts.centerR, fill: opts.centerFill, stroke: tone.ink, 'stroke-width': 1 }, centerG);
  const st = opts.stamens ?? 20;
  let sd = '';
  for (let i = 0; i < st; i++) {
    const a = (i / st) * Math.PI * 2;
    const [x1, y1] = polar(0, 0, opts.centerR * 0.85, a);
    const [x2, y2] = polar(0, 0, opts.centerR * 1.75, a);
    sd += `M${n1(x1)} ${n1(y1)}L${n1(x2)} ${n1(y2)}`;
  }
  path(sd, { fill: 'none', stroke: tone.goldDeep, 'stroke-width': 0.9 }, centerG);
  // Ring of golden stamen tips via one round-cap dashed circle (replaces 20 circle nodes!)
  const rTip = opts.centerR * 1.72;
  const dashStep = (2 * Math.PI * rTip) / st;
  el('circle', {
    cx: 0, cy: 0, r: n1(rTip), fill: 'none', stroke: tone.goldHi, 'stroke-width': 2.3, 'stroke-linecap': 'round',
    'stroke-dasharray': `0.01 ${dashStep.toFixed(2)}`,
  }, centerG);
  el('circle', { cx: 0, cy: 0, r: opts.centerR * 0.55, fill: tone.inkSoft, opacity: 0.55 }, centerG);
  return { root, petals, centerG };
}

function addLeaf(parent: Element, deg: number, len: number, wid: number, fill: string, tone: MuchaTone): SVGGElement {
  const lg = g(parent, { transform: `rotate(${n1(deg)})` });
  const inner = g(lg);
  path(petalShape(len, wid), { fill, stroke: tone.ink, 'stroke-width': 1.1 }, inner);
  path(`M 0 0 Q ${n1(wid * 0.12)} ${n1(-len * 0.5)} 0 ${n1(-len * 0.94)}`, { fill: 'none', stroke: tone.goldHi, 'stroke-width': 0.85, opacity: 0.85 }, inner);
  // wrapper has no positioning; inner holds rotation angle
  (lg as unknown as { _inner: SVGGElement })._inner = inner;
  return lg;
}

// ================= Scene 2: Zodiac Astrolabe & Ringed Planet =================
export const buildZodiacMucha: MuchaSceneBuilder = (ctx) => {
  const { defs, root, vw, vh, isLight } = ctx;
  const tone = makeTone(isLight);
  const vm = getViewportMaps(ctx);
  const cx = vw * 0.5;
  const skyScale = vm.skyScale;
  const cy = Math.max(64, vm.logoTop - 12 - 132 * skyScale);
  const T = 8.2;

  const bgMode = ctx.themeMode || (isLight ? 'light' : 'dark');
  const bgFill = bgMode === 'light'
    ? addAdaptiveBgGrad(defs, 'ms2-bg', '#DCE4F7', '#EDE6F6', '#E3E7F6', '#F8EFDC', vm.logoTop, vh)
    : bgMode === 'phantom'
      ? addAdaptiveBgGrad(defs, 'ms2-bg', '#0D1638', '#1A2454', '#0B1834', '#111C3D', vm.logoTop, vh)
      : addAdaptiveBgGrad(defs, 'ms2-bg', '#101C42', '#1E2D63', '#101C40', '#172449', vm.logoTop, vh);
  const bg = el('rect', { class: 'mucha-bg-wash', 'data-peak': '0.95', x: 0, y: 0, width: vw, height: vh, fill: bgFill, opacity: 0 }, root);

  const starField: Array<{ node: SVGElement; x: number; y: number; s: number; ph: number }> = [];
  for (let i = 0; i < 26; i++) {
    const x = 16 + ((i * 137.5) % (vw - 32));
    const y = i % 2 === 0 ? vm.skyY(24 + ((i * 53) % 224)) : vm.ly(510 + ((i * 79) % 310));
    const s = 3.5 + (i % 4) * 1.5;
    const node = path(fourStarPath(s * 1.6, s * 0.42), { fill: i % 3 === 0 ? tone.goldHi : tone.gold, stroke: tone.goldDeep, 'stroke-width': 0.4 }, root);
    starField.push({ node, x, y, s, ph: i * 0.7 });
  }

  // All astro children live in LOCAL (0,0) coordinates around medallion center
  const astroRoot = g(root, { transform: `translate(${n1(cx)} ${n1(cy)})` });
  const innerDiscG = g(astroRoot);
  const lapisGrad = addRadialGrad(defs, 'ms2-lapis', [[0, '#2F539E'], [0.6, '#1B316D'], [1, '#101D48']], 0.5, 0.42, 0.6);
  el('circle', { cx: 0, cy: 0, r: 86, fill: lapisGrad, stroke: tone.goldDeep, 'stroke-width': 2.4 }, innerDiscG);
  const innerScroll = g(innerDiscG);
  for (let s = 0; s < 3; s++) {
    const sp = spiralPts(0, 0, 6, 74, 1.35, (s * Math.PI * 2) / 3, 40);
    path(catmullPath(sp), { fill: 'none', stroke: tone.goldHi, 'stroke-width': 0.85, opacity: 0.5 }, innerScroll);
  }
  goldTickRing(innerDiscG, 0, 0, 78.5, 84.2, 72, tone, 0.65);
  for (let i = 0; i < 12; i++) {
    const a = (i / 12) * Math.PI * 2 + 0.2;
    const [sx, sy] = polar(0, 0, 52 + (i % 3) * 9, a);
    path(fourStarPath(4.5, 1.1), { fill: tone.goldHi, transform: `translate(${n1(sx)} ${n1(sy)})` }, innerScroll);
  }

  const sectors: Array<{ outer: SVGGElement; targetDeg: number; k: number }> = [];
  const secCols = ['#4FB3A6', '#EE8570', '#6E93D6', '#E9B95B', '#A47EC7', '#7EC690'];
  for (let k = 0; k < 12; k++) {
    const outer = g(astroRoot);
    const half = Math.PI / 12 - 0.018;
    const fill = secCols[k % secCols.length];
    path(arcWedge(0, 0, 87, 107, -Math.PI / 2 - half, -Math.PI / 2 + half), { fill, stroke: tone.goldDeep, 'stroke-width': 1.1 }, outer);
    path(arcWedge(0, 0, 91, 103, -Math.PI / 2 - half * 0.86, -Math.PI / 2 + half * 0.86), { fill: 'none', stroke: tone.cream, 'stroke-width': 0.8, opacity: 0.8 }, outer);
    el('circle', { cx: 0, cy: -97, r: 8, fill: tone.cream, opacity: 0.24 }, outer);
    const gy = -97;
    if (k % 4 === 0) {
      path(`M -4 ${gy + 2} A 5 5 0 1 1 2 ${gy - 5} A 4 4 0 0 0 -4 ${gy + 2} Z`, { fill: tone.cream }, outer);
    } else if (k % 4 === 1) {
      path(fourStarPath(5.5, 1.4), { fill: tone.cream, transform: `translate(0 ${gy})` }, outer);
    } else if (k % 4 === 2) {
      path(`M -5 ${gy + 3} L 0 ${gy - 4} L 5 ${gy + 3} M -6 ${gy - 2} L 6 ${gy - 2}`, { fill: 'none', stroke: tone.cream, 'stroke-width': 1.2, 'stroke-linecap': 'round' }, outer);
    } else {
      path(`M -5 ${gy + 3} Q -2 ${gy - 5} 0 ${gy} Q 2 ${gy - 5} 5 ${gy + 3} M 0 ${gy} L 0 ${gy + 4}`, { fill: 'none', stroke: tone.cream, 'stroke-width': 1.2, 'stroke-linecap': 'round' }, outer);
    }
    sectors.push({ outer, targetDeg: (k * 360) / 12, k });
  }

  const ringOuter = el('circle', { cx: 0, cy: 0, r: 110, fill: 'none', stroke: tone.gold, 'stroke-width': 2.4 }, astroRoot);
  const ringInner = el('circle', { cx: 0, cy: 0, r: 86.5, fill: 'none', stroke: tone.goldHi, 'stroke-width': 1.6 }, astroRoot);
  prepDraw(ringOuter); prepDraw(ringInner);
  const beadsWrap = g(astroRoot);
  addBeadRing(beadsWrap, 0, 0, 114, 60, 1.75, tone.cream, tone.goldDeep);
  const braidWrap = g(astroRoot);
  braidRing(braidWrap, 0, 0, 82, tone, 3.2);

  const finials = g(astroRoot);
  for (let k = 0; k < 4; k++) {
    const fg = g(finials, { transform: `rotate(${k * 90})` });
    path('M 0 -118 L 5 -126 L 0 -136 L -5 -126 Z', { fill: tone.goldHi, stroke: tone.goldDeep, 'stroke-width': 1 }, fg);
  }
  for (let k = 0; k < 8; k++) {
    const [jx, jy] = polar(0, 0, 119.5, ((22.5 + k * 45) * Math.PI) / 180);
    el('circle', { cx: n1(jx), cy: n1(jy), r: 4.1, fill: k % 2 === 0 ? '#D9534F' : '#3FAE9E', stroke: tone.goldDeep, 'stroke-width': 1.1 }, finials);
    el('circle', { cx: n1(jx - 1.1), cy: n1(jy - 1.2), r: 1.3, fill: tone.cream, opacity: 0.85 }, finials);
  }

  // Ringed planet: back rings, body, front rings (all local around (0,0))
  const planetPos = g(astroRoot);
  const planetSpin = g(planetPos);
  const ringBack = g(planetSpin);
  const drawRingArc = (par: Element, rx: number, a0: number, a1: number, stroke: string, w: number, dash?: string) => {
    const p0 = [Math.cos(a0) * rx, Math.sin(a0) * rx];
    const p1 = [Math.cos(a1) * rx, Math.sin(a1) * rx];
    const large = a1 - a0 > Math.PI ? 1 : 0;
    return path(`M ${n1(p0[0])} ${n1(p0[1])} A ${n1(rx)} ${n1(rx)} 0 ${large} 1 ${n1(p1[0])} ${n1(p1[1])}`, {
      fill: 'none', stroke, 'stroke-width': w, 'stroke-dasharray': dash, 'stroke-linecap': 'butt',
    }, par);
  };
  drawRingArc(ringBack, 86, Math.PI, Math.PI * 2, tone.goldDeep, 7);
  drawRingArc(ringBack, 86, Math.PI, Math.PI * 2, tone.goldHi, 5);
  drawRingArc(ringBack, 73, Math.PI, Math.PI * 2, '#3FA396', 4, '5 3');
  drawRingArc(ringBack, 97, Math.PI, Math.PI * 2, tone.gold, 1.4);

  const pGrad = addRadialGrad(defs, 'ms2-planet', [[0, '#F2FBFF'], [0.35, '#9ADCF7'], [0.72, '#3E8FD4'], [1, '#264D96']], 0.36, 0.32, 0.7);
  el('circle', { cx: 0, cy: 0, r: 44, fill: pGrad, stroke: tone.ink, 'stroke-width': 1.6 }, planetSpin);
  path('M -40 -12 Q 0 2 40 -12', { fill: 'none', stroke: '#E8F7FF', 'stroke-width': 3, opacity: 0.5 }, planetSpin);
  path('M -38 14 Q 0 28 38 14', { fill: 'none', stroke: tone.goldHi, 'stroke-width': 2, opacity: 0.5 }, planetSpin);

  const ringFrontWrap = g(planetSpin);
  const ringFront = g(ringFrontWrap);
  drawRingArc(ringFront, 86, 0, Math.PI, tone.goldDeep, 7);
  drawRingArc(ringFront, 86, 0, Math.PI, tone.goldHi, 5);
  drawRingArc(ringFront, 73, 0, Math.PI, '#3FA396', 4, '5 3');
  drawRingArc(ringFront, 97, 0, Math.PI, tone.gold, 1.4);
  // ringBack also wraps into tilt group so both share scaleY
  // (we put ringBack & planet & ringFrontWrap inside planetTilt)

  const orbitG = g(astroRoot);
  const orbiters: Array<{ node: SVGGElement; r: number; a0: number; sp: number }> = [];
  for (let i = 0; i < 3; i++) {
    const og = g(orbitG);
    path('M 4 -6 A 6.5 6.5 0 1 0 4 6 A 5 5 0 1 1 4 -6 Z', { fill: tone.goldHi, stroke: tone.goldDeep, 'stroke-width': 0.7 }, og);
    orbiters.push({ node: og, r: 64 + i * 6, a0: i * 2.1, sp: 0.35 + i * 0.12 });
  }

  // Lower celestial river: flowing wide starlight ribbons + large crescent medallion + pearls
  const riverG = g(root);
  const riverRibBands: Array<{ node: SVGElement; off: number; w: number }> = [];
  const rbFill1 = addLinearGrad(defs, 'ms2-rb1', [[0, '#C9B8F8', 0.08], [0.5, '#F2D49E', 0.48], [1, '#C9B8F8', 0.08]], 0, 0, 1, 0);
  for (let r = 0; r < 2; r++) {
    riverRibBands.push({ node: path('', { fill: rbFill1, stroke: tone.gold, 'stroke-width': 0.9 }, riverG), off: r * 38, w: 28 - r * 8 });
  }
  const riverGoldLine = path('', { fill: 'none', stroke: tone.goldHi, 'stroke-width': 1.05, 'stroke-linecap': 'round', opacity: 0.85 }, riverG);
  const moonCresG = g(riverG);
  const cresGrad = addLinearGrad(defs, 'ms2-cres', [[0, tone.goldHi], [1, tone.gold]], 0, 0, 1, 1);
  path('M 26 -40 A 50 50 0 1 0 26 40 A 38 38 0 1 1 26 -40 Z', { fill: cresGrad, stroke: tone.goldDeep, 'stroke-width': 1.5 }, moonCresG);
  path(fourStarPath(11, 3), { fill: tone.goldHi, stroke: tone.goldDeep, 'stroke-width': 0.8, transform: 'translate(28 0)' }, moonCresG);

  const riverPearls: Array<{ node: SVGGElement; bx: number; by: number; ph: number }> = [];
  const pearlSpecs = [
    { bx: vw * 0.14, by: 648, r: 15, col: '#E9806E' },
    { bx: vw * 0.3, by: 738, r: 12, col: '#48A89B' },
    { bx: vw * 0.86, by: 642, r: 17, col: '#5B82D6' },
    { bx: vw * 0.74, by: 748, r: 13, col: '#B27CC8' },
  ];
  for (let i = 0; i < pearlSpecs.length; i++) {
    const ps = pearlSpecs[i];
    const pg = g(riverG);
    const pgFill = addRadialGrad(defs, `ms2-pp${i}`, [[0, '#FFF8E6'], [0.45, ps.col], [1, '#2B2952']], 0.35, 0.3, 0.75);
    el('circle', { cx: 0, cy: 0, r: ps.r, fill: pgFill, stroke: tone.ink, 'stroke-width': 1.3 }, pg);
    el('ellipse', { cx: 0, cy: 0, rx: ps.r * 1.65, ry: ps.r * 0.42, fill: 'none', stroke: tone.goldHi, 'stroke-width': 1.5, transform: `rotate(${i % 2 ? 24 : -20})` }, pg);
    addBeadRing(pg, 0, 0, ps.r + 5, 16, 0.95, tone.cream, tone.goldDeep);
    riverPearls.push({ node: pg, bx: ps.bx * (vw / 412), by: vm.ly(ps.by), ph: i * 1.2 });
  }

  // Draped Mucha jewelry garland below input box (catenary chain + pearl-star pendants)
  const garlandG = g(root);
  const gPts: Pt[] = [];
  for (let k = 0; k <= 24; k++) {
    const u = k / 24;
    gPts.push([lerp(vw * 0.1, vw * 0.9, u), vm.ly(502 + Math.sin(u * Math.PI) * 48 + Math.sin(u * Math.PI * 3) * 4)]);
  }
  const garlandLine = path(catmullPath(gPts), { fill: 'none', stroke: tone.gold, 'stroke-width': 1.4 }, garlandG);
  prepDraw(garlandLine);
  const garlandDrops: Array<{ node: SVGGElement; x: number; y: number; ph: number }> = [];
  for (let i = 0; i < 7; i++) {
    const u = (i + 0.5) / 7;
    const [gx, gy] = [lerp(vw * 0.1, vw * 0.9, u), vm.ly(502 + Math.sin(u * Math.PI) * 48 + Math.sin(u * Math.PI * 3) * 4)];
    const dg = g(garlandG);
    path('M 0 0 L 0 12', { stroke: tone.goldDeep, 'stroke-width': 0.9 }, dg);
    el('circle', { cx: 0, cy: 14, r: 2.6, fill: tone.cream, stroke: tone.goldDeep, 'stroke-width': 0.7 }, dg);
    path(fourStarPath(i % 2 === 0 ? 8 : 6, 2.2), { fill: tone.goldHi, stroke: tone.goldDeep, 'stroke-width': 0.8, transform: 'translate(0 23)' }, dg);
    garlandDrops.push({ node: dg, x: gx, y: gy, ph: i * 0.8 });
  }

  // Shooting star finale
  const shootG = g(root);
  const shootTail = path('', { fill: addLinearGrad(defs, 'ms2-sht', [[0, '#FFF6C8', 0.95], [1, '#F0B45A', 0.15]], 1, 0, 0, 0), stroke: tone.gold, 'stroke-width': 0.8 }, shootG);
  const shootHead = path(fourStarPath(14, 3.8), { fill: '#FFFBE6', stroke: tone.gold, 'stroke-width': 1.2 }, shootG);
  const shootStars = path('', { fill: tone.goldHi }, shootG);
  const burstLines: SVGElement[] = [];
  for (let i = 0; i < 24; i++) {
    burstLines.push(path('', { fill: 'none', stroke: i % 2 ? tone.goldHi : tone.gold, 'stroke-width': 1.5, 'stroke-linecap': 'round' }, shootG));
  }

  const pearlCore = g(root);
  const pcGlow = addRadialGrad(defs, 'ms2-pcglow', [[0, '#FFFDF2', 0.95], [0.35, '#FFE29A', 0.6], [1, '#FFD06A', 0]], 0.5, 0.5, 0.5);
  el('circle', { cx: 0, cy: 0, r: 42, fill: pcGlow }, pearlCore);
  el('circle', { cx: 0, cy: 0, r: 9, fill: '#FFF4C8', stroke: tone.gold, 'stroke-width': 1.4 }, pearlCore);
  path(fourStarPath(18, 4), { fill: tone.goldHi, opacity: 0.9 }, pearlCore);

  return {
    update(t: number) {
      sa(bg, { opacity: n1(smoothstep(0, 0.6, t) * 0.95) });

      for (const s of starField) {
        const tw = 0.55 + 0.45 * Math.sin(t * 3 + s.ph);
        const sc = (0.3 + 0.7 * tw) * smoothstep(0.2, 1.2, t) * (1 - smoothstep(6.2, 7.5, t));
        sa(s.node, {
          transform: `translate(${n1(s.x)} ${n1(s.y)}) rotate(${n1(t * 12 + s.ph * 40)}) scale(${n1(Math.max(0.001, sc))})`,
          opacity: n1((0.4 + 0.6 * tw) * (1 - smoothstep(6.4, 7.5, t))),
        });
      }

      // Astrolabe condenses symmetrically into a luminous star pearl (all 12 sectors fold radially toward hub)
      const aScale = lerp(1, 0.62, easeInOutCubic(seg(t, 5.85, 6.75)));
      const aRot = t * 1.6 - easeInOutCubic(seg(t, 5.6, 6.9)) * 85;
      sa(astroRoot, { transform: `translate(${n1(cx)} ${n1(cy)}) rotate(${n1(aRot)}) scale(${n1(aScale * skyScale)})` });

      const foldExit = easeInOutCubic(seg(t, 5.45, 6.45));
      for (const s of sectors) {
        const fanP = easeOutCubic(seg(t, s.k * 0.04, 0.95 + s.k * 0.04));
        const exitDeg = s.targetDeg;
        const fold = easeInOutCubic(seg(t, 5.42 + (s.k % 3) * 0.08, 6.42 + (s.k % 3) * 0.08));
        const scIn = lerp(0.3, 1, easeOutBack(seg(t, s.k * 0.04, 0.8 + s.k * 0.04), 1.1));
        const pullY = fold * 88;
        const syW = lerp(1, 0.32, fold);
        sa(s.outer, {
          transform: `rotate(${n1(exitDeg)}) translate(0 ${n1(pullY)}) scale(${n1(scIn * lerp(1, 0.5, fold))} ${n1(scIn * syW)})`,
          opacity: n1(smoothstep(0, 0.4, fanP) * (1 - smoothstep(0.45, 1, fold))),
        });
      }

      setStrokeDraw(ringOuter, easeInOutCubic(seg(t, 0.35, 1.42)));
      setStrokeDraw(ringInner, easeInOutCubic(seg(t, 0.45, 1.52)));
      sa(ringOuter, { opacity: n1(1 - smoothstep(5.55, 6.4, t)) });
      sa(ringInner, { opacity: n1(1 - smoothstep(5.55, 6.4, t)) });
      sa(beadsWrap, { transform: `scale(${n1(lerp(0.4, 1, easeOutBack(seg(t, 0.4, 1.3))) * (1 - foldExit * 0.35))}) rotate(${n1(-t * 4)})`, opacity: n1(1 - smoothstep(5.45, 6.25, t)) });
      sa(braidWrap, { transform: `rotate(${n1(t * 8)})`, opacity: n1(1 - smoothstep(5.5, 6.3, t)) });
      const discScale = easeOutBack(seg(t, 0.4, 1.3), 1.25) * lerp(1, 0.32, easeInOutCubic(seg(t, 5.8, 6.7)));
      sa(innerDiscG, { transform: `scale(${n1(Math.max(0.001, discScale))})`, opacity: n1(smoothstep(0.15, 0.5, t) * (1 - smoothstep(5.85, 6.6, t))) });
      sa(innerScroll, { transform: `rotate(${n1(t * 10)})` });
      sa(finials, { transform: `scale(${n1(lerp(0.3, 1, easeOutBack(seg(t, 0.6, 1.5))))})`, opacity: n1(1 - smoothstep(5.35, 6.15, t)) });

      // Star pearl appears at hub as medallion dissolves, then flashes into shooting star
      const pearlOp = smoothstep(6.05, 6.5, t) * (1 - smoothstep(6.62, 6.98, t));
      const pearlSc = lerp(0.5, 1.2, easeOutCubic(seg(t, 6.05, 6.6))) * lerp(1, 0.35, easeInCubic(seg(t, 6.6, 6.95)));
      sa(pearlCore, { transform: `translate(${n1(cx)} ${n1(cy)}) rotate(${n1(t * 40)}) scale(${n1(Math.max(0.001, pearlSc))})`, opacity: n1(pearlOp) });

      // Ringed planet spirals gently inward into medallion
      const pIn = easeOutBack(seg(t, 0.55, 1.65), 1.35);
      const pOut = easeInOutCubic(seg(t, 5.15, 6.05));
      const pScale = Math.max(0.0001, pIn * (1 - pOut));
      const pRot = (1 - easeOutCubic(seg(t, 0.55, 1.65))) * -300 - pOut * 160 + t * 4;
      sa(planetPos, { transform: `scale(${n1(pScale)}) rotate(${n1(pRot)})` });
      const sy = lerp(1.0, 0.34, easeInOutCubic(seg(t, 0.7, 1.8))) + pOut * 0.66;
      sa(ringFrontWrap, { transform: `rotate(-18) scale(1 ${n1(sy)})` });
      sa(ringBack, { transform: `rotate(-18) scale(1 ${n1(sy)})` });

      sa(orbitG, { opacity: n1(1 - smoothstep(5.15, 5.75, t)) });
      for (const o of orbiters) {
        const a = o.a0 + t * o.sp;
        const [ox, oy] = polar(0, 0, o.r, a);
        sa(o.node, { transform: `translate(${n1(ox)} ${n1(oy)}) rotate(${n1((a * 180) / Math.PI + 90)}) scale(${n1(lerp(0.2, 1, pIn))})` });
      }

      // Lower celestial river (warm gold-lavender silk streams)
      sa(riverG, { opacity: n1(smoothstep(0.25, 0.95, t) * (1 - smoothstep(5.6, 6.65, t))) });
      for (let ri = 0; ri < riverRibBands.length; ri++) {
        const rb = riverRibBands[ri];
        const pts: Pt[] = [];
        for (let k = 0; k <= 20; k++) {
          const u = k / 20;
          const x = lerp(-50, vw + 50, u);
          const y = vm.ly(675 + rb.off) + (Math.sin(u * Math.PI * 2 + t * 1.4) * 24 + Math.sin(u * Math.PI * 4 - t * 2) * 6) * vm.lowScale;
          pts.push([x, y]);
        }
        sa(rb.node, { d: ribbonPath(pts, (u) => rb.w * Math.sin(Math.PI * (0.05 + 0.9 * u)), true) });
        if (ri === 0) {
          const gPts = pts.map((p) => [p[0], p[1] - 5 * vm.lowScale] as Pt);
          sa(riverGoldLine, { d: catmullPath(gPts, false, true) });
        }
      }
      const rSlide = easeOutCubic(seg(t, 0.4, 1.6));
      const mSc = easeOutBack(seg(t, 0.55, 1.55), 1.25) * (1 - easeInOutCubic(seg(t, 5.35, 6.3)));
      sa(moonCresG, { transform: `translate(${n1(vw * 0.5 - 14 + (1 - rSlide) * -70)} ${n1(vm.ly(676) + Math.sin(t * 1.3) * 6)}) rotate(${n1(-14 + t * 3)}) scale(${n1(Math.max(0.001, mSc * skyScale))})` });
      for (const rp of riverPearls) {
        const dx = (1 - rSlide) * -110 + easeInOutCubic(seg(t, 5.4, 6.45)) * 220;
        const dy = Math.sin(t * 1.6 + rp.ph) * 8;
        const sc = easeOutBack(seg(t, 0.6 + rp.ph * 0.1, 1.5 + rp.ph * 0.1), 1.3) * lerp(1, 0.1, easeInOutCubic(seg(t, 5.4, 6.4)));
        sa(rp.node, { transform: `translate(${n1(rp.bx + dx)} ${n1(rp.by + dy)}) scale(${n1(Math.max(0.001, sc * Math.min(1.05, Math.max(0.8, skyScale))))})` });
      }

      // Garland entrance draw & smooth retract
      const gIn = easeInOutCubic(seg(t, 0.55, 1.5)), gOut = easeInOutCubic(seg(t, 5.3, 6.15));
      setStrokeDraw(garlandLine, gIn * (1 - gOut));
      for (let i = 0; i < garlandDrops.length; i++) {
        const gd = garlandDrops[i];
        const sc = easeOutBack(seg(t, 0.75 + i * 0.06, 1.45 + i * 0.06), 1.35) * (1 - easeInOutCubic(seg(t, 5.3 + i * 0.03, 6.15 + i * 0.025)));
        const swayG = Math.sin(t * 2 + gd.ph) * 7;
        sa(gd.node, { transform: `translate(${n1(gd.x)} ${n1(gd.y)}) rotate(${n1(swayG)}) scale(${n1(Math.max(0.001, sc))})` });
      }

      // Shooting star launches from pearl across clear upper sky above logo (never behind composer card)
      const p0: Pt = [cx - 8, cy + 6], p1: Pt = [cx + vw * 0.2, vm.skyY(48)], p2: Pt = [vw + 85, vm.skyY(34)];
      const uH = seg(t, 6.55, 7.34) * 1.12;
      if (t >= 6.55 && t <= 7.45) {
        const hp = bez2(p0, p1, p2, uH);
        const tailPts: Pt[] = [];
        for (let k = 0; k <= 20; k++) {
          const ub = uH - (k / 20) * 0.38 * smoothstep(6.55, 6.85, t);
          tailPts.push(bez2(p0, p1, p2, ub));
        }
        sa(shootTail, { d: ribbonPath(tailPts, (u) => 20 * Math.pow(1 - u, 0.92) + 0.2), opacity: n1(smoothstep(6.55, 6.68, t) * (1 - smoothstep(7.2, 7.42, t))) });
        sa(shootHead, { transform: `translate(${n1(hp[0])} ${n1(hp[1])}) rotate(${n1(t * 120)}) scale(${n1(1 - smoothstep(7.12, 7.38, t))})` });
        let stD = '';
        const tailSpan = 0.38 * smoothstep(6.55, 6.85, t);
        for (let s = 0; s < 11; s++) {
          const us = uH - ((s + 1) / 11) * tailSpan * (0.85 + 0.15 * (s % 3));
          if (us < 0 || us > 1.2) continue;
          const sp = bez2(p0, p1, p2, us);
          const spN = bez2(p0, p1, p2, us + 0.01);
          const dx = spN[0] - sp[0], dy = spN[1] - sp[1];
          const ln = Math.hypot(dx, dy) || 1;
          const lat = Math.sin(s * 3.7 + t * 5) * 11 * ((s + 1) / 11);
          const sx = sp[0] + (-dy / ln) * lat, sy = sp[1] + (dx / ln) * lat;
          const rr = Math.max(0.4, (3.4 - s * 0.2) * (0.72 + 0.28 * Math.sin(t * 11 + s * 2)));
          const kk = rr * 0.3;
          stD += `M${n1(sx)} ${n1(sy - rr)}L${n1(sx + kk)} ${n1(sy - kk)}L${n1(sx + rr)} ${n1(sy)}L${n1(sx + kk)} ${n1(sy + kk)}L${n1(sx)} ${n1(sy + rr)}L${n1(sx - kk)} ${n1(sy + kk)}L${n1(sx - rr)} ${n1(sy)}L${n1(sx - kk)} ${n1(sy - kk)}Z`;
        }
        sa(shootStars, { d: stD, opacity: n1(smoothstep(6.58, 6.85, t) * (1 - smoothstep(7.18, 7.4, t))) });
      } else {
        sa(shootTail, { opacity: '0' });
        sa(shootHead, { transform: 'scale(0.001)' });
        sa(shootStars, { d: '', opacity: '0' });
      }
      const bp = bez2(p0, p1, p2, 0.48);
      const bU = seg(t, 6.92, 7.88);
      const bOp = smoothstep(0, 0.2, bU) * (1 - smoothstep(0.55, 1, bU));
      for (let i = 0; i < burstLines.length; i++) {
        const a = (i / burstLines.length) * Math.PI * 2;
        const rIn = 6 + easeOutCubic(bU) * 52;
        const rOut = rIn + 28 * Math.sin(Math.PI * bU);
        sa(burstLines[i], {
          d: `M ${n1(bp[0] + Math.cos(a) * rIn)} ${n1(bp[1] + Math.sin(a) * rIn)} L ${n1(bp[0] + Math.cos(a) * rOut)} ${n1(bp[1] + Math.sin(a) * rOut)}`,
          opacity: n1(bOp),
        });
      }
      void T;
    },
  };
};

// ================= Scene 3: Aurora Drapery, Snow Peaks & Lilies =================
export const buildAuroraMucha: MuchaSceneBuilder = (ctx) => {
  const { defs, root, vw, vh, isLight } = ctx;
  const tone = makeTone(isLight);
  const vm = getViewportMaps(ctx);
  const groundY = vm.groundY;
  const T = 7.4;
  const mx = vw * 0.5, my = vm.skyY(138);

  const bgMode = ctx.themeMode || (isLight ? 'light' : 'dark');
  const bgFill = bgMode === 'light'
    ? addAdaptiveBgGrad(defs, 'ms3-bg', '#CFEDE4', '#DFF3EC', '#C6E4DD', '#F8F0DA', vm.logoTop, vh)
    : bgMode === 'phantom'
      ? addAdaptiveBgGrad(defs, 'ms3-bg', '#0A1E33', '#123E4C', '#0A1D33', '#102840', vm.logoTop, vh)
      : addAdaptiveBgGrad(defs, 'ms3-bg', '#0B223A', '#154654', '#0D253C', '#132E46', vm.logoTop, vh);
  const bg = el('rect', { class: 'mucha-bg-wash', 'data-peak': '0.95', x: 0, y: 0, width: vw, height: vh, fill: bgFill, opacity: 0 }, root);

  const wipeClip = el('clipPath', { id: 'ms3-wipe' }, defs);
  const wipeRect = el('rect', { x: -1200, y: -300, width: 1500, height: 1700, transform: `rotate(-18 ${mx} ${my})` }, wipeClip);
  const auroraWrap = g(root, { 'clip-path': 'url(#ms3-wipe)' });

  // Back aurora locks arching around moon halo (left -> high arch -> right)
  const aurorasBack: Array<{ band: SVGElement; strands: SVGElement[]; goldStrand: SVGElement; p0: Pt; p1: Pt; p2: Pt; p3: Pt; ph: number; w: number; amp: number }> = [];
  const auSpecs = [
    { cols: ['#22D6A6', '#47DDC9', '#9E8BF2'], p0: [-70, 250] as Pt, p1: [-80, -60] as Pt, p2: [vw + 60, -90] as Pt, p3: [vw + 70, 236] as Pt, w: 42, ph: 0.2, amp: 11 },
    { cols: ['#63EBB8', '#3CCAD8', '#E88FC2'], p0: [-60, 206] as Pt, p1: [20, -30] as Pt, p2: [vw - 40, -60] as Pt, p3: [vw + 60, 196] as Pt, w: 32, ph: 1.7, amp: 13 },
    { cols: ['#B2F4CF', '#45DAB8', '#858DF4'], p0: [-80, 282] as Pt, p1: [-40, 20] as Pt, p2: [vw + 40, -20] as Pt, p3: [vw + 80, 276] as Pt, w: 36, ph: 3.1, amp: 10 },
  ];
  for (let i = 0; i < auSpecs.length; i++) {
    const sp = auSpecs[i];
    const fill = addLinearGrad(defs, `ms3-auB${i}`, [[0, sp.cols[0], 0.88], [0.5, sp.cols[1], 0.8], [1, sp.cols[2], 0.85]], 0, 0, 1, 0.3);
    aurorasBack.push({
      band: path('', { fill, stroke: tone.goldHi, 'stroke-width': 1.2 }, auroraWrap),
      strands: [0, 1, 2].map(() => path('', { fill: 'none', stroke: tone.cream, 'stroke-width': 0.85, opacity: 0.6 }, auroraWrap)),
      goldStrand: path('', { fill: 'none', stroke: tone.goldHi, 'stroke-width': 1.1, 'stroke-linecap': 'round' }, auroraWrap),
      p0: [sp.p0[0] * (vw / 412), vm.skyY(sp.p0[1])], p1: [sp.p1[0] * (vw / 412), vm.skyY(sp.p1[1])], p2: [sp.p2[0] * (vw / 412), vm.skyY(sp.p2[1])], p3: [sp.p3[0] * (vw / 412), vm.skyY(sp.p3[1])], w: sp.w, ph: sp.ph, amp: sp.amp,
    });
  }

  const auroraWrapNoClipFlag = { v: false };
  // Stardust trail left behind by ascending aurora curtains (single merged path)
  const stardustPath = path('', { fill: tone.goldHi }, root);
  // Moon halo between back & front aurora layers
  const moonG = g(root);
  const moonGrad = addRadialGrad(defs, 'ms3-moon', [[0, '#FFFDF2'], [0.68, '#EEF9F0'], [1, '#C8EDE2']], 0.45, 0.4, 0.55);
  el('circle', { cx: mx, cy: my, r: 50, fill: moonGrad, stroke: tone.gold, 'stroke-width': 1.6 }, moonG);
  haloMandala(moonG, mx, my, 44, tone.gold, 12);
  haloJewelCenter(moonG, mx, my, 24, tone);
  const braidMoon = g(moonG);
  braidRing(braidMoon, mx, my, 57, tone, 3.6);
  addBeadRing(moonG, mx, my, 65, 36, 1.6, tone.cream, tone.goldDeep);
  goldRayHalo(moonG, mx, my, 69, 87, 32, tone);
  for (let k = 0; k < 8; k++) {
    const [sx, sy] = polar(mx, my, 96, (k / 8) * Math.PI * 2 + Math.PI / 8);
    path(fourStarPath(5.2, 1.4), { fill: tone.goldHi, stroke: tone.goldDeep, 'stroke-width': 0.45, transform: `translate(${n1(sx)} ${n1(sy)})` }, moonG);
  }
  const moonRing = el('circle', { cx: mx, cy: my, r: 53, fill: 'none', stroke: tone.goldHi, 'stroke-width': 1.3 }, moonG);
  prepDraw(moonRing);

  // Front delicate aurora wisps curling past halo edge
  const aurorasFront: Array<{ band: SVGElement; p0: Pt; p1: Pt; p2: Pt; p3: Pt; ph: number; w: number; amp: number }> = [];
  const frontSpecs = [
    { cols: ['#6CF2C8', '#52C8E8', '#C896F2'], p0: [-50, 162] as Pt, p1: [40, 18] as Pt, p2: [vw - 20, 16] as Pt, p3: [vw + 50, 150] as Pt, w: 20, ph: 4.4, amp: 10 },
    { cols: ['#B8F5D8', '#6ADCB8', '#F2A8C8'], p0: [-60, 128] as Pt, p1: [80, 46] as Pt, p2: [vw - 90, 52] as Pt, p3: [vw + 60, 108] as Pt, w: 15, ph: 5.6, amp: 9 },
  ];
  for (let i = 0; i < frontSpecs.length; i++) {
    const sp = frontSpecs[i];
    const fill = addLinearGrad(defs, `ms3-auF${i}`, [[0, sp.cols[0], 0.82], [0.5, sp.cols[1], 0.72], [1, sp.cols[2], 0.8]], 0, 0, 1, 0);
    aurorasFront.push({ band: path('', { fill, stroke: tone.goldHi, 'stroke-width': 1.1 }, auroraWrap), p0: [sp.p0[0] * (vw / 412), vm.skyY(sp.p0[1])], p1: [sp.p1[0] * (vw / 412), vm.skyY(sp.p1[1])], p2: [sp.p2[0] * (vw / 412), vm.skyY(sp.p2[1])], p3: [sp.p3[0] * (vw / 412), vm.skyY(sp.p3[1])], w: sp.w, ph: sp.ph, amp: sp.amp });
  }

  // Mountains with clipPath -> zero interior vertical drop lines
  const mtnRoot = g(root);
  const mtnGroups: SVGGElement[] = [];
  const mtnSpecs = [
    { yB: 848, pts: [[-40, 680], [20, 600], [52, 556], [96, 610], [134, 584], [186, 548], [242, 604], [282, 580], [338, 562], [392, 622], [452, 650]] as Pt[], cL: '#BFC9E8', cR: '#8B9CD0', snow: '#F7F3FC' },
    { yB: 858, pts: [[-40, 728], [18, 642], [48, 606], [102, 668], [142, 638], [176, 596], [238, 680], [282, 644], [322, 602], [384, 674], [452, 706]] as Pt[], cL: '#92BCC0', cR: '#5E92A6', snow: '#FCF7EA' },
    { yB: 868, pts: [[-40, 776], [34, 706], [74, 668], [128, 734], [172, 702], [212, 656], [284, 742], [332, 712], [366, 680], [452, 760]] as Pt[], cL: '#55A096', cR: '#31727E', snow: '#FFFAEC' },
  ];
  for (let r = 0; r < mtnSpecs.length; r++) {
    const ms0 = mtnSpecs[r];
    const ms = { yB: vm.ly(ms0.yB), pts: ms0.pts.map((p) => [p[0] * (vw / 412), vm.ly(p[1])] as Pt), cL: ms0.cL, cR: ms0.cR, snow: ms0.snow };
    const mg = g(mtnRoot);
    const silhouette = 'M ' + ms.pts.map((p) => `${n1(p[0])} ${n1(p[1])}`).join(' L ') + ` L ${vw + 60} ${ms.yB} L -60 ${ms.yB} Z`;
    const clipId = `ms3-mclip${r}`;
    const cp = el('clipPath', { id: clipId }, defs);
    path(silhouette, {}, cp);
    const insideG = g(mg, { 'clip-path': `url(#${clipId})` });
    const baseGrad = addLinearGrad(defs, `ms3-mg${r}`, [[0, ms.cL], [1, ms.cR]], 0, 0, 0, 1);
    el('rect', { x: -60, y: 520, width: vw + 120, height: 380, fill: baseGrad }, insideG);
    // Per-peak lit & shadow facets (no stroke -> no interior drop lines!)
    for (let k = 0; k < ms.pts.length - 1; k++) {
      const [x0, y0] = ms.pts[k];
      const [x1, y1] = ms.pts[k + 1];
      const isPeak = y0 < y1 && (k === 0 || y0 <= ms.pts[k - 1][1]);
      const peakX = isPeak ? x0 : x1;
      const peakY = isPeak ? y0 : y1;
      const nx = ms.pts[Math.min(ms.pts.length - 1, k + 2)][0];
      path(`M ${x0} ${ms.yB} L ${peakX} ${peakY} L ${n1((peakX + nx) / 2)} ${ms.yB} Z`, { fill: ms.cL, opacity: 0.7 }, insideG);
      path(`M ${peakX} ${peakY} L ${x1 + 26} ${ms.yB} L ${n1((peakX + nx) / 2)} ${ms.yB} Z`, { fill: ms.cR, opacity: 0.55 }, insideG);
    }
    // Compact summit-only snow caps (upper ~40% near each peak; leaves colored facets visible!)
    for (let k = 0; k < ms.pts.length; k++) {
      const [px, py] = ms.pts[k];
      const ly = k > 0 ? ms.pts[k - 1][1] : ms.yB;
      const lx = k > 0 ? ms.pts[k - 1][0] : px - 30;
      const ry = k < ms.pts.length - 1 ? ms.pts[k + 1][1] : ms.yB;
      const rx = k < ms.pts.length - 1 ? ms.pts[k + 1][0] : px + 30;
      const isPeak = py < ly + 1 && py < ry + 1;
      if (!isPeak) continue;
      const plx = lerp(lx, px, 0.56), ply = lerp(ly, py, 0.56);
      const prx = lerp(rx, px, 0.56), pry = lerp(ry, py, 0.56);
      // scalloped smooth snow hem with 3 soft rounded tongues
      const s1x = lerp(plx, prx, 0.2), s1y = lerp(ply, pry, 0.2) + 7;
      const s2x = lerp(plx, prx, 0.5), s2y = lerp(ply, pry, 0.5) + 10;
      const s3x = lerp(plx, prx, 0.8), s3y = lerp(ply, pry, 0.8) + 7;
      const snowD = `M ${n1(plx)} ${n1(ply)} L ${n1(px)} ${n1(py)} L ${n1(prx)} ${n1(pry)} Q ${n1(s3x)} ${n1(s3y + 5)} ${n1(s3x)} ${n1(s3y)} Q ${n1(lerp(s3x, s2x, 0.5))} ${n1(lerp(s3y, s2y, 0.5) - 5)} ${n1(s2x)} ${n1(s2y)} Q ${n1(lerp(s2x, s1x, 0.5))} ${n1(lerp(s2y, s1y, 0.5) - 5)} ${n1(s1x)} ${n1(s1y)} Q ${n1(lerp(s1x, plx, 0.5))} ${n1(lerp(s1y, ply, 0.5) - 4)} ${n1(plx)} ${n1(ply)} Z`;
      path(snowD, { fill: ms.snow, stroke: tone.goldDeep, 'stroke-width': 0.75, 'stroke-linejoin': 'round' }, insideG);
    }
    // Crisp open ridgeline stroke (only along top peaks!)
    path('M ' + ms.pts.map((p) => `${n1(p[0])} ${n1(p[1])}`).join(' L '), { fill: 'none', stroke: tone.ink, 'stroke-width': 1.5, 'stroke-linejoin': 'round' }, mg);
    path('M ' + ms.pts.map((p) => `${n1(p[0])} ${n1(p[1] + 2)}`).join(' L '), { fill: 'none', stroke: tone.goldHi, 'stroke-width': 0.7, opacity: 0.6 }, mg);
    mtnGroups.push(mg);
  }

  // Snow crystals
  const flakes: Array<{ node: SVGGElement; arms: SVGElement[]; x0: number; y0: number; r: number; ph: number }> = [];
  for (let i = 0; i < 16; i++) {
    const fg = g(root);
    const armG = g(fg);
    const arms: SVGElement[] = [];
    for (let a = 0; a < 6; a++) {
      const ag = g(armG, { transform: `rotate(${a * 60})` });
      const ln = path('M 0 0 L 0 -20 M 0 -11 L -5 -16 M 0 -11 L 5 -16', { fill: 'none', stroke: isLight ? tone.gold : '#BFF6FF', 'stroke-width': 1.1, 'stroke-linecap': 'round' }, ag);
      prepDraw(ln);
      arms.push(ln);
    }
    flakes.push({ node: fg, arms, x0: 24 + ((i * 83) % (vw - 48)), y0: (50 + ((i * 67) % 620)) * (ctx.vh / 842), r: 0.42 + (i % 3) * 0.22, ph: i * 1.3 });
  }

  // Lilies
  interface Lily { stem: SVGElement; leaves: SVGGElement[]; head: SVGGElement; petals: SVGGElement[]; stamenG: SVGGElement; s: number; bx: number; hx: number; hy: number; ph: number }
  const lilies: Lily[] = [];
  const lilySpecs = [
    { bx: 38, hx: 74, hy: 592, s: 1.0, ph: 0.4 },
    { bx: vw - 36, hx: vw - 74, hy: 606, s: 1.05, ph: 2.2 },
    { bx: 20, hx: 24, hy: 694, s: 0.78, ph: 3.7 },
  ];
  for (let i = 0; i < lilySpecs.length; i++) {
    const ls = lilySpecs[i];
    const stem = path('', { fill: 'none', stroke: '#2B7B66', 'stroke-width': 3.2 * ls.s, 'stroke-linecap': 'round' }, root);
    const leaves: SVGGElement[] = [];
    for (let l = 0; l < 5; l++) {
      const lg = g(root);
      path(petalShape(62 * ls.s, 9.5 * ls.s), { fill: l % 2 ? '#3FA384' : '#2C826E', stroke: tone.ink, 'stroke-width': 1.1 }, lg);
      path(`M 0 0 L 0 ${n1(-56 * ls.s)}`, { stroke: tone.goldHi, 'stroke-width': 0.8, opacity: 0.8 }, lg);
      (lg as unknown as { _u: number; _side: number })._u = 0.15 + l * 0.15;
      (lg as unknown as { _side: number })._side = l % 2 ? 1 : -1;
      leaves.push(lg);
    }
    const head = g(root);
    const lilyGrad = addLinearGrad(defs, `ms3-lily${i}`, [[0, '#FFFDF4'], [0.65, '#F7F0E1'], [1, '#F4C8CE']], 0, 1, 0, 0);
    const petals: SVGGElement[] = [];
    for (let p = 0; p < 6; p++) {
      const pg = g(head);
      path('M 0 0 C -15 -12, -18 -38, 0 -50 C 18 -38, 15 -12, 0 0 Z', { fill: lilyGrad, stroke: tone.ink, 'stroke-width': 1.2, transform: p < 3 ? undefined : 'scale(0.82)' }, pg);
      petals.push(pg);
    }
    const stamenG = g(head);
    for (let s = 0; s < 5; s++) {
      const sg = g(stamenG, { transform: `rotate(${-28 + s * 14})` });
      path('M 0 -4 Q 2 -20 0 -30', { fill: 'none', stroke: tone.goldDeep, 'stroke-width': 1 }, sg);
      el('circle', { cx: 0, cy: -31, r: 2.2, fill: '#D97738', stroke: tone.ink, 'stroke-width': 0.5 }, sg);
    }
    lilies.push({ stem, leaves, head, petals, stamenG, s: ls.s, bx: ls.bx * (vw / 412), hx: ls.hx * (vw / 412), hy: vm.ly(ls.hy), ph: ls.ph });
  }

  // Opaque mist band (top opacity 1.0 -> no ghosting of sinking mountains/lilies)
  const mistG = g(root);
  const mistFill = isLight
    ? addLinearGrad(defs, 'ms3-mist', [[0, '#F8F6EA', 0], [0.2, '#F2F7EE', 0.78], [0.55, '#E2F2EC', 0.9], [1, '#D0ECE5', 0.92]], 0, 0, 0, 1)
    : addLinearGrad(defs, 'ms3-mist', [[0, '#BFE8E0', 0], [0.2, '#5FB8B4', 0.36], [0.55, '#2E7E88', 0.54], [1, '#1E5A6E', 0.6]], 0, 0, 0, 1);
  const mistPath = path('', { fill: mistFill }, mistG);
  const mistLine = path('', { fill: 'none', stroke: tone.goldHi, 'stroke-width': 1.6 }, mistG);
  sa(mistPath, { opacity: '0' });
  sa(mistLine, { opacity: '0' });

  const computeAuroraCenter = (
    au: { p0: Pt; p1: Pt; p2: Pt; p3: Pt; ph: number; amp: number },
    t: number,
    uExit: number,
  ): Pt[] => {
    const N = 24;
    const center: Pt[] = [];
    const pull = easeInOutCubic(uExit);
    for (let k = 0; k <= N; k++) {
      const u = k / N;
      const [bx, by] = bez3(au.p0, au.p1, au.p2, au.p3, u);
      const [xa, ya] = bez3(au.p0, au.p1, au.p2, au.p3, Math.max(0, u - 0.02));
      const [xb, yb] = bez3(au.p0, au.p1, au.p2, au.p3, Math.min(1, u + 0.02));
      const dx = xb - xa, dy = yb - ya;
      const len = Math.hypot(dx, dy) || 1;
      const nx = -dy / len, ny = dx / len;
      const wave = (Math.sin(u * 6.5 - t * 2.1 + au.ph) * au.amp + Math.sin(u * 13 + t * 3.1) * 3.5) * Math.sin(Math.PI * u) * lerp(0.4, 1, smoothstep(0, 1.4, t));
      const bxW = bx + nx * wave, byW = by + ny * wave;
      // Coherent rising curtain: whole lock billows up & gently right so it exits top edge intact (never a lonely tail strip)
      const lift = pull * (byW + 170);
      const driftR = pull * (150 + u * 120);
      center.push([bxW + driftR, byW - lift]);
    }
    return center;
  };

  const renderAuroraBand = (
    band: SVGElement,
    strands: SVGElement[] | null,
    center: Pt[],
    maxW: number,
    wipeP: number,
    uExit: number,
    ph: number,
    t: number,
    goldStrand?: SVGElement,
  ) => {
    const widthScale = lerp(0.55, 1, wipeP) * (1 - easeInOutCubic(clamp01(uExit * 1.06)) * 0.92);
    const op = smoothstep(0, 0.05, wipeP) * (1 - smoothstep(0.86, 1, uExit));
    sa(band, {
      d: ribbonPath(center, (u) => maxW * widthScale * Math.pow(Math.sin(Math.PI * (0.04 + 0.92 * u)), 0.78) * (1 + 0.2 * Math.sin(u * 6 + t * 2 + ph)) + 0.1, true),
      opacity: n1(op),
    });
    if (strands) {
      const N = center.length - 1;
      for (let s = 0; s < strands.length; s++) {
        const frac = (s + 1) / (strands.length + 1) - 0.5;
        const pts: Pt[] = [];
        for (let k = 0; k <= N; k++) {
          const pA = center[Math.max(0, k - 1)], pB = center[Math.min(N, k + 1)];
          const dx = pB[0] - pA[0], dy = pB[1] - pA[1];
          const len = Math.hypot(dx, dy) || 1;
          const off = frac * maxW * widthScale * 1.5;
          pts.push([center[k][0] + (-dy / len) * off, center[k][1] + (dx / len) * off]);
        }
        sa(strands[s], { d: catmullPath(pts, false, true), opacity: n1(0.6 * op) });
      }
      if (goldStrand) {
        const gPts: Pt[] = [];
        const off = -0.31 * maxW * widthScale * 1.5;
        for (let k = 0; k <= N; k++) {
          const pA = center[Math.max(0, k - 1)], pB = center[Math.min(N, k + 1)];
          const dx = pB[0] - pA[0], dy = pB[1] - pA[1];
          const len = Math.hypot(dx, dy) || 1;
          gPts.push([center[k][0] + (-dy / len) * off, center[k][1] + (dx / len) * off]);
        }
        sa(goldStrand, { d: catmullPath(gPts, false, true), opacity: n1(0.78 * op) });
      }
    }
  };

  return {
    update(t: number) {
      const wipeP = easeInOutCubic(seg(t, 0, 1.5));
      sa(wipeRect, { x: n1(lerp(-1250, -220, wipeP)) });
      if (wipeP >= 1 && !auroraWrapNoClipFlag.v) {
        auroraWrap.removeAttribute('clip-path');
        auroraWrapNoClipFlag.v = true;
      }

      const moonSc = vm.skyScale * lerp(0.8, 1, easeOutBack(seg(t, 0.08, 1.45), 1.05)) * lerp(1, 1.22, smoothstep(5.2, 6.3, t));
      sa(moonG, {
        transform: `translate(${n1(mx)} ${n1(my)}) scale(${n1(moonSc)}) translate(${n1(-mx)} ${n1(-my)})`,
        opacity: n1(smoothstep(0.08, 0.82, t) * (1 - smoothstep(5.2, 6.3, t))),
      });
      sa(braidMoon, { transform: `rotate(${n1(t * 10)} ${mx} ${my})` });
      setStrokeDraw(moonRing, easeInOutCubic(seg(t, 0.2, 1.15)));

      for (let i = 0; i < aurorasBack.length; i++) {
        const au = aurorasBack[i];
        const uExit = seg(t, 5.72 + i * 0.12, 7.16 + i * 0.06);
        const center = computeAuroraCenter(au, t, uExit);
        renderAuroraBand(au.band, au.strands, center, au.w, wipeP, uExit, au.ph, t, au.goldStrand);
      }
      for (let i = 0; i < aurorasFront.length; i++) {
        const au = aurorasFront[i];
        const uExit = seg(t, 5.62 + i * 0.14, 7.04 + i * 0.08);
        const center = computeAuroraCenter(au, t, uExit);
        renderAuroraBand(au.band, null, center, au.w, wipeP, uExit, au.ph, t);
      }

      // Stardust motes rising in the wake of ascending aurora (36 tiny four-point stars merged into 1 path)
      let sd = '';
      for (let j = 0; j < 36; j++) {
        const t0 = 4.9 + (j / 36) * 1.4;
        const life = 1.05 + (j % 4) * 0.14;
        const age = (t - t0) / life;
        if (age <= 0 || age >= 1) continue;
        const au = aurorasBack[j % 3];
        const uj = ((j * 0.6180339887) % 1) * 0.9 + 0.05;
        const [bx0, by0] = bez3(au.p0, au.p1, au.p2, au.p3, uj);
        const easeAge = easeOutCubic(age);
        const sx = bx0 + easeAge * (95 + (j % 5) * 12) + Math.sin(age * 5 + j) * 10;
        const sy = by0 - easeAge * (170 + (j % 6) * 18);
        const rr = (4.2 - (j % 3) * 0.8) * Math.sin(Math.PI * age) * (0.75 + 0.25 * Math.sin(t * 9 + j));
        if (rr < 0.3) continue;
        const k = rr * 0.3;
        sd += `M${n1(sx)} ${n1(sy - rr)}L${n1(sx + k)} ${n1(sy - k)}L${n1(sx + rr)} ${n1(sy)}L${n1(sx + k)} ${n1(sy + k)}L${n1(sx)} ${n1(sy + rr)}L${n1(sx - k)} ${n1(sy + k)}L${n1(sx - rr)} ${n1(sy)}L${n1(sx - k)} ${n1(sy - k)}Z`;
      }
      sa(stardustPath, { d: sd, opacity: n1(smoothstep(4.85, 5.3, t) * (1 - smoothstep(6.95, 7.35, t))) });

      // Mountains dissolve softly into valley mist & theme air (zero bottom teeth left behind)
      for (let r = 0; r < mtnGroups.length; r++) {
        const up = easeOutBack(seg(t, 0.2 + r * 0.18, 1.15 + r * 0.18), 0.9);
        const sink = easeInOutCubic(seg(t, 5.2 + r * 0.08, 6.35 + r * 0.08));
        const dy = (1 - up) * 240 + sink * 210;
        sa(mtnGroups[r], { transform: `translate(0 ${n1(dy)})`, opacity: n1(smoothstep(0.15, 0.8, up) * (1 - smoothstep(5.45, 6.4, t))) });
      }

      for (let i = 0; i < lilies.length; i++) {
        const li = lilies[i];
        const grow = easeInOutCubic(seg(t, 0.5 + i * 0.1, 1.55 + i * 0.1));
        const sink = easeInOutCubic(seg(t, 5.2 + i * 0.08, 6.3 + i * 0.08));
        const sway = Math.sin(t * 1.4 + li.ph) * 5 * grow * (1 - sink);
        const tx = lerp(li.bx, li.hx, grow) + sway;
        const ty = lerp(groundY, li.hy, grow) + sink * (groundY - li.hy);
        const ctrlX = lerp(li.bx, tx, 0.5) + (i === 1 ? 18 : -16);
        const ctrlY = lerp(groundY, ty, 0.5);
        const lOp = n1(smoothstep(0.4, 1.0, t) * (1 - smoothstep(5.8, 6.45, t)));
        sa(li.stem, { d: `M ${li.bx} ${n1(groundY)} Q ${n1(ctrlX)} ${n1(ctrlY)} ${n1(tx)} ${n1(ty)}`, opacity: lOp });
        for (let l = 0; l < li.leaves.length; l++) {
          const lg = li.leaves[l] as unknown as { _u: number; _side: number } & SVGGElement;
          const pos = bez2([li.bx, groundY], [ctrlX, ctrlY], [tx, ty], lg._u);
          const op = easeOutBack(seg(t, 0.8 + l * 0.07, 1.5 + l * 0.07), 1.1) * (1 - sink);
          sa(lg as SVGGElement, { transform: `translate(${n1(pos[0])} ${n1(pos[1])}) rotate(${n1(lg._side * (50 + l * 6) + sway)}) scale(${n1(Math.max(0.001, op * li.s))})`, opacity: lOp });
        }
        sa(li.head, { transform: `translate(${n1(tx)} ${n1(ty)}) rotate(${n1(sway * 1.4 + (i === 1 ? -14 : 14))}) scale(${n1(Math.max(0.001, li.s * (1 - sink * 0.55)))})`, opacity: lOp });
        for (let p = 0; p < li.petals.length; p++) {
          const openP = easeOutBack(seg(t, 1.05 + p * 0.05 + i * 0.08, 1.9 + p * 0.04 + i * 0.08), 1.2) * (1 - sink);
          const baseA = p < 3 ? (p - 1) * 46 : (p - 3.5) * 38;
          const deg = baseA * clamp01(openP) + (p < 3 ? (1 - clamp01(openP)) * 8 : 0);
          sa(li.petals[p], { transform: `rotate(${n1(deg)}) scale(${n1(Math.max(0.001, openP))})` });
        }
        sa(li.stamenG, {
          opacity: n1(smoothstep(1.3, 1.9, t) * (1 - sink)),
          transform: `scale(${n1(0.4 + 0.6 * smoothstep(1.1, 1.8, t))})`,
        });
      }

      // Snow crystals drift continuously (no modulo jump) and spiral up with departing wind
      for (let i = 0; i < flakes.length; i++) {
        const f = flakes[i];
        const cryst = smoothstep(0.85 + (i % 5) * 0.1, 1.7 + (i % 5) * 0.1, t);
        const upDraft = easeInOutCubic(seg(t, 5.2, 7.35));
        const driftX = f.x0 + Math.sin(t * 0.8 + f.ph) * 18 + upDraft * (vw * 1.15 - f.x0);
        const driftY = f.y0 + t * 11 - 30 - upDraft * (f.y0 + 160);
        const sc = f.r * (0.6 + 0.4 * cryst) * (1 - smoothstep(6.6, 7.45, t));
        sa(f.node, {
          transform: `translate(${n1(driftX)} ${n1(driftY)}) rotate(${n1(t * 18 + f.ph * 30)}) scale(${n1(Math.max(0.001, sc))})`,
          opacity: n1(smoothstep(0.7, 1.5, t) * (1 - smoothstep(6.6, 7.45, t))),
        });
        for (const pn of f.arms) setStrokeDraw(pn, cryst);
      }

      // Soft feathered valley mist rises below composer to veil foothills, then dissolves in place into theme air
      const mIn = easeOutCubic(seg(t, 5.05, 6.1));
      const mOp = smoothstep(5.0, 5.5, t) * (1 - smoothstep(6.15, 7.1, t));
      const mTopY = lerp(vh + 60, vm.ly(632), mIn);
      const mPts: Pt[] = [];
      for (let k = 0; k <= 18; k++) {
        const x = lerp(-50, vw + 50, k / 18);
        mPts.push([x, mTopY + Math.sin(x * 0.024 + t * 2.2) * 11 + Math.sin(x * 0.055 - t * 1.5) * 5]);
      }
      const md = catmullPath(mPts);
      sa(mistPath, { d: md + ` L ${vw + 50} ${n1(vh + 140)} L -50 ${n1(vh + 140)} Z`, opacity: n1(mOp) });
      sa(mistLine, { d: md, opacity: n1(0.42 * mOp) });
      void T;
    },
  };
};

// ================= Scene 4: Bioluminescent Jellyfish & Sea Moon (batched for FPS + rich bottom sea) =================
export const buildJellyMucha: MuchaSceneBuilder = (ctx) => {
  const { defs, root, vw, vh, isLight } = ctx;
  const tone = makeTone(isLight);
  const vm = getViewportMaps(ctx);
  const groundY = vm.groundY;
  const T = 8.0;

  const bgMode = ctx.themeMode || (isLight ? 'light' : 'dark');
  const bgFill = bgMode === 'light'
    ? addAdaptiveBgGrad(defs, 'ms4-bg', '#D4F2EA', '#BFEEE8', '#2D8CA2', '#F1F5E6', vm.logoTop, vh)
    : bgMode === 'phantom'
      ? addAdaptiveBgGrad(defs, 'ms4-bg', '#0A2A44', '#104B60', '#082B48', '#13354C', vm.logoTop, vh)
      : addAdaptiveBgGrad(defs, 'ms4-bg', '#0B2C46', '#11536A', '#0A3452', '#163D54', vm.logoTop, vh);
  const bg = el('rect', { class: 'mucha-bg-wash', 'data-peak': '0.96', x: 0, y: 0, width: vw, height: vh, fill: bgFill, opacity: 0 }, root);

  // Sea Moon pearl halo
  const moonG = g(root);
  const mx = vw * 0.5, my = vm.skyY(134);
  addGlow(defs, moonG, 'ms4-moonglow', mx, my, 118, isLight ? '#FFF9D6' : '#7BE8E2', 0.65);
  const moonGrad = addRadialGrad(defs, 'ms4-moon', [[0, '#FFFDF2'], [0.65, '#EAF8EE'], [1, '#B2E8DC']], 0.4, 0.35, 0.65);
  el('circle', { cx: mx, cy: my, r: 44, fill: moonGrad, stroke: tone.gold, 'stroke-width': 1.6 }, moonG);
  haloMandala(moonG, mx, my, 38, tone.gold, 10);
  haloJewelCenter(moonG, mx, my, 21, tone);
  const moonBraidG = g(moonG);
  braidRing(moonBraidG, mx, my, 53, tone, 3.6);
  addBeadRing(moonG, mx, my, 62, 34, 1.5, tone.cream, tone.goldDeep);
  goldRayHalo(moonG, mx, my, 66.5, 84, 28, tone);
  const moonBloomFill = addRadialGrad(defs, 'ms4-mbloom', [[0, '#FFFBE6', 0.85], [0.45, '#FFE9B0', 0.42], [1, '#FFF2C8', 0]], 0.5, 0.5, 0.5);
  const moonBloom = el('circle', { cx: mx, cy: my, r: 96, fill: moonBloomFill, opacity: 0 }, moonG);

  // Light caustics (one combined path for all 7 rays -> 1 update/frame)
  const causticPath = path('', { fill: 'none', stroke: tone.cream, 'stroke-width': 1.2, opacity: 0.22 }, root);

  // Kelp fronds (single band path per frond with gold border)
  interface Kelp { band: SVGElement; x: number; h: number; w: number; ph: number; ex: number }
  const kelps: Kelp[] = [];
  for (let i = 0; i < 10; i++) {
    const x = 16 + (i * (vw - 32)) / 9 + Math.sin(i * 3) * 8;
    const h = 135 + ((i * 47) % 115);
    const w = 9 + (i % 3) * 2;
    const colA = i % 2 ? '#2BA87E' : '#1C8A6E';
    const colB = i % 2 ? '#86E2B2' : '#60CE9C';
    const fill = addLinearGrad(defs, `ms4-kelp${i}`, [[0, colA], [1, colB]], 0, 1, 0, 0);
    kelps.push({ band: path('', { fill, stroke: tone.goldDeep, 'stroke-width': 1 }, root), x: x * (vw / 412), h: h * Math.min(1.15, Math.max(0.82, vm.lowScale)), w, ph: i * 1.1, ex: i * 0.045 });
  }

  // Bold glossy Mucha sea current ribbons (contrasting enamel waves — bottom water always lush)
  const curRoot = g(root);
  const curCols: Array<[string, string]> = isLight
    ? [['#C2F8EC', '#55CFC8'], ['#4CC8C4', '#238FA8'], ['#8BE4D8', '#2A93AD'], ['#46B8C8', '#176986']]
    : [['#3BC4BC', '#1B7A8E'], ['#239CA8', '#115E7E'], ['#2FA8B4', '#134E70'], ['#1E8CA6', '#0B3E5E']];
  const currents: Array<{ band: SVGElement; yB: number; amp: number; ph: number; w: number }> = [];
  [568, 644, 726, 800].forEach((yB, i) => {
    const [c1, c2] = curCols[i];
    const fill = addLinearGrad(defs, `ms4-cur${i}`, [[0, c1, 0.94], [1, c2, 0.96]], 0, 0, 0, 1);
    currents.push({
      band: path('', { fill, stroke: tone.goldHi, 'stroke-width': 1.25 }, curRoot),
      yB: vm.ly(yB), amp: 12 + i * 3, ph: i * 1.8, w: 34 + i * 5,
    });
  });
  const curGoldLine = path('', { fill: 'none', stroke: tone.goldHi, 'stroke-width': 0.95, 'stroke-linecap': 'round', opacity: 0.75 }, curRoot);
  // Front-half kelps moved above wave currents for layered depth (no tartan grid!)
  const kelpFrontG = g(root);
  for (let i = 5; i < kelps.length; i++) kelpFrontG.appendChild(kelps[i].band);

  // Seabed scallop shells (between currents/front kelp and jellies; stay open through t=7.1s)
  const shellRootG = g(root);
  interface Shell { root: SVGGElement; ribs: Array<{ node: SVGElement; deg: number }>; x: number; y: number; ph: number }
  const shells: Shell[] = [];
  const shellSpecs = [
    { x: vw * 0.13, y: vh - 20, r: 27, a: '#FFE9D8', b: '#F4A28E', ph: 0.2 },
    { x: vw * 0.38, y: vh - 12, r: 23, a: '#FCE8F4', b: '#EB9AC8', ph: 1.6 },
    { x: vw * 0.63, y: vh - 14, r: 25, a: '#E8FAFF', b: '#8AD8E8', ph: 3.1 },
    { x: vw * 0.88, y: vh - 20, r: 27, a: '#FFF2D4', b: '#F2BE78', ph: 4.5 },
  ];
  for (const ss of shellSpecs) {
    const holder = g(shellRootG);
    const sh = muchaScallopShell(holder, ss.r, ss.a, ss.b, tone);
    shells.push({ root: sh.root, ribs: sh.ribs, x: ss.x, y: ss.y, ph: ss.ph });
  }

  // Jellyfish with static inner ornaments (ribs & rim pearls set once inside bellG) -> minimal per-frame writes
  interface Jelly {
    rootG: SVGGElement; bellG: SVGGElement;
    bellPath: SVGElement; innerGlow: SVGElement; rimLine: SVGElement;
    tentRibbons: Array<{ node: SVGElement; len: number; w: number; xOff: number; ph: number }>;
    tentLineAll: SVGElement;
    pearlPaths: Array<{ rim: SVGElement; core: SVGElement; xOff: number; ph: number }>;
    x0: number; y0: number; r: number; ph: number; exitA: number; exitB: number;
  }
  const jellies: Jelly[] = [];
  const jSpecs = [
    { x0: vw * 0.27, y0: 634, r: 54, ph: 0.3, exitA: 5.62, exitB: 6.86 },
    { x0: vw * 0.75, y0: 676, r: 46, ph: 2.1, exitA: 5.8, exitB: 7.04 },
    { x0: vw * 0.23, y0: 156, r: 35, ph: 4.0, exitA: 5.42, exitB: 6.66 },
    { x0: vw * 0.74, y0: 538, r: 24, ph: 5.2, exitA: 5.7, exitB: 6.94 },
  ];
  for (let j = 0; j < jSpecs.length; j++) {
    const sp = jSpecs[j];
    const r = sp.r * Math.min(1.08, Math.max(0.84, vm.lowScale));
    const rootG = g(root);
    const tentG = g(rootG);
    const bellG = g(rootG);

    const tCols = j % 2 === 0 ? ['#FFD6EE', '#FF66C4', '#A855F5'] : ['#C4FAFF', '#2AD8F2', '#4C8CFF'];
    const tentFill = addLinearGrad(defs, `ms4-tent${j}`, [[0, tCols[1], 0.92], [0.55, tCols[2], 0.86], [1, tCols[0], 0.55]], 0, 0, 0, 1);
    const tentRibbons: Jelly['tentRibbons'] = [];
    for (let k = 0; k < 4; k++) {
      const node = path('', { fill: tentFill, stroke: tone.goldHi, 'stroke-width': 0.9 }, tentG);
      tentRibbons.push({ node, len: r * (2.4 + (k % 2) * 0.45), w: r * 0.19, xOff: (k - 1.5) * r * 0.4, ph: sp.ph + k * 1.4 });
    }
    const tentLineAll = path('', { fill: 'none', stroke: tone.goldHi, 'stroke-width': 0.95, opacity: 0.75, 'stroke-linecap': 'round' }, tentG);
    const pearlPaths: Jelly['pearlPaths'] = [];
    for (let c = 0; c < 2; c++) {
      const rim = path('', { fill: 'none', stroke: tone.goldDeep, 'stroke-width': 4.2, 'stroke-linecap': 'round', 'stroke-dasharray': '0.01 7.5' }, tentG);
      const core = path('', { fill: 'none', stroke: tone.cream, 'stroke-width': 2.7, 'stroke-linecap': 'round', 'stroke-dasharray': '0.01 7.5' }, tentG);
      pearlPaths.push({ rim, core, xOff: (c ? 0.42 : -0.42) * r, ph: sp.ph + c * 2 });
    }

    const bellFill = addRadialGrad(defs, `ms4-bell${j}`, [[0, tCols[0], 0.96], [0.48, tCols[1], 0.94], [1, tCols[2], 0.96]], 0.5, 0.3, 0.72);
    const bellPath = path('', { fill: bellFill, stroke: tone.goldHi, 'stroke-width': 1.6, 'stroke-linejoin': 'round' }, bellG);
    const innerGlow = el('ellipse', { cx: 0, cy: -r * 0.24, rx: r * 0.3, ry: r * 0.2, fill: tone.cream, opacity: 0.22 }, bellG);
    path(`M ${n1(-r * 0.64)} ${n1(-r * 0.14)} Q ${n1(-r * 0.46)} ${n1(-r * 0.6)} ${n1(-r * 0.1)} ${n1(-r * 0.64)}`, { fill: 'none', stroke: '#FFFFFF', 'stroke-width': 2, 'stroke-linecap': 'round', opacity: 0.5 }, bellG);

    // Ribs fan smoothly from an inner arc (roots spread out -> no dark clump at apex), pale luminous gold
    let ribsD = '';
    for (let k = 0; k < 13; k++) {
      const u = k / 12;
      const a = Math.PI + u * Math.PI;
      const ex = Math.cos(a) * r * 0.94;
      const ey = Math.sin(a) * r * 0.2 + r * 0.16;
      const sxR = lerp(-r * 0.28, r * 0.28, u);
      const syR = -r * 0.62;
      const cxB = lerp(sxR, ex, 0.35), cyB = -r * 0.62;
      ribsD += `M${n1(sxR)} ${n1(syR)}Q${n1(cxB)} ${n1(cyB)} ${n1(ex)} ${n1(ey)} `;
    }
    path(ribsD, { fill: 'none', stroke: isLight ? '#FFE6A3' : tone.goldHi, 'stroke-width': 1, opacity: 0.8 }, bellG);

    // Mucha rosette clasp on bell crown (static inside bellG)
    const claspG = g(bellG, { transform: `translate(0 ${n1(-r * 0.42)})` });
    for (let k = 0; k < 6; k++) {
      path(petalShape(r * 0.19, r * 0.085), { fill: tone.cream, stroke: tone.goldDeep, 'stroke-width': 0.55, transform: `rotate(${k * 60})` }, claspG);
    }
    el('circle', { cx: 0, cy: 0, r: r * 0.06, fill: tone.goldHi, stroke: tone.goldDeep, 'stroke-width': 0.6 }, claspG);

    const rimLine = path('', { fill: 'none', stroke: tone.cream, 'stroke-width': 1.8, 'stroke-linecap': 'round' }, bellG);
    // Static rim pearls (positions fixed in local coords; bellG pulse scales them together)
    for (let b = 0; b < 21; b++) {
      const u = b / 20;
      const pxP = lerp(-r * 0.94, r * 0.94, u);
      const pyP = r * 0.17 + Math.sin(u * Math.PI) * r * 0.06 + Math.abs(Math.sin(u * Math.PI * 10)) * r * 0.045;
      el('circle', { cx: n1(pxP), cy: n1(pyP), r: b % 2 ? 1.7 : 2.2, fill: tone.cream, stroke: tone.goldDeep, 'stroke-width': 0.55 }, bellG);
    }

    jellies.push({
      rootG, bellG, bellPath, innerGlow, rimLine, tentRibbons, tentLineAll, pearlPaths,
      x0: sp.x0, y0: sp.y0 > 380 ? vm.ly(sp.y0) : vm.skyY(sp.y0), r, ph: sp.ph, exitA: sp.exitA, exitB: sp.exitB,
    });
  }



  // Bubbles: modulo wrap; single <g> per bubble with circle + highlight set once, only transform updated per frame
  interface Bub { grp: SVGGElement; x: number; y0: number; v: number; r: number; ph: number; bandOnly: boolean }
  const bubs: Bub[] = [];
  for (let i = 0; i < 96; i++) {
    const bandOnly = i < 52;
    const bg = g(root);
    const r = bandOnly ? 2.2 + ((i * 13) % 38) * 0.12 : 1.7 + ((i * 17) % 40) * 0.11;
    el('circle', {
      cx: 0, cy: 0, r: n1(r),
      fill: isLight ? '#E8FFFB' : '#7EF2F2', 'fill-opacity': bandOnly ? 0.42 : 0.34,
      stroke: bandOnly ? tone.goldHi : tone.cream, 'stroke-width': 0.85,
    }, bg);
    el('circle', { cx: n1(-r * 0.32), cy: n1(-r * 0.34), r: n1(r * 0.26), fill: '#FFFFFF', opacity: 0.85 }, bg);
    bubs.push({ grp: bg, x: (i * 97.3) % vw, y0: (i * 61.7) % vh, v: 38 + ((i * 29) % 72), r, ph: i * 0.9, bandOnly });
  }

  const bellOutline = (r: number): string => {
    const pts: Pt[] = [];
    for (let k = 0; k <= 28; k++) {
      const a = Math.PI + (k / 28) * Math.PI;
      const x = Math.cos(a) * r;
      const y = Math.sin(a) * r * 0.76 - r * 0.05 + r * 0.2;
      pts.push([x, y]);
    }
    const rimCurve = pts.map((p) => `L ${n1(p[0])} ${n1(p[1])}`).join(' ');
    const scallops: string[] = [];
    const rimPts = pts.slice().reverse();
    for (let k = 0; k < rimPts.length - 1; k++) {
      const pA = rimPts[k], pB = rimPts[k + 1];
      scallops.push(`Q ${n1((pA[0] + pB[0]) * 0.5)} ${n1((pA[1] + pB[1]) * 0.5 + r * 0.07)} ${n1(pB[0])} ${n1(pB[1])}`);
    }
    return `M ${n1(pts[0][0])} ${n1(pts[0][1])} ${rimCurve.replace(/^L [^ ]+ [^ ]+ /, '')} ${scallops.join(' ')} Z`;
  };
  const staticBellD = jellies.map((j) => bellOutline(j.r));
  jellies.forEach((jf, j) => { jf.bellPath.setAttribute('d', staticBellD[j]); });

  return {
    update(t: number) {
      const mSc = vm.skyScale * lerp(0.84, 1, easeOutCubic(seg(t, 0.05, 1.35)));
      const mBob = Math.sin(t * 1.1) * 3;
      sa(moonG, {
        transform: `translate(0 ${n1(mBob)}) translate(${n1(mx)} ${n1(my)}) scale(${n1(mSc)}) translate(${n1(-mx)} ${n1(-my)})`,
        opacity: n1(smoothstep(0.05, 0.65, t) * (1 - smoothstep(6.85, 7.7, t))),
      });
      sa(moonBraidG, { transform: `rotate(${n1(t * 9)} ${mx} ${my})` });

      // Caustics combined into one path
      let cd = '';
      for (let i = 0; i < 7; i++) {
        const bx = 30 + (i * (vw - 60)) / 6;
        const pts: Pt[] = [];
        for (let k = 0; k <= 8; k++) {
          const u = k / 8;
          pts.push([bx + Math.sin(u * 5 + t * 1.2 + i) * 13 * u + (bx - mx) * u * 0.4, lerp(my + 52, 560, u)]);
        }
        cd += catmullPath(pts) + ' ';
      }
      sa(causticPath, { d: cd, opacity: n1((0.15 + 0.09 * Math.sin(t * 2)) * smoothstep(0.35, 1.4, t) * (1 - smoothstep(6.5, 7.55, t))) });

      // Currents: rich broad waves until final sweep rolls them up-left (7.2..8.0s)
      const curIn = easeOutBack(seg(t, 0, 1.3), 1.1);
      const ebbDown = easeInCubic(seg(t, 7.18, 7.96)) * (vh * 0.8);
      const curTr = `translate(0 ${n1((1 - curIn) * 130 + ebbDown)})`;
      const curOp = n1(smoothstep(0, 0.55, t) * (1 - smoothstep(7.66, 7.96, t)));
      let goldD = '';
      for (let i = 0; i < currents.length; i++) {
        const c = currents[i];
        const pts: Pt[] = [];
        for (let k = 0; k <= 16; k++) {
          const u = k / 16;
          const baseX = lerp(-70, vw + 70, u);
          const baseY = c.yB + Math.sin(u * 5.2 - t * 2.5 + c.ph) * c.amp + Math.sin(u * 12 + t * 3.6 + i) * 3.2;
          pts.push([baseX, baseY]);
        }
        sa(c.band, { d: ribbonPath(pts, (u) => c.w * Math.sin(Math.PI * (0.05 + 0.9 * u)) + 8, true), transform: curTr, opacity: curOp });
        if (i === 0 || i === 2) {
          goldD += catmullPath(pts.map((p) => [p[0], p[1] + c.w * 0.24] as Pt), false, true) + ' ';
        }
      }
      sa(curGoldLine, { d: goldD, transform: curTr, opacity: curOp });
      sa(moonBloom, { opacity: n1(0.72 * smoothstep(5.8, 6.4, t) * (1 - smoothstep(6.85, 7.45, t))) });

      // Kelp: narrow ruffled S-curve ribbons in alternating directions, layered front & back
      for (let i = 0; i < kelps.length; i++) {
        const k = kelps[i];
        const dir = i % 2 ? 1 : -1;
        const growP = easeOutBack(seg(t, 0.15 + i * 0.05, 1.35 + i * 0.05), 1.2);
        const foldP = easeInOutCubic(seg(t, 6.15 + k.ex * 0.5, 7.1 + k.ex * 0.5));
        const grow = Math.max(0.001, growP * (1 - foldP));
        const p0: Pt = [k.x, groundY];
        const p1: Pt = [k.x + dir * 40 + Math.sin(t * 1.4 + k.ph) * 14, groundY - k.h * 0.38];
        const p2: Pt = [k.x - dir * 44 + Math.sin(t * 1.2 + k.ph) * 16, groundY - k.h * 0.72];
        const p3: Pt = [k.x + dir * 26 + Math.sin(t * 1.1 + k.ph) * 18 + foldP * 40, groundY - k.h + foldP * 28];
        const pts = waveCurvePts(p0, p1, p2, p3, 11, t, 5, 5.2, k.ph, grow);
        sa(k.band, { d: ribbonPath(pts, (u) => k.w * Math.sin(Math.PI * (0.06 + 0.9 * u)) * (0.7 + 0.3 * Math.sin(u * 22 + t * 3 + k.ph)) * (1 - foldP * 0.45), true), opacity: n1(smoothstep(0.01, 0.14, growP) * (1 - smoothstep(0.68, 1, foldP))) });
      }

      // Jellyfish
      for (let j = 0; j < jellies.length; j++) {
        const jf = jellies[j];
        const openP = easeOutBack(seg(t, j * 0.12, 0.95 + j * 0.12), 1.45);
        const bellSX = Math.max(0.05, lerp(0.08, 1, openP));
        const bellSY = lerp(0.78, 1, easeOutCubic(seg(t, j * 0.12, 1.1 + j * 0.12)));

        const eU = seg(t, jf.exitA, jf.exitB);
        const eEase = easeInOutCubic(eU);
        const floatY = Math.sin(t * 1.2 + jf.ph) * 12 - t * 4;
        const fx = lerp(jf.x0 + Math.sin(t * 0.8 + jf.ph) * 14, mx + (j - 1.5) * 10, eEase * eEase);
        const fy = lerp(jf.y0 + floatY + (1 - easeOutCubic(seg(t, j * 0.1, 1.3))) * 50, my + 8, eEase * eEase);
        const condense = Math.max(0.02, lerp(1, 0.02, eEase));
        const pulse = Math.sin(t * 3.6 + jf.ph);
        sa(jf.rootG, { transform: `translate(${n1(fx)} ${n1(fy)}) scale(${n1(condense)})`, opacity: n1(smoothstep(0, 0.35, openP) * (1 - smoothstep(0.68, 0.96, eU))) });
        sa(jf.bellG, {
          transform: `rotate(${n1(Math.sin(t * 1.2 + jf.ph) * 5 + (1 - clamp01(openP)) * -32)}) scale(${n1(bellSX * (1 + 0.04 * pulse))} ${n1(bellSY * (1 - 0.04 * pulse))})`,
        });
        sa(jf.rimLine, { d: `M ${n1(-jf.r * 0.92)} ${n1(jf.r * 0.17)} Q 0 ${n1(jf.r * 0.31 + pulse * 1.5)} ${n1(jf.r * 0.92)} ${n1(jf.r * 0.17)}` });

        const unspool = easeOutCubic(seg(t, 0.22 + j * 0.1, 1.5 + j * 0.1));
        const retract = easeInCubic(seg(eU, 0, 0.68));
        const growT = clamp01(unspool * (1 - retract));
        for (let k = 0; k < jf.tentRibbons.length; k++) {
          const tr = jf.tentRibbons[k];
          const p0: Pt = [tr.xOff * 0.8, jf.r * 0.2];
          const p1: Pt = [tr.xOff * 1.35, jf.r * 0.2 + tr.len * 0.35];
          const p2: Pt = [tr.xOff * 0.5 - 14, jf.r * 0.2 + tr.len * 0.7];
          const p3: Pt = [tr.xOff * 1.1 + 18, jf.r * 0.2 + tr.len];
          const pts = waveCurvePts(p0, p1, p2, p3, 11, t, 9, 4.3, tr.ph, growT);
          sa(tr.node, {
            d: ribbonPath(pts, (u) => tr.w * (1 - u * 0.88) * Math.min(1, growT * 3), true),
            opacity: n1(0.95 * smoothstep(0.004, 0.07, growT)),
          });
        }
        let tlD = '';
        for (let k = 0; k < 5; k++) {
          const xOff = (k / 4 - 0.5) * jf.r * 1.4;
          const p0: Pt = [xOff * 0.8, jf.r * 0.22];
          const p1: Pt = [xOff * 1.2, jf.r * 0.22 + jf.r * 1.2];
          const p2: Pt = [xOff * 0.6 - 10, jf.r * 0.22 + jf.r * 2.3];
          const p3: Pt = [xOff * 1.1 + 16, jf.r * 0.22 + jf.r * 3.3];
          tlD += catmullPath(waveCurvePts(p0, p1, p2, p3, 8, t, 7, 4.8, jf.ph + k, growT), false, true) + ' ';
        }
        sa(jf.tentLineAll, { d: tlD, opacity: n1(0.78 * smoothstep(0.004, 0.07, growT)) });

        for (const pc of jf.pearlPaths) {
          const pts: Pt[] = [];
          for (let b = 0; b <= 10; b++) {
            const u = (b / 10) * growT;
            pts.push([pc.xOff + Math.sin(u * 5 - t * 3 + pc.ph) * (3 + u * 10), jf.r * 0.24 + u * jf.r * 2.6]);
          }
          const pd = catmullPath(pts);
          sa(pc.rim, { d: pd, opacity: n1(smoothstep(0.02, 0.1, growT)) });
          sa(pc.core, { d: pd, opacity: n1(smoothstep(0.02, 0.1, growT)) });
        }
      }

      // Scallop shells fan open like folding fans at entrance; stay lush through t=7.08s, fold shut 7.08..7.92s
      for (let i = 0; i < shells.length; i++) {
        const sh = shells[i];
        const grow = easeOutBack(seg(t, 0.25 + i * 0.1, 1.35 + i * 0.1), 1.25);
        const fold = easeInOutCubic(seg(t, 6.85 + i * 0.04, 7.62));
        const breathe = 1 + 0.035 * Math.sin(t * 2.4 + sh.ph);
        const openScale = grow * (1 - fold) * breathe;
        const fanSpread = easeOutCubic(seg(t, 0.3 + i * 0.1, 1.35 + i * 0.1)) * (1 - fold);
        sa(sh.root, { transform: `translate(${n1(sh.x)} ${n1(sh.y)}) rotate(${n1(Math.sin(t * 1.4 + sh.ph) * 6)}) scale(${n1(Math.max(0.001, openScale))})` });
        for (const rb of sh.ribs) {
          // wedge drawn at rb.deg; rotate by (targetAngle - rb.deg) so at fanSpread=0 all point straight up
          const curA = rb.deg * fanSpread;
          sa(rb.node, { transform: `rotate(${n1(curA - rb.deg)})` });
        }
      }

      // Bubbles modulo wrap — bottom sea band never depletes; final 7.0..8.0s streams upward
      const liftExit = easeInCubic(seg(t, 7.0, 8.0));
      const spanAll = vh + 60;
      const bandTop = currents[0].yB + 6;
      const spanBand = Math.max(120, vh - bandTop + 20);
      for (const b of bubs) {
        const span = b.bandOnly ? spanBand : spanAll;
        const baseTop = b.bandOnly ? bandTop : -20;
        const yy = baseTop + (((b.y0 - b.v * t) % span) + span) % span;
        const xx = ((b.x + Math.sin(t * 1.7 + b.ph) * 12) % vw + vw) % vw;
        const pyB = yy - liftExit * (span + 110);
        sa(b.grp, {
          transform: `translate(${n1(xx)} ${n1(pyB)})`,
          opacity: n1(smoothstep(0, 0.5, t) * (1 - smoothstep(7.5, 7.96, t))),
        });
      }
      void T;
    },
  };
};
