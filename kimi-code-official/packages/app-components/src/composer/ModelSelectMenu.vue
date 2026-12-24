<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue';
import { useI18n } from 'vue-i18n';
import type { AppModel } from '@moonshot-ai/app-core/api';
import type { ModelSelectMenuOption, ModelSelectMenuPayload } from '@moonshot-ai/app-core/model-select-menu';
import { commitLevel, effectiveThinkingLevel, effortLabel, modelThinkingAvailability, providerDisplayName, segmentsFor } from '@moonshot-ai/app-core/lib';
import { searchModelsForMenu } from '@moonshot-ai/app-client/lib';
import { Icon, isImeKeyEvent, Tooltip } from '@moonshot-ai/app-ui';
import ModelCapabilityInfo from './ModelCapabilityInfo.vue';
import ModelMenuOptionRow from './ModelMenuOptionRow.vue';
import ModelMenuScrollThumb from './ModelMenuScrollThumb.vue';
import './model-menu-caption.css';
import { useModelProvider } from '@moonshot-ai/app-client/composables';
import { configStore } from '@moonshot-ai/app-client/stores';
import { contextOptionsFor, defaultContextSizeFor, formatContextOptionLabel, isLocalProviderId, type ContextOption } from '@moonshot-ai/app-core/lib';
import { highlightSearchText, supportsThinkingSubmenu, trackRowElement, type ModelSelectMenuEmits } from './modelMenuShared';
import { cancelMenuPageSpring, startMenuPageSpring } from './springCardTransition';
import { useModelMenuScrollbar } from './useModelMenuScrollbar';
import {
  MODEL_MENU_FLYOUT_WIDTH,
  MODEL_MENU_ROW_HEIGHT,
  MODEL_MENU_WIDTH,
  SEARCH_MENU_MAX_ITEMS,
  computeAnchoredFlyoutPosition,
} from './modelMenuLayout';

type SubmenuState =
  | { kind: 'provider'; triggerKey: string }
  | { kind: 'effort'; triggerKey: string }
  | { kind: 'search-effort'; triggerKey: string; model: AppModel };

interface NavRow {
  key: string;
  kind: 'model' | 'provider' | 'effort' | 'option';
  model?: AppModel;
  option?: ModelSelectMenuOption;
  disabled?: boolean;
  hasSubmenu: boolean;
}

const props = defineProps<{
  payload: ModelSelectMenuPayload;
  maxHeight: number;
  hostFrame?: { x: number; y: number; viewportWidth: number; viewportHeight: number };
}>();

const emit = defineEmits<ModelSelectMenuEmits>();

const { t, locale } = useI18n();

const rootEl = ref<HTMLElement>();
const searchInputEl = ref<HTMLInputElement>();
const flyoutEl = ref<HTMLElement>();
const mqmBodyEl = ref<HTMLElement | null>(null);
const providerScrollEl = ref<HTMLElement | null>(null);
const resultsScrollEl = ref<HTMLElement | null>(null);
const recentScrollEl = ref<HTMLElement | null>(null);
const subScrollEl = ref<HTMLElement | null>(null);
const rowElements = new Map<string, HTMLElement>();
const query = ref('');
const activeKey = ref('');
const submenu = ref<SubmenuState | null>(null);
const submenuIndex = ref(0);
const hoverModel = ref<{ key: string; model: AppModel } | null>(null);
const flyoutStyle = ref<Record<string, string>>({});
const compactFlyout = computed(() => typeof window !== 'undefined' && window.innerWidth <= 820);
let hoverTimer: ReturnType<typeof setTimeout> | undefined;
let submenuTimer: ReturnType<typeof setTimeout> | undefined;

const searching = computed(() => query.value.trim().length > 0);
const tightViewport = computed(() => props.maxHeight < 300);
const mainScrollEl = computed(() =>
  searching.value ? resultsScrollEl.value : tightViewport.value ? mqmBodyEl.value : providerScrollEl.value,
);
const mainScrollbar = useModelMenuScrollbar(mainScrollEl);
const recentScrollbar = useModelMenuScrollbar(recentScrollEl);
const subScrollbar = useModelMenuScrollbar(subScrollEl);
const currentModel = computed(() => props.payload.models.find((model) => model.id === props.payload.currentModelId));
const currentAvailability = computed(() => modelThinkingAvailability(currentModel.value));
const currentSegments = computed(() => segmentsFor(currentModel.value));
const currentEffortValue = computed(() => effectiveThinkingLevel(currentModel.value, props.payload.currentEffort));
const effortExpandable = computed(
  () => currentAvailability.value !== 'unsupported' && currentSegments.value.length > 1,
);
const effortValueLabel = computed(() => {
  if (currentAvailability.value === 'unsupported') return t('status.thinkingUnsupported');
  return effortLabel(currentSegments.value.includes(currentEffortValue.value) ? currentEffortValue.value : currentSegments.value[0] ?? 'off');
});

const isEmptyCatalog = computed(() => props.payload.models.length === 0);
const manageApiLabel = computed(() =>
  isEmptyCatalog.value
    ? locale.value.startsWith('zh') ? '＋ 选择 / 添加模型' : '+ Choose / add a model'
    : locale.value.startsWith('zh') ? '添加 / 管理模型 API' : 'Add / manage model APIs',
);
const emptyHintLabel = computed(() =>
  locale.value.startsWith('zh')
    ? '还没有已保存的模型，点击下方按钮选择厂商并填入 API Key 后，就能在这里切换模型。'
    : 'No models saved yet. Add a provider API Key below, then switch models here.',
);

function openApiModelsConfig(): void {
  closeSubmenu();
  emit('dismiss');
  window.dispatchEvent(new CustomEvent('kimi:open-api-models'));
}

const mpForContext = useModelProvider();
const contextSubmenuOpen = ref(false);
const contextSaving = ref(false);
const CTX_VARIANT_MARK = '__kc_ctx_';
function isCtxVariantId(id: string): boolean {
  return typeof id === 'string' && id.includes(CTX_VARIANT_MARK);
}
const recentMenuModels = computed(() => props.payload.recentModels.filter((model) => !isCtxVariantId(model.id)));
const providerMenuModels = computed(() => props.payload.providerModels.filter((model) => !isCtxVariantId(model.id)));
const providerBaseUrls = ref<Record<string, string>>({});

onMounted(() => {
  void (async () => {
    try {
      const res = await fetch('/api/v1/config', { cache: 'no-store' });
      const json = (await res.json()) as { data?: { providers?: Record<string, { base_url?: string }> } };
      const map: Record<string, string> = {};
      for (const [id, p] of Object.entries(json.data?.providers ?? {})) {
        if (p && typeof p.base_url === 'string') map[id] = p.base_url;
      }
      providerBaseUrls.value = map;
    } catch {}
  })();
});

watch(submenu, (val) => {
  if (val !== null) contextSubmenuOpen.value = false;
});

