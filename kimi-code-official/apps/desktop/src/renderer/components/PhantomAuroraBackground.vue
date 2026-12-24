<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue';
import { useAppearance } from '@moonshot-ai/app-core/composables';

const { colorScheme } = useAppearance();
const isPhantom = computed(() => colorScheme.value === 'phantom');
const glCanvas = ref<HTMLCanvasElement | null>(null);

const savedBgs: Array<{ el: HTMLElement; bg: string }> = [];

function clearWrapperBackgrounds(): void {
  while (savedBgs.length > 0) {
    const item = savedBgs.pop();
    if (item) item.el.style.background = item.bg;
  }
}

function unblockWrapperBackgrounds(): void {
  clearWrapperBackgrounds();
  if (typeof document === 'undefined') return;
  let el = document.querySelector<HTMLElement>('.app-shell');
  let guard = 0;
  while (el && el !== document.body && el !== document.documentElement && guard < 5) {
    const cs = getComputedStyle(el);
    if (cs.backgroundColor !== 'rgba(0, 0, 0, 0)' && cs.backgroundColor !== 'transparent') {
      savedBgs.push({ el, bg: el.style.background });
      el.style.background = 'transparent';
    }
    el = el.parentElement;
  }
}

// GLSL ES 1.00 domain-warped turbulence: genuine flowing liquid light, desaturated & dim
const VERT_SRC = `
attribute vec2 a_pos;
void main() {
  gl_Position = vec4(a_pos, 0.0, 1.0);
}
`;

