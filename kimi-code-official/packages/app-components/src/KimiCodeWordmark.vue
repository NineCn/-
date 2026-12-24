<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { useIsDark } from '@moonshot-ai/app-core/composables';

const props = withDefaults(defineProps<{ metal?: boolean }>(), { metal: false });

const isCoder = computed(() => {
  try {
    const p = new URLSearchParams(window.location.search).get('brand');
    if (p === 'KimiCoder' || p === 'KimiCode') return p === 'KimiCoder';
    return (window.localStorage?.getItem('kimi-app-brand') || 'KimiCoder') === 'KimiCoder';
  } catch {
    return true;
  }
});

const isDark = useIsDark();
let seq = (KimiCodeWordmarkSeq.n += 1);
const gid = `kcw-chrome-${seq}`;

interface StopDef { o: number; c: string }

// Bright chrome for dark surfaces; high-contrast gunmetal chrome so metal also reads on white
const chromeStops = computed<StopDef[]>(() => isDark.value
  ? [
      { o: 0, c: '#2b6cf0' },
      { o: 0.16, c: '#3d82f5' },
      { o: 0.27, c: '#64a4ff' },
      { o: 0.34, c: '#8ec2ff' },
      { o: 0.42, c: '#5a9bff' },
      { o: 0.54, c: '#3375f2' },
      { o: 0.65, c: '#2b6cf0' },
      { o: 0.75, c: '#4289f6' },
      { o: 0.83, c: '#7bb5ff' },
      { o: 0.91, c: '#4b91ff' },
      { o: 1, c: '#2b6cf0' },
    ]
  : [
      { o: 0, c: '#2560d8' },
      { o: 0.16, c: '#2e70e8' },
      { o: 0.27, c: '#5da0ff' },
      { o: 0.34, c: '#7db6ff' },
      { o: 0.43, c: '#4287f5' },
      { o: 0.55, c: '#2862dc' },
      { o: 0.66, c: '#2560d8' },
      { o: 0.76, c: '#3379ec' },
      { o: 0.85, c: '#6faeff' },
      { o: 0.93, c: '#3680f0' },
      { o: 1, c: '#2560d8' },
    ]);

const chromeGrad = ref<SVGLinearGradientElement | null>(null);
const iridGrad = ref<SVGLinearGradientElement | null>(null);
const glintGrad = ref<SVGRadialGradientElement | null>(null);
const rootSvg = ref<SVGSVGElement | null>(null);

let rafId = 0;
let inView = true;
let io: IntersectionObserver | null = null;
let lastNow = performance.now();
let lastDraw = 0;
let tSec = 0;
let pointerActiveAt = -10000;
let targetGx = 218;
let targetGy = 32;
let curGx = 218;
let curGy = 32;

const IRID_X2 = 150;
const IRID_Y2 = 44;
const IRID_LEN = Math.hypot(IRID_X2, IRID_Y2);
const IRID_UX = IRID_X2 / IRID_LEN;
const IRID_UY = IRID_Y2 / IRID_LEN;

function onPointer(e: PointerEvent): void {
  if (!props.metal || !rootSvg.value) return;
  const r = rootSvg.value.getBoundingClientRect();
  if (r.width <= 0 || r.height <= 0) return;
  // Coder text spans approx x: 155..281 in viewBox (0..309 wide)
  const localX = ((e.clientX - r.left) / r.width) * 309 - 155;
  const localY = ((e.clientY - r.top) / r.height) * 64 - 14;
  if (localX > -55 && localX < 185 && localY > -40 && localY < 75) {
    targetGx = Math.max(145, Math.min(286, 155 + localX));
    targetGy = Math.max(8, Math.min(62, 14 + localY));
    pointerActiveAt = performance.now();
  }
}

function tick(now: number): void {
  rafId = requestAnimationFrame(tick);
  const dt = Math.min(0.1, Math.max(0, (now - lastNow) / 1000));
  lastNow = now;
  tSec += dt;
  if (document.hidden || !inView || !props.metal) return;
  if (now - lastDraw < 28) return;
  lastDraw = now;

  if (chromeGrad.value) {
    const dx = 7.5 * Math.sin(tSec * 0.24) + 4.5 * Math.sin(tSec * 0.1275 + 1.3);
    const dy = 1.8 * Math.cos(tSec * 0.18);
    chromeGrad.value.setAttribute('gradientTransform', `translate(${dx.toFixed(2)}, ${dy.toFixed(2)})`);
  }

  if (iridGrad.value) {
    const s = (tSec * 8.1) % IRID_LEN;
    const tx = (IRID_UX * s).toFixed(2);
    const ty = (IRID_UY * s).toFixed(2);
    iridGrad.value.setAttribute('gradientTransform', `translate(${tx}, ${ty})`);
  }

  if (now - pointerActiveAt < 2200) {
    curGx += (targetGx - curGx) * 0.105;
    curGy += (targetGy - curGy) * 0.105;
  } else {
    targetGx = 218 + 32 * Math.sin(tSec * 0.3);
    targetGy = 33 + 7.5 * Math.sin(tSec * 0.435 + 0.6);
    curGx += (targetGx - curGx) * 0.04;
    curGy += (targetGy - curGy) * 0.04;
  }
  if (glintGrad.value) {
    glintGrad.value.setAttribute('cx', curGx.toFixed(2));
    glintGrad.value.setAttribute('cy', curGy.toFixed(2));
  }
}