const contextIsLocal = computed(() => isLocalProviderId(currentModel.value?.provider));
const contextChoices = computed(() => contextOptionsFor(contextIsLocal.value));
const contextRowLabel = computed(() => (locale.value.startsWith('zh') ? '上下文' : 'Context'));
const currentContextLabel = computed(() => {
  const cur = currentModel.value?.maxContextSize ?? defaultContextSizeFor(contextIsLocal.value);
  return formatContextOptionLabel(cur, contextIsLocal.value);
});
const contextHintText = computed(() =>
  contextIsLocal.value
    ? locale.value.startsWith('zh') ? '本机部署模型可选 128k 及以下上下文' : 'On-device models support up to 128k context'
    : locale.value.startsWith('zh') ? '普通模型可选 1M / 512k / 256k 上下文' : 'Cloud models: 1M / 512k / 256k context',
);

function contextOptionActive(val: number): boolean {
  const cur = currentModel.value?.maxContextSize ?? defaultContextSizeFor(contextIsLocal.value);
  return cur === val || currentContextLabel.value === formatContextOptionLabel(val, contextIsLocal.value);
}

async function chooseContextOption(opt: ContextOption): Promise<void> {
  const m = currentModel.value;
  if (!m || contextSaving.value) return;
  contextSaving.value = true;
  try {
    const baseAlias = m.id.replace(/__kc_ctx_\d+$/, '');
    const res = await fetch('/api/v1/config', { cache: 'no-store' });
    const json = (await res.json()) as { data?: { models?: Record<string, Record<string, unknown>> } };
    const baseEntry = json.data?.models?.[baseAlias] ?? json.data?.models?.[m.id] ?? {
      provider: m.provider,
      model: m.model,
      maxContextSize: m.maxContextSize,
    };
    const cleanName = (baseEntry['displayName'] as string | undefined) || m.displayName || m.model || baseAlias;
    // Copy only model-schema fields (exclude server-injected has_api_key etc.)
    const patched: Record<string, unknown> = {};
    const keys = ['provider', 'model', 'name', 'maxInputSize', 'capabilities', 'supportEfforts', 'defaultEffort', 'offEffort', 'adaptiveThinking', 'protocol', 'reasoningKey', 'betaApi', 'aliases', 'upgrade'];
    for (const k of keys) {
      if (baseEntry[k] !== undefined) patched[k] = baseEntry[k];
    }
    patched.provider = (baseEntry['provider'] as string) || m.provider;
    patched.model = (baseEntry['model'] as string) || m.model;
    patched.displayName = cleanName;
    patched.maxContextSize = opt.value;
    const curOut = baseEntry['maxOutputSize'];
    if (typeof curOut === 'number') {
      patched['maxOutputSize'] = curOut > opt.value / 2 ? Math.max(1024, Math.floor(opt.value / 2)) : curOut;
    }
    const variantAlias = `${baseAlias}${CTX_VARIANT_MARK}${opt.value}`;
    const pr = await fetch('/api/v1/config', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ models: { [variantAlias]: patched } }),
    });
    const pj = (await pr.json()) as { code?: number };
    if (pr.ok && (pj.code === undefined || pj.code === 0)) {
      await mpForContext.loadModels();
      await mpForContext.setModel(variantAlias);
      await configStore().loadConfig();
      contextSubmenuOpen.value = false;
      // Close via dismiss path: sets discardMenuDraftOnClose=true so closing menu never
      // commits menuDraftModelId or saves variant alias into global default_model.
      emit('dismiss');
    }
  } catch (e) {
    console.warn('[context] update failed', e);
  } finally {
    contextSaving.value = false;
  }
}

function providerLabel(providerId: string): string {
  return props.payload.providers.find((provider) => provider.id === providerId)?.label ?? providerDisplayName(providerId, t);
}

const topOptions = computed(() => (props.payload.options ?? []).filter((option) => option.placement === 'top'));
const actionOptions = computed(() => (props.payload.options ?? []).filter((option) => option.placement === 'actions'));

function optionRow(option: ModelSelectMenuOption): NavRow {
  return { key: `option:${option.id}`, kind: 'option', option, disabled: option.disabled === true, hasSubmenu: false };
}

function optionRowBindings(option: ModelSelectMenuOption): Record<string, unknown> {
  const row = optionRow(option);
  return {
    class: ['mqm-row', { 'mqm-row--two-line': option.description !== undefined, 'is-active': activeKey.value === row.key, 'is-disabled': row.disabled }],
    role: option.selected === undefined ? 'menuitem' : 'menuitemradio',
    'aria-checked': option.selected,
    'aria-disabled': row.disabled,
    'data-row-key': row.key,
    onMouseenter: () => onRowEnter(row),
    onMouseleave: onRowLeave,
    onClick: () => onRowClick(row),
  };
}

const searchResults = computed(() =>
  searchModelsForMenu(props.payload.models.filter((model) => !isCtxVariantId(model.id)), query.value, providerLabel).slice(0, SEARCH_MENU_MAX_ITEMS),
);

const navRows = computed<NavRow[]>(() => {
  if (searching.value) {
    return searchResults.value.map((entry) => ({
      key: `search:${entry.model.id}`,
      kind: 'model',
      model: entry.model,
      hasSubmenu: supportsThinkingSubmenu(entry.model),
    }));
  }
  const rows: NavRow[] = topOptions.value.map(optionRow);
  for (const model of recentMenuModels.value) {
    rows.push({ key: `recent:${model.id}`, kind: 'model', model, hasSubmenu: false });
  }
  for (const model of providerMenuModels.value) {
    rows.push({ key: `provider:${model.id}`, kind: 'model', model, hasSubmenu: false });
  }
  if (props.payload.providers.length > 0) {
    rows.push({ key: 'action:provider', kind: 'provider', hasSubmenu: true });
  }
  rows.push({
    key: 'action:effort',
    kind: 'effort',
    disabled: !effortExpandable.value,
    hasSubmenu: effortExpandable.value,
  });
  rows.push(...actionOptions.value.map(optionRow));
  return rows;
});

const activeSubmenuModel = computed(() => (submenu.value?.kind === 'search-effort' ? submenu.value.model : undefined));
const activeSubmenuSegments = computed(() => {
  if (submenu.value?.kind === 'effort') return currentSegments.value;
  if (submenu.value?.kind === 'search-effort') return segmentsFor(submenu.value.model);
  return [];
});
const submenuOptionsCount = computed(() => {
  if (submenu.value?.kind === 'provider') return props.payload.providers.length;
  return activeSubmenuSegments.value.length;
});
const thinkingDescription = computed(() => {
  if (submenu.value?.kind === 'effort') {
    const highlighted = activeSubmenuSegments.value[submenuIndex.value];
    if (highlighted !== undefined) {
      const cloud = props.payload.effortDescriptions?.[highlighted];
      if (cloud !== undefined) return cloud;
    }
  }
  return t('status.thinkingDesc');
});