const FRAG_SRC = `
precision highp float;
uniform vec2 u_res;
uniform float u_time;

float hash(vec2 p) {
  vec3 p3 = fract(vec3(p.x, p.y, p.x) * 0.1031);
  p3 += dot(p3, p3.yzx + 33.33);
  return fract((p3.x + p3.y) * p3.z);
}

float noise(vec2 p) {
  vec2 i = floor(p);
  vec2 f = fract(p);
  vec2 u = f * f * (3.0 - 2.0 * f);
  vec2 i00 = mod(i, 256.0);
  vec2 i10 = mod(vec2(i.x + 1.0, i.y), 256.0);
  vec2 i01 = mod(vec2(i.x, i.y + 1.0), 256.0);
  vec2 i11 = mod(i + 1.0, 256.0);
  float a = hash(i00);
  float b = hash(i10);
  float c = hash(i01);
  float d = hash(i11);
  return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float fbm(vec2 p) {
  float v = 0.0;
  float a = 0.5;
  mat2 m = mat2(1.6, 1.2, -1.2, 1.6);
  for (int i = 0; i < 4; i++) {
    v += a * noise(p);
    p = m * p;
    a *= 0.5;
  }
  return v;
}

void main() {
  vec2 uv = gl_FragCoord.xy / u_res.xy;
  float aspect = u_res.x / max(u_res.y, 1.0);
  float t = u_time * 2.1;
  vec2 p = vec2(uv.x * aspect, uv.y) * 2.1;

  vec2 q = vec2(
    fbm(p * 0.85 + vec2(t * 0.020, -t * 0.014)) - 0.46875,
    fbm(p * 0.85 + vec2(4.7, 2.1) + vec2(-t * 0.016, t * 0.018)) - 0.46875
  );
  float n1 = fbm(p * 1.6 + q * 2.8 + vec2(t * 0.030, t * 0.022)) - 0.46875;

  vec2 warped = vec2(uv.x * aspect, uv.y) + vec2(q.x * 1.15, q.y * 0.55);
  float ang = 0.30 + 0.08 * sin(t * 0.009);
  mat2 rot = mat2(cos(ang), -sin(ang), sin(ang), cos(ang));
  vec2 centered = warped - vec2(aspect * 0.5, 0.5);
  vec2 rp = rot * centered;
  rp.x += aspect * 0.5;
  rp.y += 0.5;

  float d0 = rp.y - (0.67 + 0.13 * sin(t * 0.013 + 0.5) + 0.03 * sin(t * 0.033));
  float d1 = rp.y - (0.33 + 0.13 * sin(t * 0.011 + 3.64) + 0.03 * sin(t * 0.029 + 1.7));
  float d2 = rp.y - (0.92 + 0.30 * sin(t * 0.016 + 5.4));

  float w0 = 0.068 + 0.014 * sin(t * 0.019);
  float w1 = 0.078 + 0.016 * sin(t * 0.016 + 2.0);
  float w2 = 0.060 + 0.012 * sin(t * 0.023 + 4.0);

  float curtain0 = 0.86 + 0.14 * sin(rp.x * 19.0 + q.x * 16.0 + t * 0.35);
  float curtain1 = 0.86 + 0.14 * sin(rp.x * 16.0 + q.y * 15.0 - t * 0.30);

  float e0 = (0.62 + 0.38 * smoothstep(-0.45, 0.85, sin(rp.x * 2.3 - t * 0.045 + 0.7) * 0.7 + n1 * 2.6)) * curtain0;
  float e1 = (0.62 + 0.38 * smoothstep(-0.45, 0.85, sin(rp.x * 1.9 + t * 0.038 + 2.3) * 0.7 + n1 * 2.4)) * curtain1;
  float e2 = (0.50 + 0.50 * smoothstep(-0.2, 0.85, sin(rp.x * 2.6 + t * 0.033 + 4.1) + n1 * 2.5));

  float p0 = (exp(-(d0 * d0) / (2.0 * w0 * w0)) * 0.78 + exp(-(d0 * d0) / (2.0 * w0 * w0 * 4.8)) * 0.22) * e0;
  float p1 = (exp(-(d1 * d1) / (2.0 * w1 * w1)) * 0.78 + exp(-(d1 * d1) / (2.0 * w1 * w1 * 4.8)) * 0.22) * e1;
  float p2 = (exp(-(d2 * d2) / (2.0 * w2 * w2)) * 0.80 + exp(-(d2 * d2) / (2.0 * w2 * w2 * 4.5)) * 0.20) * e2;
  float sumI = p0 + p1 * 0.95 + p2 * 0.55;

  vec3 bg = vec3(5.0 / 255.0, 5.0 / 255.0, 8.0 / 255.0);
  vec3 cBlue  = vec3(0.40, 0.62, 1.0);
  vec3 cAzure = vec3(0.34, 0.66, 1.0);
  vec3 cIndigo = vec3(0.46, 0.50, 1.0);
  vec3 cGreen = vec3(0.26, 0.82, 0.50);
  vec3 cTeal  = vec3(0.24, 0.76, 0.58);
  float hueMix = 0.5 + 0.5 * sin(q.x * 5.0 + n1 * 4.0 + t * 0.02);
  float gWave0 = 0.5 + 0.5 * sin(rp.x * 1.7 - t * 0.017 + q.y * 3.0 + 0.8);
  float gWave1 = 0.5 + 0.5 * sin(rp.x * 1.4 + t * 0.015 + 2.7 - q.x * 2.6);
  float gBias0 = smoothstep(0.62, 0.96, gWave0);
  float gBias1 = smoothstep(0.68, 0.98, gWave1);
  float w0c = p0;
  float w1c = p1 * 0.95;
  float w2c = p2 * 0.55;
  float wSumC = max(w0c + w1c + w2c, 0.0001);
  vec3 blueA = mix(cBlue, cAzure, hueMix);
  vec3 blueB = mix(cAzure, cIndigo, hueMix * 0.75);
  vec3 greenA = mix(cTeal, cGreen, hueMix);
  vec3 greenB = mix(cGreen, cTeal, hueMix);
  vec3 rib0 = mix(blueA, greenA, gBias0 * 0.65);
  vec3 rib1 = mix(blueB, greenB, gBias1 * 0.55);
  vec3 col = (rib0 * w0c + rib1 * w1c + mix(cBlue, cIndigo, 0.45) * w2c) / wSumC;
  float lumaCol = dot(col, vec3(0.299, 0.587, 0.114));
  col = clamp(mix(vec3(lumaCol), col, 1.10), 0.0, 1.0);

  float softI = sumI / (1.0 + sumI * 0.95);
  vec3 light = col * softI * 0.616;
  vec3 outCol = bg + light;

  float d = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453) - 0.5;
  outCol += d * (1.2 / 255.0);
  gl_FragColor = vec4(clamp(outCol, 0.0, 1.0), 1.0);
}
`;

let rafId = 0;
let cleanupEngine: (() => void) | null = null;
let resizeHandler: (() => void) | null = null;
const engineMode = ref<'none' | 'webgl' | '2d'>('none');