watch(
  () => props.metal,
  (m) => {
    cancelAnimationFrame(rafId);
    if (m) {
      lastNow = performance.now();
      rafId = requestAnimationFrame(tick);
    }
  },
);

onMounted(() => {
  window.addEventListener('pointermove', onPointer, { passive: true });
  window.addEventListener('pointerdown', onPointer, { passive: true });
  if (rootSvg.value && typeof IntersectionObserver !== 'undefined') {
    io = new IntersectionObserver((entries) => {
      inView = entries.some((e) => e.isIntersecting);
    });
    io.observe(rootSvg.value);
  }
  if (props.metal) {
    lastNow = performance.now();
    rafId = requestAnimationFrame(tick);
  }
});

onBeforeUnmount(() => {
  cancelAnimationFrame(rafId);
  io?.disconnect();
  window.removeEventListener('pointermove', onPointer);
  window.removeEventListener('pointerdown', onPointer);
});
</script>

<script lang="ts">
const KimiCodeWordmarkSeq = { n: 0 };
</script>

<template>
  <svg
    ref="rootSvg"
    class="wordmark"
    :viewBox="isCoder ? '0 0 309 64' : '0 0 266 64'"
    fill="none"
    xmlns="http://www.w3.org/2000/svg"
    role="img"
    aria-label="KimiCoder"
  >
    <path d="M18.9795 30.8587L32.3697 41.3578C33.6793 42.3858 35.6191 43.1832 37.1551 43.4138C37.3816 43.4705 37.5552 43.5838 37.5552 43.8711V51.4034C37.5552 51.6868 37.3854 51.8607 37.0985 51.804C34.4756 51.4601 32.1961 50.6626 29.8034 49.0639L13.677 36.1649C13.4506 35.9948 13.2204 35.9948 13.0505 36.1649L7.46499 41.645C7.29516 41.8151 7.23856 41.9889 7.23856 42.2157V51.5168C7.23856 51.8002 7.06872 51.9741 6.78189 51.9741H0.456652C0.173601 51.9741 0 51.804 0 51.5168V12.4833C0 12.1999 0.169827 12.026 0.456652 12.026H6.78189C7.06495 12.026 7.23856 12.1961 7.23856 12.4833V31.0854C7.23856 31.486 7.5216 31.5994 7.80843 31.3122L27.5843 12.2528C27.7541 12.0827 27.9277 12.026 28.1541 12.026H36.6457C37.1023 12.026 37.3287 12.54 36.9891 12.8801L18.9229 30.2275C18.6965 30.4543 18.6965 30.6281 18.9795 30.8549V30.8587Z" fill="currentColor" />
    <path d="M44.5636 12.026H51.0587C51.3417 12.026 51.5153 12.1961 51.5153 12.4833V51.5168C51.5153 51.8002 51.3455 51.9741 51.0587 51.9741H44.5636C44.2805 51.9741 44.1069 51.804 44.1069 51.5168V12.4833C44.1069 12.1999 44.2768 12.026 44.5636 12.026Z" fill="currentColor" />
    <path d="M105.056 12.4833V51.5168C105.056 51.8002 104.886 51.9741 104.599 51.9741H98.274C97.991 51.9741 97.8174 51.804 97.8174 51.5168V17.3889C97.8174 17.1055 97.6475 16.9316 97.3607 16.9316H97.1909C96.9645 16.9316 96.7342 17.1017 96.6776 17.3323L88.5295 51.5735C88.4729 51.8002 88.2465 51.9741 88.0163 51.9741H75.9357C75.7092 51.9741 75.479 51.804 75.4224 51.5735L67.2743 17.3323C67.2177 17.1055 66.9913 16.9316 66.761 16.9316H66.5912C66.3082 16.9316 66.1345 17.1017 66.1345 17.3889V51.5168C66.1345 51.8002 65.9647 51.9741 65.6779 51.9741H59.3526C59.0696 51.9741 58.896 51.804 58.896 51.5168V12.4833C58.896 12.1999 59.0658 12.026 59.3526 12.026H73.1995C73.4259 12.026 73.6561 12.1961 73.7128 12.4266L81.691 46.4373C81.8042 46.8379 82.1477 46.8379 82.2609 46.4373L90.2392 12.4266C90.2958 12.1999 90.5222 12.026 90.7524 12.026H104.599C104.882 12.026 105.056 12.1961 105.056 12.4833Z" fill="currentColor" />
    <path d="M112.893 12.026H119.388C119.671 12.026 119.844 12.1961 119.844 12.4833V51.5168C119.844 51.8002 119.675 51.9741 119.388 51.9741H112.893C112.61 51.9741 112.436 51.804 112.436 51.5168V12.4833C112.436 12.1999 112.606 12.026 112.893 12.026Z" fill="currentColor" />
    <g :transform="isCoder ? 'translate(-2, 0)' : 'translate(-7, 0)'">
      <path d="M140.028 31.6769L152.018 12.8296C152.341 12.3491 152.101 12.026 151.613 12.026H147.186C146.863 12.026 146.706 12.1088 146.541 12.3491L134.551 31.4367C134.311 31.8426 134.311 32.1657 134.551 32.5634L146.541 51.651C146.698 51.8912 146.863 51.9741 147.186 51.9741H151.613C152.093 51.9741 152.341 51.651 152.018 51.1705L140.028 32.3231C139.871 32 139.871 31.9172 140.028 31.6769Z" fill="#0A7AFF" />
    </g>

    <text
      v-if="!metal"
      x="155"
      y="52"
      fill="#0A7AFF"
      :font-size="isCoder ? 54 : 40"
      font-weight="700"
      letter-spacing="-0.5"
      :textLength="isCoder ? 126 : 86"
      lengthAdjust="spacingAndGlyphs"
    >{{ isCoder ? 'Coder' : 'Code' }}</text>

    <g v-else class="coder-metal">
      <defs>
        <linearGradient
          :id="gid + '-chrome'"
          ref="chromeGrad"
          gradientUnits="userSpaceOnUse"
          x1="140"
          y1="16"
          x2="290"
          y2="50"
          spreadMethod="reflect"
        >
          <stop v-for="(s, i) in chromeStops" :key="i" :offset="s.o" :stop-color="s.c" />
        </linearGradient>
        <linearGradient
          :id="gid + '-irid'"
          ref="iridGrad"
          gradientUnits="userSpaceOnUse"
          x1="0"
          y1="0"
          :x2="IRID_X2"
          :y2="IRID_Y2"
          spreadMethod="repeat"
        >
          <stop offset="0" stop-color="rgba(147,197,253,0)" />
          <stop offset="0.42" stop-color="rgba(96,165,250,0)" />
          <stop offset="0.47" stop-color="rgba(147,197,253,0.32)" />
          <stop offset="0.51" stop-color="rgba(191,219,254,0.5)" />
          <stop offset="0.55" stop-color="rgba(96,165,250,0.28)" />
          <stop offset="0.61" stop-color="rgba(59,130,246,0)" />
          <stop offset="1" stop-color="rgba(59,130,246,0)" />
        </linearGradient>
        <radialGradient :id="gid + '-glint'" ref="glintGrad" gradientUnits="userSpaceOnUse" cx="218" cy="32" r="82">
          <stop offset="0" stop-color="rgba(191,219,254,0.42)" />
          <stop offset="0.3" stop-color="rgba(147,197,253,0.2)" />
          <stop offset="0.62" stop-color="rgba(96,165,250,0.07)" />
          <stop offset="1" stop-color="rgba(59,130,246,0)" />
        </radialGradient>
      </defs>
      <text
        x="155"
        y="52"
        :font-size="isCoder ? 54 : 40"
        font-weight="700"
        letter-spacing="-0.5"
        :textLength="isCoder ? 126 : 86"
        lengthAdjust="spacingAndGlyphs"
        :fill="'url(#' + gid + '-chrome)'"
      >{{ isCoder ? 'Coder' : 'Code' }}</text>
      <text
        x="155"
        y="52"
        :font-size="isCoder ? 54 : 40"
        font-weight="700"
        letter-spacing="-0.5"
        :textLength="isCoder ? 126 : 86"
        lengthAdjust="spacingAndGlyphs"
        :fill="'url(#' + gid + '-irid)'"
        class="cm-irid-layer"
      >{{ isCoder ? 'Coder' : 'Code' }}</text>
      <text
        x="155"
        y="52"
        :font-size="isCoder ? 54 : 40"
        font-weight="700"
        letter-spacing="-0.5"
        :textLength="isCoder ? 126 : 86"
        lengthAdjust="spacingAndGlyphs"
        :fill="'url(#' + gid + '-glint)'"
        class="cm-glint-layer"
      >{{ isCoder ? 'Coder' : 'Code' }}</text>
    </g>

    <g :transform="isCoder ? 'translate(-1, 0)' : 'translate(-41, 0)'">
      <path d="M298.377 31.6769L286.387 12.8296C286.064 12.3491 286.304 12.026 286.792 12.026H291.219C291.542 12.026 291.699 12.1088 291.865 12.3491L303.855 31.4367C304.095 31.8426 304.095 32.1657 303.855 32.5634L291.865 51.651C291.708 51.8912 291.542 51.9741 291.219 51.9741H286.792C286.313 51.9741 286.064 51.651 286.387 51.1705L298.377 32.3231C298.534 32 298.534 31.9172 298.377 31.6769Z" fill="#0A7AFF" />
    </g>
  </svg>
</template>

<style scoped>
.wordmark {
  display: block;
  width: 100%;
  height: auto;
  color: var(--color-text);
}
.coder-metal {
  filter: drop-shadow(0 1px 1.5px rgba(0, 0, 0, 0.28));
}
.cm-irid-layer {
  pointer-events: none;
}
.cm-glint-layer {
  pointer-events: none;
}
</style>