function setRowElement(key: string): (el: unknown) => void {
  return trackRowElement(rowElements, key);
}

function clearHoverTimer(): void {
  if (hoverTimer !== undefined) clearTimeout(hoverTimer);
  hoverTimer = undefined;
}

function clearSubmenuTimer(): void {
  if (submenuTimer !== undefined) clearTimeout(submenuTimer);
  submenuTimer = undefined;
}

function hideHoverCard(): void {
  clearHoverTimer();
  hoverModel.value = null;
}

function scheduleHoverCard(key: string, model: AppModel): void {
  clearHoverTimer();
  hoverModel.value = null;
  hoverTimer = setTimeout(() => {
    if (submenu.value === null && activeKey.value === key) {
      hoverModel.value = { key, model };
    }
  }, 500);
}

function openSubmenu(next: SubmenuState): void {
  clearSubmenuTimer();
  hideHoverCard();
  const changed = submenu.value?.kind !== next.kind || submenu.value.triggerKey !== next.triggerKey;
  if (!changed) return;
  submenu.value = next;
  if (next.kind === 'effort') {
    const currentIndex = currentSegments.value.indexOf(currentEffortValue.value);
    submenuIndex.value = currentIndex >= 0 ? currentIndex : 0;
  } else if (next.kind === 'provider') {
    const currentIndex = props.payload.providers.findIndex((provider) => provider.id === props.payload.activeProvider);
    submenuIndex.value = currentIndex >= 0 ? currentIndex : 0;
  } else {
    submenuIndex.value = 0;
  }
}

function closeSubmenu(): void {
  clearSubmenuTimer();
  submenu.value = null;
}

function onRowEnter(row: NavRow): void {
  activeKey.value = row.key;
  clearSubmenuTimer();
  hideHoverCard();
  if (row.disabled) {
    closeSubmenu();
    return;
  }
  if (row.kind === 'provider') {
    submenuTimer = setTimeout(() => openSubmenu({ kind: 'provider', triggerKey: row.key }), 80);
    return;
  }
  if (row.kind === 'effort' && row.hasSubmenu) {
    submenuTimer = setTimeout(() => openSubmenu({ kind: 'effort', triggerKey: row.key }), 80);
    return;
  }
  if (row.model !== undefined && searching.value && row.hasSubmenu) {
    const model = row.model;
    submenuTimer = setTimeout(() => openSubmenu({ kind: 'search-effort', triggerKey: row.key, model }), 80);
    return;
  }
  closeSubmenu();
  if (row.model !== undefined) scheduleHoverCard(row.key, row.model);
}

function onRowLeave(): void {
  clearSubmenuTimer();
  hideHoverCard();
}

function onRowClick(row: NavRow): void {
  if (row.disabled) return;
  activeKey.value = row.key;
  hideHoverCard();
  if (row.kind === 'provider') {
    if (submenu.value?.kind === 'provider') closeSubmenu();
    else openSubmenu({ kind: 'provider', triggerKey: row.key });
    return;
  }
  if (row.kind === 'effort') {
    if (submenu.value?.kind === 'effort') closeSubmenu();
    else openSubmenu({ kind: 'effort', triggerKey: row.key });
    return;
  }
  if (row.option !== undefined) {
    emit('action', { type: 'select-option', optionId: row.option.id });
    return;
  }
  if (row.model === undefined) return;
  if (searching.value) {
    if (row.hasSubmenu) openSubmenu({ kind: 'search-effort', triggerKey: row.key, model: row.model });
    else selectSearchedModel(row.model);
    return;
  }
  emit('action', { type: 'select-model', modelId: row.model.id });
}

function chooseProvider(providerId: string): void {
  const index = props.payload.providers.findIndex((provider) => provider.id === providerId);
  if (index >= 0) submenuIndex.value = index;
  emit('action', { type: 'select-provider', providerId });
}

function selectSearchedModel(model: AppModel, effort?: string): void {
  closeSubmenu();
  hideHoverCard();
  query.value = '';
  void nextTick(() => {
    const providerKey = `provider:${model.id}`;
    const recentKey = `recent:${model.id}`;
    if (rowElements.has(providerKey)) {
      activeKey.value = providerKey;
      rowElements.get(providerKey)?.scrollIntoView({ block: 'nearest' });
    } else if (rowElements.has(recentKey)) {
      activeKey.value = recentKey;
    }
  });
  emit('action', { type: 'select-model', modelId: model.id, ...(effort === undefined ? {} : { effort }), fromSearch: true });
}

function chooseSubmenuEffort(segment: string): void {
  const current = submenu.value;
  if (current?.kind === 'search-effort') {
    selectSearchedModel(current.model, commitLevel(current.model, segment));
    return;
  }
  const index = activeSubmenuSegments.value.indexOf(segment);
  if (index >= 0) submenuIndex.value = index;
  emit('action', { type: 'select-effort', effort: segment });
}

function moveActive(delta: number): void {
  const rows = navRows.value.filter((row) => !row.disabled);
  if (rows.length === 0) return;
  hideHoverCard();
  const index = rows.findIndex((row) => row.key === activeKey.value);
  const nextIndex = index === -1 ? (delta > 0 ? 0 : rows.length - 1) : (index + delta + rows.length) % rows.length;
  const next = rows[nextIndex]!;
  activeKey.value = next.key;
  if (submenu.value !== null) {
    if (next.kind === 'provider') openSubmenu({ kind: 'provider', triggerKey: next.key });
    else if (next.kind === 'effort' && next.hasSubmenu) openSubmenu({ kind: 'effort', triggerKey: next.key });
    else if (next.model !== undefined && searching.value && next.hasSubmenu) {
      openSubmenu({ kind: 'search-effort', triggerKey: next.key, model: next.model });
    } else closeSubmenu();
  }
  void nextTick(() => {
    rowElements.get(next.key)?.scrollIntoView({ block: 'nearest' });
  });
}

function activateCurrentRow(): void {
  const row = navRows.value.find((candidate) => candidate.key === activeKey.value) ?? navRows.value.find((candidate) => !candidate.disabled);
  if (row !== undefined) onRowClick(row);
}