function startEngine(): void {
  stopEngine();
  const canvas = glCanvas.value;
  if (!canvas || typeof window === 'undefined') return;

  let tSec = 0;
  let lastNow = performance.now();
  let lastDraw = 0;
  let running = true;
  let contextLost = false;

  const resize = (): void => {
    const w = Math.max(2, Math.round(window.innerWidth * 0.5));
    const h = Math.max(2, Math.round(window.innerHeight * 0.5));
    if (canvas.width !== w || canvas.height !== h) {
      canvas.width = w;
      canvas.height = h;
    }
  };
  resize();
  resizeHandler = resize;
  window.addEventListener('resize', resize, { passive: true });

  const gl = canvas.getContext('webgl', {
    alpha: false,
    antialias: false,
    depth: false,
    stencil: false,
    preserveDrawingBuffer: false,
    powerPreference: 'low-power',
  }) as WebGLRenderingContext | null;

  const onLost = (e: Event): void => {
    e.preventDefault();
    contextLost = true;
  };
  const onRestored = (): void => {
    contextLost = false;
    if (running) startEngine();
  };
  canvas.addEventListener('webglcontextlost', onLost);
  canvas.addEventListener('webglcontextrestored', onRestored);

  if (gl) {
    const compile = (type: number, src: string): WebGLShader | null => {
      const s = gl.createShader(type);
      if (!s) return null;
      gl.shaderSource(s, src);
      gl.compileShader(s);
      if (!gl.getShaderParameter(s, gl.COMPILE_STATUS)) {
        gl.deleteShader(s);
        return null;
      }
      return s;
    };
    const vs = compile(gl.VERTEX_SHADER, VERT_SRC);
    const fs = compile(gl.FRAGMENT_SHADER, FRAG_SRC);
    const prog = gl.createProgram();
    if (vs && fs && prog) {
      gl.attachShader(prog, vs);
      gl.attachShader(prog, fs);
      gl.linkProgram(prog);
      if (gl.getProgramParameter(prog, gl.LINK_STATUS)) {
        gl.useProgram(prog);
        const buf = gl.createBuffer();
        gl.bindBuffer(gl.ARRAY_BUFFER, buf);
        gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 1, -1, -1, 1, -1, 1, 1, -1, 1, 1]), gl.STATIC_DRAW);
        const loc = gl.getAttribLocation(prog, 'a_pos');
        gl.enableVertexAttribArray(loc);
        gl.vertexAttribPointer(loc, 2, gl.FLOAT, false, 0, 0);
        const uRes = gl.getUniformLocation(prog, 'u_res');
        const uTime = gl.getUniformLocation(prog, 'u_time');

        engineMode.value = 'webgl';
        (window as unknown as { __paEngineMode?: string }).__paEngineMode = 'webgl';

        const loop = (now: number): void => {
          if (!running) return;
          rafId = requestAnimationFrame(loop);
          if (document.hidden || contextLost) {
            lastNow = now;
            return;
          }
          if (document.documentElement.dataset.kimiLongSvg === '1') {
            lastNow = now;
            return;
          }
          const dt = Math.min(0.1, Math.max(0, (now - lastNow) / 1000));
          lastNow = now;
          tSec += dt;
          if (now - lastDraw < 30) return; // ~30fps draw cap while shader time tracks real seconds
          lastDraw = now;
          gl.viewport(0, 0, canvas.width, canvas.height);
          gl.uniform2f(uRes, canvas.width, canvas.height);
          gl.uniform1f(uTime, tSec);
          gl.drawArrays(gl.TRIANGLES, 0, 6);
        };
        gl.viewport(0, 0, canvas.width, canvas.height);
        gl.uniform2f(uRes, canvas.width, canvas.height);
        gl.uniform1f(uTime, 0);
        gl.drawArrays(gl.TRIANGLES, 0, 6);
        rafId = requestAnimationFrame(loop);

        cleanupEngine = () => {
          running = false;
          cancelAnimationFrame(rafId);
          window.removeEventListener('resize', resize);
          canvas.removeEventListener('webglcontextlost', onLost);
          canvas.removeEventListener('webglcontextrestored', onRestored);
          try {
            gl.deleteBuffer(buf);
            gl.deleteProgram(prog);
            gl.deleteShader(vs);
            gl.deleteShader(fs);
          } catch { /* ignore */ }
          engineMode.value = 'none';
        };
        return;
      }
    }
  }

  // 2D canvas fallback: soft low-chroma migrating blobs on black (still continuous position flow)
  const ctx = canvas.getContext('2d');
  if (ctx) {
    engineMode.value = '2d';
    (window as unknown as { __paEngineMode?: string }).__paEngineMode = '2d';
    const draw2d = (now: number): void => {
      if (!running) return;
      rafId = requestAnimationFrame(draw2d);
      const dt = Math.min(0.1, Math.max(0, (now - lastNow) / 1000));
      lastNow = now;
      tSec += dt;
      if (document.hidden) return;
      if (document.documentElement.dataset.kimiLongSvg === '1') return;
      if (now - lastDraw < 40) return;
      lastDraw = now;
      const w = canvas.width;
      const h = canvas.height;
      ctx.globalCompositeOperation = 'source-over';
      ctx.fillStyle = '#050508';
      ctx.fillRect(0, 0, w, h);
      ctx.globalCompositeOperation = 'lighter';
      const blobs = [
        { c: 'rgba(44, 146, 104, 0.192)', ax: 0.35, ay: 0.30, sx: 0.23, sy: 0.17, sp: 0.18 },
        { c: 'rgba(52, 116, 178, 0.176)', ax: 0.62, ay: 0.62, sx: 0.26, sy: 0.20, sp: 0.15 },
        { c: 'rgba(40, 132, 126, 0.16)', ax: 0.40, ay: 0.72, sx: 0.28, sy: 0.15, sp: 0.12 },
      ];
      for (const b of blobs) {
        const cx = (b.ax + Math.sin(tSec * b.sp + b.ax * 6) * b.sx) * w;
        const cy = (b.ay + Math.cos(tSec * b.sp * 0.83 + b.ay * 5) * b.sy) * h;
        const rad = Math.max(w, h) * 0.46;
        const g = ctx.createRadialGradient(cx, cy, 0, cx, cy, rad);
        g.addColorStop(0, b.c);
        g.addColorStop(1, 'rgba(5,5,8,0)');
        ctx.fillStyle = g;
        ctx.fillRect(0, 0, w, h);
      }
    };
    rafId = requestAnimationFrame(draw2d);
    cleanupEngine = () => {
      running = false;
      cancelAnimationFrame(rafId);
      window.removeEventListener('resize', resize);
      canvas.removeEventListener('webglcontextlost', onLost);
      canvas.removeEventListener('webglcontextrestored', onRestored);
      engineMode.value = 'none';
    };
  }
}

