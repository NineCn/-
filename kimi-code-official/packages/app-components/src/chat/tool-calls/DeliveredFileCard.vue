<script setup lang="ts">
import { computed, inject, onMounted, ref, watch } from 'vue';
import { panelApiKey } from '@moonshot-ai/app-client/panel';

const props = withDefaults(defineProps<{
  path: string;
  size?: number;
  title?: string;
}>(), { size: undefined, title: undefined });

const panelApi = inject(panelApiKey, undefined);
const nativeSize = ref<number | null>(null);
const nativeKind = ref<string | null>(null);
const missing = ref(false);

interface NativeBridgeShape {
  previewFileInfo?: (p: string) => string;
  openExternalFile?: (p: string) => string;
}

function bridge(): NativeBridgeShape | null {
  if (typeof window === 'undefined') return null;
  return ((window as unknown as { KimiAndroid?: NativeBridgeShape }).KimiAndroid) ?? null;
}

function refreshInfo(): void {
  const b = bridge();
  if (!b?.previewFileInfo || !props.path) return;
  try {
    const info = JSON.parse(b.previewFileInfo(props.path)) as { ok?: boolean; size?: number; kind?: string };
    if (info && info.ok) {
      nativeSize.value = typeof info.size === 'number' ? info.size : null;
      nativeKind.value = info.kind || null;
      missing.value = false;
    } else {
      missing.value = true;
    }
  } catch {
    // ignore probe failures; card still renders path & buttons
  }
}

watch(() => props.path, () => {
  nativeSize.value = null;
  nativeKind.value = null;
  missing.value = false;
  refreshInfo();
}, { immediate: true });
onMounted(refreshInfo);

const fileName = computed(() => {
  const clean = (props.path || '').split(/[?#]/)[0];
  const parts = clean.split(/[\\/]/);
  return parts[parts.length - 1] || clean;
});

const ext = computed(() => {
  const m = /\.([a-z0-9]{1,6})$/i.exec(fileName.value);
  return m ? m[1].toLowerCase() : '';
});

const extBadge = computed(() => (ext.value ? ext.value.slice(0, 4).toUpperCase() : 'FILE'));

const effectiveSize = computed<number | null>(() => {
  if (nativeSize.value !== null) return nativeSize.value;
  return typeof props.size === 'number' ? props.size : null;
});

const sizeText = computed(() => {
  const s = effectiveSize.value;
  if (s === null || !Number.isFinite(s)) return '';
  if (s >= 1024 * 1024) return `${(s / 1024 / 1024).toFixed(1)} MB`;
  if (s >= 1024) return `${(s / 1024).toFixed(1)} KB`;
  return `${s} B`;
});

const PREVIEWABLE_EXTS = new Set([
  'pdf', 'docx', 'doc', 'mp4', 'm4v', 'webm', 'mov', 'png', 'jpg', 'jpeg', 'gif', 'webp', 'bmp', 'svg',
  'md', 'txt', 'log', 'json', 'csv', 'html', 'htm', 'py', 'js', 'ts', 'kt', 'java', 'xml', 'yaml', 'yml',
]);

const previewable = computed(() =>
  nativeKind.value === 'pdf' || nativeKind.value === 'docx' || nativeKind.value === 'video' || nativeKind.value === 'image'
  || PREVIEWABLE_EXTS.has(ext.value),
);

const primaryLabel = computed(() => (previewable.value ? '打开预览' : '打开文件'));

function openPreview(): void {
  if (previewable.value && panelApi) {
    panelApi.openFile({ path: props.path });
    return;
  }
  openExternal();
}

function openExternal(): void {
  const b = bridge();
  if (b?.openExternalFile) {
    try { b.openExternalFile(props.path); return; } catch { /* fallback */ }
  }
  panelApi?.openFile({ path: props.path });
}
</script>

<template>
  <div class="dfc-card" :data-path="path">
    <div class="dfc-badge">{{ extBadge }}</div>
    <div class="dfc-info">
      <div class="dfc-name" :title="path">{{ fileName }}</div>
      <div class="dfc-meta">
        <span class="dfc-ok">{{ missing ? '路径记录' : '已交付' }}</span>
        <span v-if="sizeText"> · {{ sizeText }}</span>
        <span v-if="title"> · {{ title }}</span>
      </div>
    </div>
    <div class="dfc-actions">
      <button type="button" class="dfc-btn dfc-primary" @click.stop="openPreview">{{ primaryLabel }}</button>
      <button type="button" class="dfc-btn dfc-secondary" @click.stop="openExternal">其他应用打开</button>
    </div>
  </div>
</template>

<style scoped>
.dfc-card {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  padding: 12px;
  border-radius: 12px;
  border: 1px solid var(--color-line, rgba(0, 0, 0, 0.1));
  background: var(--color-surface-raised, var(--color-surface, #fff));
  font-family: var(--font-ui);
  color: var(--color-text);
  max-width: 100%;
}
.dfc-badge {
  flex: none;
  width: 40px;
  height: 40px;
  border-radius: 10px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: color-mix(in srgb, var(--color-accent, #1a88ff) 12%, transparent);
  color: var(--color-accent, #1a88ff);
  font-size: 11px;
  font-weight: 700;
  letter-spacing: 0.3px;
}
.dfc-info {
  flex: 1 1 120px;
  min-width: 0;
}
.dfc-name {
  font-size: 14px;
  font-weight: 600;
  line-height: 1.35;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.dfc-meta {
  margin-top: 3px;
  font-size: 12px;
  color: var(--color-text-faint, #888);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.dfc-ok {
  color: var(--color-success, #18a058);
  font-weight: 500;
}
.dfc-actions {
  flex: 1 1 100%;
  display: flex;
  gap: 8px;
  margin-top: 2px;
}
.dfc-btn {
  flex: 1;
  min-height: 34px;
  border-radius: 8px;
  border: 1px solid transparent;
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
  padding: 6px 10px;
}
.dfc-primary {
  background: var(--color-accent, #1a88ff);
  color: #fff;
}
.dfc-secondary {
  background: var(--color-well, rgba(0, 0, 0, 0.04));
  color: var(--color-text);
  border-color: var(--color-line, rgba(0, 0, 0, 0.08));
}
.dfc-btn:active {
  transform: scale(0.98);
}
</style>