function onKeydown(event: KeyboardEvent): void {
  if (isImeKeyEvent(event)) return;
  if (event.key === 'Escape') {
    event.preventDefault();
    event.stopPropagation();
    if (submenu.value !== null) closeSubmenu();
    else emit('dismiss');
    return;
  }
  if (submenu.value !== null) {
    if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
      event.preventDefault();
      const count = submenuOptionsCount.value;
      if (count > 0) submenuIndex.value = (submenuIndex.value + (event.key === 'ArrowDown' ? 1 : -1) + count) % count;
      return;
    }
    if (event.key === 'ArrowLeft') {
      event.preventDefault();
      closeSubmenu();
      return;
    }
    if (event.key === 'Enter') {
      event.preventDefault();
      const current = submenu.value;
      if (current.kind === 'provider') {
        const provider = props.payload.providers[submenuIndex.value];
        if (provider !== undefined) chooseProvider(provider.id);
      } else {
        const segment = activeSubmenuSegments.value[submenuIndex.value];
        if (segment !== undefined) chooseSubmenuEffort(segment);
      }
      return;
    }
  }
  if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
    event.preventDefault();
    moveActive(event.key === 'ArrowDown' ? 1 : -1);
    return;
  }
  if (event.key === 'ArrowRight') {
    const row = navRows.value.find((candidate) => candidate.key === activeKey.value);
    if (row?.hasSubmenu && !row.disabled) {
      event.preventDefault();
      onRowClick(row);
    }
    return;
  }
  if (event.key === 'Enter') {
    event.preventDefault();
    activateCurrentRow();
    return;
  }
  if (
    event.key.length === 1 &&
    !event.metaKey &&
    !event.ctrlKey &&
    !event.altKey &&
    document.activeElement !== searchInputEl.value
  ) {
    searchInputEl.value?.focus();
  }
}

function syncFlyoutPosition(): void {
  const triggerKey = submenu.value?.triggerKey ?? hoverModel.value?.key;
  const menu = rootEl.value;
  const flyout = flyoutEl.value;
  if (triggerKey === undefined || menu === undefined || flyout === undefined) return;
  const trigger = rowElements.get(triggerKey);
  if (trigger === undefined) return;
  const menuRect = menu.getBoundingClientRect();
  const triggerRect = trigger.getBoundingClientRect();
  const flyoutRect = flyout.getBoundingClientRect();
  const firstOption = submenu.value !== null ? flyout.querySelector<HTMLElement>('[data-first-option]') : null;
  const firstOptionOffset = firstOption?.offsetTop ?? 0;
  const frame = props.hostFrame;
  const position = computeAnchoredFlyoutPosition({
    menuLeft: frame?.x ?? menuRect.left,
    menuTop: frame?.y ?? menuRect.top,
    menuWidth: menuRect.width || MODEL_MENU_WIDTH,
    triggerTop: triggerRect.top - menuRect.top,
    triggerHeight: triggerRect.height || MODEL_MENU_ROW_HEIGHT,
    flyoutWidth: flyoutRect.width || MODEL_MENU_FLYOUT_WIDTH,
    flyoutHeight: flyoutRect.height,
    firstOptionOffset,
    viewportWidth: frame?.viewportWidth ?? window.innerWidth,
    viewportHeight: frame?.viewportHeight ?? window.innerHeight,
  });
  flyoutStyle.value = {
    top: `${Math.round(position.top * 100) / 100}px`,
    ...(position.side === 'right' ? { left: 'calc(100% + 4px)', right: 'auto' } : { right: 'calc(100% + 4px)', left: 'auto' }),
  };
}

watch([submenu, hoverModel], () => {
  flyoutStyle.value = { visibility: 'hidden' };
  void nextTick(syncFlyoutPosition);
});

watch(
  [() => props.hostFrame, () => props.payload.providerModels, () => props.payload.recentModels, () => props.maxHeight, searchResults],
  () => {
    if (submenu.value === null && hoverModel.value === null) return;
    syncFlyoutPosition();
  },
  { flush: 'post' },
);

let pageSpringPending = false;
let pendingPageNext = 'main';

watch(
  () => {
    if (submenu.value !== null) return `flyout:${submenu.value.kind}`;
    if (contextSubmenuOpen.value) return 'context';
    return 'main';
  },
  (nextPage, prevPage) => {
    if (prevPage === undefined || nextPage === prevPage) return;
    const prevH = rootEl.value?.offsetHeight ?? 0;
    pendingPageNext = nextPage;
    if (pageSpringPending) return;
    pageSpringPending = true;
    void nextTick(() => {
      pageSpringPending = false;
      const root = rootEl.value;
      if (!root || !root.isConnected) return;
      if (window.innerWidth > 820) return;
      const targetPage = pendingPageNext;
      const direction: 'forward' | 'back' = targetPage === 'main' ? 'back' : 'forward';
      let targets: HTMLElement[];
      if (direction === 'forward') {
        const flyout = root.querySelector<HTMLElement>('.mqm-flyout:not(.mqm-hover-card)');
        targets = flyout ? [flyout] : [];
      } else {
        targets = Array.from(root.children).filter((el): el is HTMLElement =>
          el instanceof HTMLElement &&
          !el.classList.contains('mqm-flyout') &&
          getComputedStyle(el).position !== 'absolute' &&
          getComputedStyle(el).display !== 'none',
        );
      }
      startMenuPageSpring(root, direction, prevH, targets);
    });
  },
);

watch(
  [rootEl, flyoutEl],
  ([menu, flyout], _, onCleanup) => {
    if (typeof ResizeObserver === 'undefined') return;
    const observer = new ResizeObserver(() => {
      if (submenu.value !== null || hoverModel.value !== null) syncFlyoutPosition();
    });
    if (menu) observer.observe(menu);
    if (flyout) observer.observe(flyout);
    onCleanup(() => observer.disconnect());
  },
  { flush: 'post' },
);

watch(query, () => {
  closeSubmenu();
  hideHoverCard();
  activeKey.value = navRows.value[0]?.key ?? '';
});

watch([() => props.payload.providerModels, searchResults, submenu, tightViewport], () => {
  void nextTick(() => {
    mainScrollbar.sync();
    recentScrollbar.sync();
    subScrollbar.sync();
  });
});

function onMainScroll(): void {
  hideHoverCard();
  mainScrollbar.onScroll();
}

onMounted(() => {
  const current = navRows.value.find(
    (row) => row.key === `provider:${props.payload.currentModelId}` || row.key === `recent:${props.payload.currentModelId}`,
  );
  activeKey.value = (current ?? navRows.value.find((row) => !row.disabled))?.key ?? '';
});

onUnmounted(() => {
  clearHoverTimer();
  clearSubmenuTimer();
  cancelMenuPageSpring();
});

defineExpose({
  el: rootEl,
  focusSearch: () => searchInputEl.value?.focus(),
});
</script>