function stopEngine(): void {
  if (cleanupEngine) {
    cleanupEngine();
    cleanupEngine = null;
  }
}

watch(
  isPhantom,
  (on) => {
    if (typeof document === 'undefined') return;
    if (on) {
      document.documentElement.dataset.theme = 'moon-phantom';
      unblockWrapperBackgrounds();
      void nextTick(() => {
        if (isPhantom.value) startEngine();
      });
    } else {
      delete document.documentElement.dataset.theme;
      clearWrapperBackgrounds();
      stopEngine();
    }
  },
  { immediate: true },
);

onBeforeUnmount(() => {
  stopEngine();
  clearWrapperBackgrounds();
  if (typeof document !== 'undefined') delete document.documentElement.dataset.theme;
});
</script>

<template>
  <Teleport to="body">
    <div v-if="isPhantom" class="phantom-aurora" aria-hidden="true">
      <canvas ref="glCanvas" class="pa-gl" data-engine="phantom-flow" />
    </div>
  </Teleport>
</template>

<style>
/* z-index: -1 places aurora directly above body's canvas background and BELOW all app content,
   regardless of app wrapper z-index:auto stacking contexts. */
.phantom-aurora {
  position: fixed;
  top: 0;
  right: 0;
  bottom: 0;
  left: 0;
  z-index: -1;
  pointer-events: none;
  overflow: hidden;
  background: #050508;
}
.pa-gl {
  position: absolute;
  top: 0;
  right: 0;
  bottom: 0;
  left: 0;
  width: 100%;
  height: 100%;
  display: block;
  pointer-events: none;
  filter: blur(12px);
  transform: scale(1.06);
}
</style>
