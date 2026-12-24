<script setup lang="ts">
import { computed } from 'vue';
import type { ToolCall } from '@moonshot-ai/app-core/client/types';
import DeliveredFileCard from './DeliveredFileCard.vue';

const props = withDefaults(defineProps<{
  tool: ToolCall;
  mobile?: boolean;
  resolveFilePath?: (path: string) => { path: string; assumed: boolean } | null;
  resolveImage?: (src: string) => Promise<string>;
}>(), { mobile: false, resolveFilePath: undefined, resolveImage: undefined });

const parsed = computed<{ paths: string[]; title?: string }>(() => {
  const candidates = [props.tool.arg, props.tool.resultText ?? ''];
  for (const raw of candidates) {
    if (!raw || typeof raw !== 'string') continue;
    try {
      let obj: Record<string, unknown> | null = JSON.parse(raw) as Record<string, unknown>;
      if (obj && Array.isArray((obj as { content?: unknown[] }).content)) {
        const c = (obj as { content?: Array<{ text?: string }> }).content;
        const txt = c?.map((x) => x?.text || '').join('') || '';
        if (txt.startsWith('{')) obj = JSON.parse(txt) as Record<string, unknown>;
      }
      if (obj && typeof obj === 'object') {
        const delivered = obj.delivered;
        const out: string[] = [];
        if (Array.isArray(delivered)) {
          for (const d of delivered) {
            if (d && typeof d === 'object' && typeof (d as { path?: unknown }).path === 'string' && (d as { ok?: boolean }).ok !== false) {
              out.push((d as { path: string }).path);
            }
          }
        }
        if (typeof obj.path === 'string' && obj.path.trim()) out.push(obj.path.trim());
        if (Array.isArray(obj.paths)) {
          for (const p of obj.paths) if (typeof p === 'string' && p.trim()) out.push(p.trim());
        }
        if (out.length > 0) {
          const unique = Array.from(new Set(out));
          return { paths: unique, title: typeof obj.title === 'string' ? obj.title : undefined };
        }
      }
    } catch {
      // arg may still be streaming JSON; keep fallback
    }
  }
  return { paths: [] };
});

const isError = computed(() => props.tool.status === 'error');
</script>

<template>
  <div class="dft-wrap" :data-tool-id="tool.id">
    <div class="dft-head">
      <span class="dft-dot" :class="{ 'is-err': isError }" />
      <span class="dft-title">{{ isError ? '文件交付未完成' : tool.status === 'running' ? '正在交付文件…' : '已交付文件' }}</span>
    </div>
    <div v-if="parsed.paths.length > 0" class="dft-list">
      <DeliveredFileCard v-for="p in parsed.paths" :key="p" :path="p" :title="parsed.title" />
    </div>
    <div v-else-if="isError" class="dft-err">{{ tool.resultText || '交付工具执行失败，可在回复链接中查看文件。' }}</div>
  </div>
</template>

<style scoped>
.dft-wrap {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin: 8px 0;
  max-width: 560px;
}
.dft-head {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  font-family: var(--font-ui);
  font-size: 13px;
  font-weight: 600;
  color: var(--color-text-muted, #666);
}
.dft-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--color-success, #18a058);
}
.dft-dot.is-err {
  background: var(--color-danger, #e5484d);
}
.dft-title {
  color: var(--color-text);
}
.dft-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.dft-err {
  font-size: 12px;
  color: var(--color-text-faint, #888);
  font-family: var(--font-ui);
}
</style>