<template>
  <div
    ref="rootEl"
    class="mqm"
    role="menu"
    aria-orientation="vertical"
    :style="{ maxHeight: `${props.maxHeight}px` }"
    tabindex="-1"
    @keydown="onKeydown"
  >
    <template v-if="searching">
      <div v-if="searchResults.length > 0" class="mqm-label model-menu-caption">{{ t('status.searchResults') }}</div>
      <div
        ref="resultsScrollEl"
        class="mqm-scroll mqm-results-scroll"
        :style="{ maskImage: mainScrollbar.maskImage.value }"
        @scroll="onMainScroll"
        @mouseenter="mainScrollbar.onListMouseEnter"
        @mouseleave="mainScrollbar.onListMouseLeave"
      >
        <template v-if="searchResults.length > 0">
          <div
            v-for="entry in searchResults"
            :key="entry.model.id"
            :ref="setRowElement(`search:${entry.model.id}`)"
            class="mqm-row mqm-row--two-line"
            :class="{ 'is-active': activeKey === `search:${entry.model.id}` }"
            role="menuitem"
            :data-row-key="`search:${entry.model.id}`"
            @mouseenter="onRowEnter({ key: `search:${entry.model.id}`, kind: 'model', model: entry.model, hasSubmenu: supportsThinkingSubmenu(entry.model) })"
            @mouseleave="onRowLeave"
            @click="onRowClick({ key: `search:${entry.model.id}`, kind: 'model', model: entry.model, hasSubmenu: supportsThinkingSubmenu(entry.model) })"
          >
            <span class="mqm-two-line-text">
              <span class="mqm-name">
                <template v-for="(part, index) in highlightSearchText(entry.modelName, entry.modelRanges)" :key="index"><span v-if="part.matched" class="mqm-match">{{ part.text }}</span><template v-else>{{ part.text }}</template></template>
              </span>
              <span class="mqm-provider model-menu-caption">
                <template v-for="(part, index) in highlightSearchText(entry.providerName, entry.providerRanges)" :key="index"><span v-if="part.matched" class="mqm-match">{{ part.text }}</span><template v-else>{{ part.text }}</template></template>
              </span>
            </span>
            <Icon v-if="supportsThinkingSubmenu(entry.model)" name="chevron-right" size="sm" class="mqm-trailing-icon" />
          </div>
        </template>
        <div v-else class="mqm-row mqm-empty" role="note">{{ t('status.noMatchingModels') }}</div>
      </div>
    </template>

    <div
      v-else
      ref="mqmBodyEl"
      class="mqm-body"
      :class="{ 'is-fluid': tightViewport }"
      :style="tightViewport ? { maskImage: mainScrollbar.maskImage.value } : undefined"
      @scroll="tightViewport ? onMainScroll() : undefined"
      @mouseenter="tightViewport ? mainScrollbar.onListMouseEnter() : undefined"
      @mouseleave="tightViewport ? mainScrollbar.onListMouseLeave() : undefined"
    >
      <div v-if="isEmptyCatalog" class="mqm-empty-box">{{ emptyHintLabel }}</div>

      <template v-if="topOptions.length > 0">
        <div class="mqm-options">
          <ModelMenuOptionRow v-for="option in topOptions" :key="option.id" :ref="setRowElement(`option:${option.id}`)" :option="option" variant="menu" v-bind="optionRowBindings(option)" />
        </div>
        <div class="mqm-divider" />
      </template>

      <template v-if="recentMenuModels.length > 0">
        <div class="mqm-label model-menu-caption">{{ t('status.recentModels') }}</div>
        <div
          ref="recentScrollEl"
          class="mqm-scroll mqm-recent-scroll"
          :style="!tightViewport ? { maskImage: recentScrollbar.maskImage.value } : undefined"
          @scroll="recentScrollbar.onScroll"
          @mouseenter="recentScrollbar.onListMouseEnter"
          @mouseleave="recentScrollbar.onListMouseLeave"
        >
          <div
            v-for="model in recentMenuModels"
            :key="`recent:${model.id}`"
            :ref="setRowElement(`recent:${model.id}`)"
            class="mqm-row mqm-row--two-line"
            :class="{ 'is-active': activeKey === `recent:${model.id}` }"
            role="menuitemradio"
            :aria-checked="model.id === props.payload.currentModelId"
            :data-row-key="`recent:${model.id}`"
            @mouseenter="onRowEnter({ key: `recent:${model.id}`, kind: 'model', model, hasSubmenu: false })"
            @mouseleave="onRowLeave"
            @click="onRowClick({ key: `recent:${model.id}`, kind: 'model', model, hasSubmenu: false })"
          >
            <span class="mqm-two-line-text">
              <span class="mqm-name">{{ model.displayName ?? model.model }}</span>
              <span class="mqm-provider model-menu-caption">{{ providerLabel(model.provider) }}</span>
            </span>
            <Icon v-if="model.id === props.payload.currentModelId" name="check" size="sm" class="mqm-trailing-icon" />
          </div>
        </div>
        <div class="mqm-divider" />
      </template>

      <template v-if="providerMenuModels.length > 0 || props.payload.activeProvider">
        <div class="mqm-label model-menu-caption">
          <Tooltip :text="props.payload.activeProviderLabel">
            <span class="mqm-label-text">{{ props.payload.activeProviderLabel }}</span>
          </Tooltip>
        </div>
        <div
          ref="providerScrollEl"
          class="mqm-scroll mqm-provider-scroll"
          :style="!tightViewport ? { maskImage: mainScrollbar.maskImage.value } : undefined"
          @scroll="!tightViewport ? onMainScroll() : undefined"
          @mouseenter="!tightViewport ? mainScrollbar.onListMouseEnter() : undefined"
          @mouseleave="!tightViewport ? mainScrollbar.onListMouseLeave() : undefined"
        >
          <div
            v-for="model in providerMenuModels"
            :key="`provider:${model.id}`"
            :ref="setRowElement(`provider:${model.id}`)"
            class="mqm-row"
            :class="{ 'is-active': activeKey === `provider:${model.id}` }"
            role="menuitemradio"
            :aria-checked="model.id === props.payload.currentModelId"
            :data-row-key="`provider:${model.id}`"
            @mouseenter="onRowEnter({ key: `provider:${model.id}`, kind: 'model', model, hasSubmenu: false })"
            @mouseleave="onRowLeave"
            @click="onRowClick({ key: `provider:${model.id}`, kind: 'model', model, hasSubmenu: false })"
          >
            <span class="mqm-name">{{ model.displayName ?? model.model }}</span>
            <Icon v-if="model.id === props.payload.currentModelId" name="check" size="sm" class="mqm-trailing-icon" />
          </div>
        </div>
      </template>
    </div>

    <template v-if="!searching">
      <div v-if="!isEmptyCatalog" class="mqm-divider" />

      <div class="mqm-actions">
        <div
          v-if="props.payload.providers.length > 0"
          :ref="setRowElement('action:provider')"
          class="mqm-row"
          :class="{ 'is-active': activeKey === 'action:provider' }"
          role="menuitem"
          aria-haspopup="menu"
          :aria-expanded="submenu?.kind === 'provider'"
          data-row-key="action:provider"
          @mouseenter="onRowEnter({ key: 'action:provider', kind: 'provider', hasSubmenu: true })"
          @mouseleave="onRowLeave"
          @click="onRowClick({ key: 'action:provider', kind: 'provider', hasSubmenu: true })"
        >
          <span class="mqm-action-label">{{ t('status.switchProvider') }}</span>
          <Tooltip :text="props.payload.activeProviderLabel">
            <span class="mqm-action-value">{{ props.payload.activeProviderLabel }}</span>
          </Tooltip>
          <Icon name="chevron-right" size="sm" class="mqm-trailing-icon" />
        </div>
        <div
          v-if="!isEmptyCatalog && currentModel"
          class="mqm-row mqm-context-row"
          :class="{ 'is-active': contextSubmenuOpen }"
          role="menuitem"
          data-row-key="action:context"
          @click.stop="contextSubmenuOpen = !contextSubmenuOpen"
        >
          <span class="mqm-action-label">{{ contextRowLabel }}</span>
          <span class="mqm-action-value">{{ currentContextLabel }}</span>
          <Icon name="chevron-right" size="sm" class="mqm-trailing-icon" />
        </div>

        <div
          v-if="!isEmptyCatalog"
          :ref="setRowElement('action:effort')"
          class="mqm-row"
          :class="{ 'is-active': activeKey === 'action:effort', 'is-disabled': !effortExpandable }"
          role="menuitem"
          :aria-haspopup="effortExpandable ? 'menu' : undefined"
          :aria-expanded="effortExpandable ? submenu?.kind === 'effort' : undefined"
          :aria-disabled="!effortExpandable"
          data-row-key="action:effort"
          @mouseenter="onRowEnter({ key: 'action:effort', kind: 'effort', disabled: !effortExpandable, hasSubmenu: effortExpandable })"
          @mouseleave="onRowLeave"
          @click="onRowClick({ key: 'action:effort', kind: 'effort', disabled: !effortExpandable, hasSubmenu: effortExpandable })"
        >
          <span class="mqm-action-label">{{ t('status.statusThinking') }}</span>
          <span class="mqm-action-value">{{ effortValueLabel }}</span>
          <Icon v-if="effortExpandable" name="chevron-right" size="sm" class="mqm-trailing-icon" />
        </div>
        <ModelMenuOptionRow v-for="option in actionOptions" :key="option.id" :ref="setRowElement(`option:${option.id}`)" :option="option" variant="menu" v-bind="optionRowBindings(option)" />
        <div
          v-if="compactFlyout || isEmptyCatalog"
          class="mqm-row mqm-manage-api"
          role="menuitem"
          data-row-key="action:manage-api"
          @click.stop="openApiModelsConfig"
        >
          <Icon name="plus" size="sm" class="mqm-trailing-icon" />
          <span class="mqm-action-label">{{ manageApiLabel }}</span>
          <Icon name="chevron-right" size="sm" class="mqm-trailing-icon" />
        </div>
      </div>
    </template>

    <template v-if="!isEmptyCatalog">
    <div class="mqm-divider" />

    <div class="mqm-search">
      <Icon name="search" size="md" class="mqm-search__icon" />
      <input
        ref="searchInputEl"
        v-model="query"
        class="mqm-search__input"
        type="text"
        autocomplete="off"
        spellcheck="false"
        :placeholder="t('status.searchModels')"
        :aria-label="t('status.searchModels')"
      />
    </div>
    </template>

    <ModelMenuScrollThumb v-if="!searching && !tightViewport" :scrollbar="recentScrollbar" />
    <ModelMenuScrollThumb :scrollbar="mainScrollbar" />

    <div
      v-if="submenu !== null"
      ref="flyoutEl"
      class="mqm-flyout"
      role="menu"
      :style="flyoutStyle"
      @mouseenter="clearSubmenuTimer"
    >
      <div v-if="compactFlyout" class="mqm-flyout-back-row">
        <button type="button" class="mqm-flyout-back-btn" @click.stop="closeSubmenu">
          ‹ 返回
        </button>
      </div>
      <template v-if="submenu.kind === 'provider'">
        <div class="mqm-label model-menu-caption">{{ t('status.providerLabel') }}</div>
        <div
          ref="subScrollEl"
          class="mqm-submenu-scroll"
          :style="{ maskImage: subScrollbar.maskImage.value }"
          @scroll="subScrollbar.onScroll"
          @mouseenter="subScrollbar.onListMouseEnter"
          @mouseleave="subScrollbar.onListMouseLeave"
        >
          <div
            v-for="(provider, index) in props.payload.providers"
            :key="provider.id"
            class="mqm-row"
            :class="{ 'is-active': submenuIndex === index }"
            role="menuitemradio"
            :aria-checked="provider.id === props.payload.activeProvider"
            :data-first-option="index === 0 ? '' : undefined"
            @mouseenter="submenuIndex = index"
            @click="chooseProvider(provider.id)"
          >
            <Tooltip :text="provider.label">
              <span class="mqm-solo-name">{{ provider.label }}</span>
            </Tooltip>
            <Icon v-if="provider.id === props.payload.activeProvider" name="check" size="sm" class="mqm-trailing-icon" />
          </div>
        </div>
      </template>

      <template v-else-if="submenu.kind === 'effort'">
        <div class="mqm-thinking-desc">{{ thinkingDescription }}</div>
        <div
          ref="subScrollEl"
          class="mqm-submenu-scroll"
          :style="{ maskImage: subScrollbar.maskImage.value }"
          @scroll="subScrollbar.onScroll"
          @mouseenter="subScrollbar.onListMouseEnter"
          @mouseleave="subScrollbar.onListMouseLeave"
        >
          <div
            v-for="(segment, index) in activeSubmenuSegments"
            :key="segment"
            class="mqm-row"
            :class="{ 'is-active': submenuIndex === index }"
            role="menuitemradio"
            :aria-checked="segment === currentEffortValue"
            :data-first-option="index === 0 ? '' : undefined"
            @mouseenter="submenuIndex = index"
            @click="chooseSubmenuEffort(segment)"
          >
            <span class="mqm-solo-name">{{ effortLabel(segment) }}</span>
            <Icon v-if="segment === currentEffortValue" name="check" size="sm" class="mqm-trailing-icon" />
          </div>
        </div>
      </template>

      <template v-else-if="activeSubmenuModel !== undefined">
        <div class="mqm-flyout-model-info">
          <ModelCapabilityInfo :model="activeSubmenuModel" :provider-name="providerLabel(activeSubmenuModel.provider)" />
        </div>
        <div class="mqm-divider" />
        <div class="mqm-label model-menu-caption">{{ t('status.statusThinking') }}</div>
        <div
          ref="subScrollEl"
          class="mqm-submenu-scroll"
          :style="{ maskImage: subScrollbar.maskImage.value }"
          @scroll="subScrollbar.onScroll"
          @mouseenter="subScrollbar.onListMouseEnter"
          @mouseleave="subScrollbar.onListMouseLeave"
        >
          <div
            v-for="(segment, index) in activeSubmenuSegments"
            :key="segment"
            class="mqm-row"
            :class="{ 'is-active': submenuIndex === index }"
            role="menuitemradio"
            :aria-checked="activeSubmenuModel.id === props.payload.currentModelId && segment === currentEffortValue"
            :data-first-option="index === 0 ? '' : undefined"
            @mouseenter="submenuIndex = index"
            @click="chooseSubmenuEffort(segment)"
          >
            <span class="mqm-solo-name">{{ effortLabel(segment) }}</span>
            <Icon
              v-if="activeSubmenuModel.id === props.payload.currentModelId && segment === currentEffortValue"
              name="check"
              size="sm"
              class="mqm-trailing-icon"
            />
          </div>
        </div>
      </template>

      <ModelMenuScrollThumb :scrollbar="subScrollbar" />
    </div>

    <div
      v-else-if="hoverModel !== null"
      ref="flyoutEl"
      class="mqm-flyout mqm-hover-card"
      role="tooltip"
      :style="flyoutStyle"
    >
      <ModelCapabilityInfo :model="hoverModel.model" :provider-name="providerLabel(hoverModel.model.provider)" />
    </div>

    <div
      v-if="contextSubmenuOpen && submenu === null"
      class="mqm-flyout mqm-context-flyout"
      role="menu"
      @click.stop
    >
      <div v-if="compactFlyout" class="mqm-flyout-back-row">
        <button type="button" class="mqm-flyout-back-btn" @click.stop="contextSubmenuOpen = false">
          ‹ 返回
        </button>
      </div>
      <div class="mqm-thinking-desc">{{ contextHintText }}</div>
      <div class="mqm-submenu-scroll">
        <div
          v-for="opt in contextChoices"
          :key="opt.value"
          class="mqm-row"
          :class="{ 'is-active': contextOptionActive(opt.value), 'is-disabled': contextSaving }"
          role="menuitemradio"
          :aria-checked="contextOptionActive(opt.value)"
          :data-context-value="opt.value"
          @click.stop="chooseContextOption(opt)"
        >
          <span class="mqm-solo-name">{{ opt.label }}</span>
          <Icon v-if="contextOptionActive(opt.value)" name="check" size="sm" class="mqm-trailing-icon" />
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.mqm {
  --mqm-row-height: calc(28px + var(--ui-shift) * 2);
  --mqm-two-line-row-height: calc(46px + var(--ui-shift) * 4);
  --mqm-label-height: calc(24px + var(--ui-shift) * 2);
  position: relative;
  display: flex;
  flex-direction: column;
  width: 240px;
  padding: 4px;
  overflow: visible;
  border: var(--p-hairline) solid var(--color-line-strong);
  border-radius: 12px;
  background: var(--color-surface-raised);
  box-shadow: var(--shadow-menu);
  color: var(--color-text);
  font-family: var(--font-ui);
  font-size: var(--text-base);
  outline: none;
  box-sizing: border-box;
}
.mqm-scroll {
  --overlay-scrollbar-track-inset: 2px;
  --overlay-scrollbar-thumb-min: 24px;
  flex: 0 1 auto;
  min-height: 0;
  overflow-y: auto;
  scrollbar-width: none;
}
.mqm-scroll::-webkit-scrollbar,
.mqm-submenu-scroll::-webkit-scrollbar {
  display: none;
}
.mqm-body {
  flex: 0 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.mqm-body.is-fluid {
  overflow-y: auto;
  scrollbar-width: none;
}
.mqm-body.is-fluid::-webkit-scrollbar {
  display: none;
}
.mqm-body.is-fluid .mqm-scroll {
  flex: none;
  min-height: 0;
  max-height: none;
  overflow: visible;
}
.mqm-recent-scroll {
  flex: 0 1 auto;
}
.mqm-provider-scroll {
  flex: 0 1000 auto;
  min-height: var(--mqm-row-height);
  max-height: calc(var(--mqm-row-height) * 6);
}
.mqm-results-scroll {
  max-height: calc(var(--mqm-two-line-row-height) * 8);
}
.mqm-options,
.mqm-actions {
  flex: none;
}
.mqm-label {
  flex: none;
  display: flex;
  align-items: center;
  height: var(--mqm-label-height);
  padding: 0 8px;
  box-sizing: border-box;
}
.mqm-label-text {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.mqm-row {
  display: flex;
  align-items: center;
  gap: 8px;
  height: var(--mqm-row-height);
  padding: 0 8px;
  border-radius: 8px;
  font-size: var(--text-base);
  line-height: calc(20px + var(--ui-shift));
  white-space: nowrap;
  cursor: pointer;
  box-sizing: border-box;
  user-select: none;
}
.mqm-row--two-line {
  align-items: flex-start;
  height: var(--mqm-two-line-row-height);
  padding-top: calc(4px + var(--ui-shift));
  padding-bottom: calc(4px + var(--ui-shift));
}
.mqm-row--two-line .mqm-trailing-icon {
  margin-top: calc((calc(20px + var(--ui-shift)) - var(--p-ic-sm)) / 2);
}
.mqm-two-line-text {
  flex: 1 1 auto;
  min-width: 0;
  display: flex;
  flex-direction: column;
}
.mqm-row.is-active {
  background: var(--color-hover);
}
.mqm-row.is-disabled {
  cursor: default;
}
.mqm-row.is-disabled .mqm-action-label {
  color: var(--color-text-muted);
}
.mqm-empty {
  color: var(--color-text-faint);
  cursor: default;
}
.mqm-name {
  flex: 1 1 auto;
  min-width: 0;
  overflow: hidden;
  color: var(--color-text);
  text-overflow: ellipsis;
}
.mqm-provider {
  min-width: 0;
}
.mqm-solo-name {
  flex: 1 1 auto;
  min-width: 0;
  overflow: hidden;
  color: var(--color-text);
  text-overflow: ellipsis;
}
.mqm-action-label {
  flex: 1 1 auto;
  min-width: 0;
  overflow: hidden;
  color: var(--color-text);
  text-overflow: ellipsis;
}
.mqm-action-value {
  flex: 0 0 auto;
  max-width: 96px;
  overflow: hidden;
  color: var(--color-text-muted);
  font-size: var(--text-xs);
  text-overflow: ellipsis;
}
.mqm-trailing-icon {
  flex: none;
  color: var(--color-text-muted);
}
.mqm-match {
  color: var(--color-accent);
}
.mqm-divider {
  flex: none;
  padding: 4px 8px;
}
.mqm-divider::after {
  content: '';
  display: block;
  width: 100%;
  height: var(--p-hairline);
  background: var(--color-line);
}
.mqm-search {
  display: flex;
  flex: none;
  align-items: center;
  gap: 8px;
  height: var(--mqm-row-height);
  padding: 0 8px;
  box-sizing: border-box;
  font-size: var(--text-base);
  line-height: calc(20px + var(--ui-shift));
}
.mqm-search__icon {
  flex: none;
  color: var(--color-text-faint);
}
.mqm-search__input {
  flex: 1;
  min-width: 0;
  padding: 0;
  border: none;
  outline: none;
  background: transparent;
  color: var(--color-text);
  font: inherit;
}
.mqm-search__input::placeholder {
  color: var(--color-text-faint);
}
.mqm-flyout {
  position: absolute;
  z-index: 2;
  display: flex;
  flex-direction: column;
  width: 200px;
  padding: 4px;
  border: var(--p-hairline) solid var(--color-line-strong);
  border-radius: 12px;
  background: var(--color-surface-raised);
  box-shadow: var(--shadow-menu);
  box-sizing: border-box;
}
.mqm-hover-card {
  padding: 12px;
  pointer-events: none;
}
.mqm-thinking-desc {
  padding: 6px 8px;
  color: var(--color-text-faint);
  font-size: var(--text-xs);
  line-height: calc(18px + var(--ui-shift));
}
.mqm-flyout-model-info {
  padding: 8px;
}
.mqm-submenu-scroll {
  --overlay-scrollbar-track-inset: 2px;
  --overlay-scrollbar-thumb-min: 24px;
  max-height: calc(var(--mqm-row-height) * 8);
  overflow-y: auto;
  scrollbar-width: none;
}
</style>

<style>
@media (max-width: 820px) {
  .model-dropdown.mqm {
    --mqm-row-height: 34px !important;
    --mqm-two-line-row-height: 44px !important;
    --mqm-label-height: 22px !important;
    left: auto !important;
    right: 4px !important;
    width: min(232px, 63vw) !important;
    max-width: 63vw !important;
    bottom: calc(100% + 8px) !important;
    top: auto !important;
    max-height: calc(var(--kimi-win-h, 800px) * 0.52) !important;
    min-height: 0 !important;
    height: auto !important;
    margin: 0 !important;
    padding: 4px !important;
    font-size: 13px !important;
    background: var(--color-surface-raised) !important;
    border: 1px solid rgba(15, 23, 42, 0.14) !important;
    box-shadow: 0 12px 32px rgba(0, 0, 0, 0.14), 0 2px 8px rgba(0, 0, 0, 0.06) !important;
    border-radius: 12px !important;
    transform: none !important;
  }
  .model-dropdown.mqm .mqm-body {
    max-height: calc(var(--kimi-win-h, 800px) * 0.3) !important;
    min-height: 0 !important;
    overflow-y: auto !important;
  }
  .model-dropdown.mqm .mqm-recent-scroll {
    max-height: calc(44px * 2.5) !important;
    overflow-y: auto !important;
  }
  .model-dropdown.mqm .mqm-provider-scroll {
    max-height: calc(44px * 3) !important;
    min-height: 0 !important;
    overflow-y: auto !important;
  }
  .model-dropdown.mqm .mqm-results-scroll {
    max-height: calc(44px * 4) !important;
    overflow-y: auto !important;
  }
  .model-dropdown.mqm .mqm-row {
    font-size: 13px !important;
  }
  .model-dropdown.mqm .mqm-row--two-line {
    height: 44px !important;
    min-height: 44px !important;
    align-items: center !important;
    padding-top: 4px !important;
    padding-bottom: 4px !important;
  }
  .model-dropdown.mqm .mqm-two-line-text {
    gap: 1px !important;
    line-height: 16px !important;
  }
  .model-dropdown.mqm .mqm-two-line-text .mqm-name {
    line-height: 18px !important;
    font-size: 13px !important;
  }
  .model-dropdown.mqm .mqm-two-line-text .mqm-provider {
    line-height: 14px !important;
    font-size: 11px !important;
  }
  .model-dropdown.mqm .mqm-label {
    padding: 0 8px !important;
    font-size: 11px !important;
  }
  .model-dropdown.mqm .mqm-divider {
    padding: 2px 8px !important;
  }
  .model-dropdown.mqm .mqm-actions .mqm-row,
  .model-dropdown.mqm .mqm-search {
    height: 34px !important;
    min-height: 34px !important;
  }
  .model-dropdown.mqm:has(> .mqm-flyout:not(.mqm-hover-card)) {
    min-height: 0 !important;
    max-height: calc(var(--kimi-win-h, 800px) * 0.52) !important;
    height: auto !important;
  }
  .model-dropdown.mqm:has(> .mqm-flyout:not(.mqm-hover-card)) > :not(.mqm-flyout) {
    display: none !important;
  }
  .mqm-flyout:not(.mqm-hover-card) {
    position: relative !important;
    left: auto !important;
    right: auto !important;
    width: 100% !important;
    top: auto !important;
    bottom: auto !important;
    height: auto !important;
    max-height: calc(var(--kimi-win-h, 800px) * 0.5) !important;
    transform: none !important;
    display: flex !important;
    flex-direction: column !important;
    overflow: hidden !important;
    background: transparent !important;
    border: none !important;
    padding: 0 !important;
    z-index: 10 !important;
    visibility: visible !important;
    box-shadow: none !important;
    border-radius: 0 !important;
  }
  .mqm-flyout:not(.mqm-hover-card) .mqm-submenu-scroll {
    max-height: calc(var(--kimi-win-h, 800px) * 0.36) !important;
    overflow-y: auto !important;
    flex: 0 1 auto !important;
    min-height: 0 !important;
  }
  .mqm-flyout:not(.mqm-hover-card) .mqm-row {
    height: 34px !important;
    min-height: 34px !important;
    font-size: 13px !important;
  }
  .mqm-flyout:not(.mqm-hover-card) .mqm-thinking-desc {
    padding: 4px 8px 6px !important;
    font-size: 11.5px !important;
    line-height: 1.4 !important;
  }
  .mqm-flyout-back-row {
    flex: none;
    padding: 6px 10px 5px !important;
    border-bottom: var(--p-hairline) solid var(--color-line) !important;
  }
  .mqm-flyout-back-btn {
    border: none;
    background: transparent;
    color: var(--color-accent);
    font-size: 13px;
    line-height: 1.4;
    font-family: var(--font-ui);
    padding: 2px 0 !important;
    cursor: pointer;
  }
  .mqm-flyout.mqm-hover-card {
    display: none !important;
  }
  .model-dropdown.mqm .mqm-empty-box {
    padding: 10px 10px 6px !important;
    font-size: 12.5px !important;
    line-height: 1.5 !important;
    color: var(--color-text-muted) !important;
    white-space: normal !important;
  }
  .model-dropdown.mqm .mqm-row.mqm-manage-api .mqm-action-label {
    color: var(--color-accent) !important;
  }
  .model-dropdown.mqm .mqm-manage-api > .mqm-trailing-icon:first-child {
    color: var(--color-accent) !important;
  }
}
</style>
