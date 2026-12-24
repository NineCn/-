<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue';
import { useKimiWebClient } from '@moonshot-ai/app-client/client';
import { useModelProvider } from '@moonshot-ai/app-client/composables';
import { providerModelRows } from '@moonshot-ai/app-core/lib';
import { MANAGED_KIMI_CODE_PROVIDER_ID, type AppProvider } from '@moonshot-ai/app-core/api';
import { Button, Icon, Spinner } from '@moonshot-ai/app-ui';
import { contextOptionsFor, defaultContextSizeFor } from '@moonshot-ai/app-core/lib';
import { DOMESTIC_VENDOR_PRESETS, type EndpointVariant, type PresetModelItem, type VendorPreset } from './modelPresets';

const client = useKimiWebClient();
const mp = useModelProvider();

interface VariantFormState {
  baseUrl: string;
  apiKey: string;
  selected: Record<string, boolean>;
  extraModels: PresetModelItem[];
  customInput: string;
  customImage: boolean;
  customVideo: boolean;
  customReasoning: boolean;
  contextSize: string;
  scanMessage: string;
  fetchedLoaded: boolean;
}

const expandedVendor = ref<string | null>(null);
const variantIndexByVendor = reactive<Record<string, number>>({});
const forms = reactive<Record<string, VariantFormState>>({});
const showKeyFor = reactive<Record<string, boolean>>({});
const savingKey = ref<string | null>(null);
const fetchingKey = ref<string | null>(null);
const scanningKey = ref<string | null>(null);
const deletingId = ref<string | null>(null);
const formErrors = reactive<Record<string, string>>({});
const listLoading = ref(true);

const customProviders = computed<AppProvider[]>(() =>
  client.providers.value.filter((p) => p.id !== MANAGED_KIMI_CODE_PROVIDER_ID),
);
const configModels = computed(() => client.config.value?.models as Record<string, unknown> | undefined);
const defaultModelId = computed<string>(() => {
  const cfg = client.config.value as unknown as Record<string, unknown> | null;
  const v = cfg?.['defaultModel'] ?? cfg?.['default_model'];
  return typeof v === 'string' ? v : '';
});

function formKey(v: EndpointVariant): string {
  return v.id;
}

function ensureForm(v: EndpointVariant): VariantFormState {
  let f = forms[v.id];
  if (f === undefined) {
    const sel: Record<string, boolean> = {};
    v.models.forEach((item, idx) => {
      sel[item.model] = v.local ? idx < 1 : idx < 2;
    });
    f = {
      baseUrl: v.baseUrl,
      apiKey: '',
      selected: sel,
      extraModels: [],
      customInput: '',
      customImage: false,
      customVideo: false,
      customReasoning: v.local ? false : true,
      contextSize: String(v.contextSize ?? defaultContextSizeFor(v.local ?? false)),
      scanMessage: '',
      fetchedLoaded: false,
    };
    forms[v.id] = f;
  }
  return f;
}

function variantFor(vendor: VendorPreset): EndpointVariant {
  const idx = variantIndexByVendor[vendor.key] ?? 0;
  const v = vendor.variants[idx] ?? vendor.variants[0]!;
  ensureForm(v);
  return v;
}

function allModelsFor(v: EndpointVariant): PresetModelItem[] {
  const f = ensureForm(v);
  const seen = new Set<string>();
  const out: PresetModelItem[] = [];
  for (const item of [...f.extraModels, ...v.models]) {
    if (seen.has(item.model)) continue;
    seen.add(item.model);
    out.push(item);
  }
  return out;
}

async function prefillExisting(v: EndpointVariant): Promise<void> {
  const existing = client.providers.value.find((p) => p.id === v.id);
  if (!existing) return;
  const f = ensureForm(v);
  if (existing.baseUrl) f.baseUrl = existing.baseUrl;
  const rows = providerModelRows(existing, configModels.value);
  const cm = configModels.value ? Object.values(configModels.value) : [];
  const foundCtx = cm.find((m) => m && typeof m === 'object' && (m as Record<string, unknown>)['provider'] === v.id && typeof (m as Record<string, unknown>)['maxContextSize'] === 'number') as Record<string, unknown> | undefined;
  if (foundCtx && typeof foundCtx['maxContextSize'] === 'number') {
    f.contextSize = String(foundCtx['maxContextSize']);
  }
  if (rows.length > 0) {
    const sel: Record<string, boolean> = {};
    for (const r of rows) sel[r.model] = true;
    f.selected = sel;
  }
  try {
    const detail = await mp.getProvider(v.id);
    const key = (detail as unknown as { apiKey?: string }).apiKey;
    if (typeof key === 'string' && key !== '' && f.apiKey === '') {
      f.apiKey = key;
    }
  } catch {
    // ignore: user can paste key manually
  }
}

function toggleVendor(vendor: VendorPreset): void {
  if (expandedVendor.value === vendor.key) {
    expandedVendor.value = null;
    return;
  }
  expandedVendor.value = vendor.key;
  for (const v of vendor.variants) {
    ensureForm(v);
    void prefillExisting(v);
  }
}

function selectVariant(vendor: VendorPreset, idx: number): void {
  variantIndexByVendor[vendor.key] = idx;
  const v = vendor.variants[idx]!;
  ensureForm(v);
  void prefillExisting(v);
}

function isProviderConfigured(id: string): boolean {
  return client.providers.value.some((p) => p.id === id);
}

function toggleModel(v: EndpointVariant, model: string): void {
  const f = ensureForm(v);
  f.selected[model] = !f.selected[model];
}

function addCustomModel(v: EndpointVariant): void {
  const f = ensureForm(v);
  const id = f.customInput.trim();
  if (!id) return;
  if (!allModelsFor(v).some((m) => m.model === id)) {
    f.extraModels.unshift({
      model: id,
      displayName: id,
      maxContextSize: parseInt(f.contextSize, 10) || defaultContextSizeFor(v.local ?? false),
      maxOutputSize: v.local ? 4096 : undefined,
      reasoning: f.customReasoning,
      image: f.customImage,
      video: f.customVideo,
    });
  }
  f.selected[id] = true;
  f.customInput = '';
}

function fetchModelsViaNativeBridge(baseUrl: string, apiKey: string): { ok: boolean; models?: PresetModelItem[]; detail?: string } | null {
  try {
    const bridge = (window as unknown as { KimiAndroid?: { fetchModelsNative?: (u: string, k: string) => string } }).KimiAndroid;
    if (!bridge || typeof bridge.fetchModelsNative !== 'function') return null;
    const parsed = JSON.parse(bridge.fetchModelsNative(baseUrl, apiKey)) as {
      ok: boolean;
      models?: { id: string; displayName?: string }[];
      detail?: string;
    };
    if (!parsed.ok) return { ok: false, detail: parsed.detail };
    const mapped = (parsed.models ?? []).map((item) => ({
      model: item.id,
      displayName: item.displayName && item.displayName !== item.id ? item.displayName : item.id,
      maxContextSize: 262144,
      reasoning: true,
    }));
    return { ok: mapped.length > 0, models: mapped };
  } catch (e) {
    return { ok: false, detail: e instanceof Error ? e.message : String(e) };
  }
}

async function fetchOnlineModels(v: EndpointVariant): Promise<void> {
  const f = ensureForm(v);
  formErrors[v.id] = '';
  if (!f.baseUrl.trim()) {
    formErrors[v.id] = '请先填写 API 地址';
    return;
  }
  if (!f.apiKey.trim() && !v.local) {
    formErrors[v.id] = '请先填写 API Key 再拉取模型列表';
    return;
  }
  fetchingKey.value = v.id;
  if (v.local) {
    const nativeFirst = fetchModelsViaNativeBridge(f.baseUrl.trim(), f.apiKey.trim() || 'local');
    if (nativeFirst !== null && nativeFirst.ok && nativeFirst.models && nativeFirst.models.length > 0) {
      const ctx = parseInt(f.contextSize, 10) || 16384;
      f.extraModels = nativeFirst.models.map((m) => ({ ...m, maxContextSize: ctx, maxOutputSize: 4096, reasoning: false }));
      const sel: Record<string, boolean> = {};
      nativeFirst.models.forEach((m) => { sel[m.model] = true; });
      f.selected = sel;
      f.fetchedLoaded = true;
      fetchingKey.value = null;
      return;
    }
  }
  try {
    const res = await mp.fetchProviderModels({
      type: v.type,
      baseUrl: f.baseUrl.trim(),
      apiKey: f.apiKey.trim(),
    });
    if (res.ok) {
      const mapped: PresetModelItem[] = [];
      for (const raw of res.models) {
        const r = raw as unknown as Record<string, unknown>;
        const mid = String(r['id'] ?? r['model'] ?? '');
        if (!mid) continue;
        const maxCtx = Number(r['maxContextSize'] ?? 262144) || 262144;
        mapped.push({
          model: mid,
          displayName: typeof r['name'] === 'string' && r['name'] ? r['name'] : mid,
          maxContextSize: v.local ? (parseInt(f.contextSize, 10) || 16384) : maxCtx,
          reasoning: v.local ? Boolean(r['reasoning'] ?? false) : Boolean(r['reasoning'] ?? true),
        });
      }
      if (mapped.length === 0) {
        formErrors[v.id] = '接口返回的模型列表为空';
      } else {
        f.extraModels = mapped;
        const sel: Record<string, boolean> = {};
        mapped.slice(0, 6).forEach((m) => { sel[m.model] = true; });
        f.selected = sel;
        f.fetchedLoaded = true;
      }
    } else {
      const bridged = fetchModelsViaNativeBridge(f.baseUrl.trim(), f.apiKey.trim());
      if (bridged !== null && bridged.ok) {
        f.extraModels = bridged.models!;
        const sel: Record<string, boolean> = {};
        bridged.models!.slice(0, 6).forEach((m) => { sel[m.model] = true; });
        f.selected = sel;
        f.fetchedLoaded = true;
      } else {
        const detail = res.detail ? String(res.detail).slice(0, 200) : '';
        const nativeDetail = bridged && !bridged.ok ? bridged.detail : '';
        formErrors[v.id] = `拉取失败（${res.kind}${res.status ? ' ' + res.status : ''}）：${nativeDetail || detail || '网络不可达'}`;
      }
    }
  } catch (e) {
    formErrors[v.id] = e instanceof Error ? e.message : String(e);
  } finally {
    fetchingKey.value = null;
  }
}

async function scanLocalServers(v: EndpointVariant): Promise<void> {
  const f = ensureForm(v);
  f.scanMessage = '';
  formErrors[v.id] = '';
  const bridge = (window as unknown as { KimiAndroid?: { probeLocalServers?: () => string } }).KimiAndroid;
  if (!bridge || typeof bridge.probeLocalServers !== 'function') {
    f.scanMessage = '当前环境不支持原生扫描，请手动点「在线拉取模型」。';
    return;
  }
  scanningKey.value = v.id;
  try {
    const parsed = JSON.parse(bridge.probeLocalServers()) as {
      servers?: Array<{ baseUrl: string; port: number; authRequired: boolean; models?: Array<{ id: string; displayName: string }> }>;
    };
    const servers = parsed.servers ?? [];
    const usable = servers.find((s) => !s.authRequired && (s.models?.length ?? 0) > 0);
    const target = usable ?? servers.find((s) => s.authRequired) ?? servers[0];
    if (!target) {
      f.scanMessage = '暂未检测到本机模型服务。请先在本机 App（MobiInfer / Tarkh / llama.cpp / Ollama）里开启 API 服务并加载模型，再点扫描。';
      return;
    }
    f.baseUrl = target.baseUrl;
    if (target.models && target.models.length > 0) {
      const ctx = parseInt(f.contextSize, 10) || 16384;
      const list: PresetModelItem[] = target.models.map((m) => ({
        model: m.id,
        displayName: m.id,
        maxContextSize: ctx,
        maxOutputSize: 4096,
        reasoning: false,
        image: false,
        video: false,
      }));
      f.extraModels = list;
      const sel: Record<string, boolean> = {};
      list.forEach((m) => { sel[m.model] = true; });
      f.selected = sel;
      f.fetchedLoaded = true;
      f.scanMessage = `已发现 ${target.baseUrl}，自动填入并勾选了 ${list.length} 个模型，直接点「保存并启用」即可。`;
    } else if (target.authRequired) {
      f.scanMessage = `检测到 ${target.baseUrl} 正在运行，但需要鉴权。Tarkh 请在「Models → 分享」复制 tk- 开头的 Key 填入后点「在线拉取模型」；若是你自定义端口的服务开启了鉴权，也请填入 Key。`;
    } else {
      f.scanMessage = `检测到 ${target.baseUrl} 可达，但模型列表为空（可能还未加载模型），请先在本地 App 加载模型后重试。`;
    }
  } catch (e) {
    f.scanMessage = '扫描出错：' + (e instanceof Error ? e.message : String(e));
  } finally {
    scanningKey.value = null;
  }
}

async function saveVariant(v: EndpointVariant): Promise<void> {
  const f = ensureForm(v);
  formErrors[v.id] = '';
  if (!f.apiKey.trim() && !v.local) {
    formErrors[v.id] = '请填写 API Key';
    return;
  }
  if (!f.baseUrl.trim()) {
    formErrors[v.id] = '请填写 API 地址';
    return;
  }
  const chosen = allModelsFor(v).filter((m) => f.selected[m.model]);
  if (chosen.length === 0) {
    formErrors[v.id] = v.local ? '请先点「扫描本机模型服务」自动获取模型，或在下方输入模型 ID 后点「添加」勾选' : '请至少勾选一个模型';
    return;
  }
  const effectiveKey = f.apiKey.trim() || 'local';
  const ctxOverride = Math.max(1024, Math.min(1048576, parseInt(f.contextSize, 10) || defaultContextSizeFor(v.local ?? false)));
  savingKey.value = v.id;
  try {
    const modelsPayload = chosen.map((item) => ({
      model: item.model,
      maxContextSize: ctxOverride,
      displayName: item.displayName !== item.model ? item.displayName : undefined,
      capabilities: [
        'tool_use',
        ...(item.reasoning ? ['thinking'] : []),
        ...(item.image ? ['image_in'] : []),
        ...(item.video ? ['video_in'] : []),
      ],
      ...(v.protocol !== undefined ? { protocol: v.protocol } : {}),
      maxOutputSize: Math.min(item.maxOutputSize ?? (v.local ? 4096 : ctxOverride), Math.max(1024, Math.floor(ctxOverride / 2))),
      ...(item.supportEfforts !== undefined ? { supportEfforts: item.supportEfforts } : {}),
      ...(item.offEffort !== undefined ? { offEffort: item.offEffort } : {}),
    }));
    const exists = isProviderConfigured(v.id);
    let err: string | null;
    if (exists) {
      err = await mp.updateProvider(v.id, {
        displayName: v.displayName,
        type: v.type,
        apiKey: effectiveKey,
        baseUrl: f.baseUrl.trim(),
        models: modelsPayload,
      });
    } else {
      err = await mp.addProvider({
        id: v.id,
        displayName: v.displayName,
        type: v.type,
        apiKey: effectiveKey,
        baseUrl: f.baseUrl.trim(),
        models: modelsPayload,
      });
    }
    if (err !== null) {
      formErrors[v.id] = err;
      return;
    }
    const alias = `${v.id}/${chosen[0]!.model}`;
    await mp.setModel(alias);
    if (typeof (client as unknown as { setOnboarded?: (v: boolean) => void }).setOnboarded === 'function') {
      (client as unknown as { setOnboarded: (v: boolean) => void }).setOnboarded(true);
    }
    client.notify({ severity: 'success', title: `已保存 ${v.displayName}，当前模型已就绪` });
  } catch (e) {
    formErrors[v.id] = e instanceof Error ? e.message : String(e);
  } finally {
    savingKey.value = null;
  }
}

async function activateModel(aliasId: string): Promise<void> {
  const ok = await mp.setModel(aliasId);
  if (ok) {
    client.notify({ severity: 'success', title: '已切换默认模型' });
  }
}

async function removeProvider(id: string): Promise<void> {
  deletingId.value = id;
  try {
    await mp.deleteProvider(id);
  } finally {
    deletingId.value = null;
  }
}

function modelsOfProvider(p: AppProvider): { alias: string; model: string; label: string }[] {
  const out: { alias: string; model: string; label: string }[] = [];
  for (const [key, raw] of Object.entries(configModels.value ?? {})) {
    if (raw === null || typeof raw !== 'object') continue;
    const rec = raw as Record<string, unknown>;
    if (rec['provider'] !== p.id) continue;
    const model = typeof rec['model'] === 'string' ? rec['model'] : key;
    const display = typeof rec['displayName'] === 'string' ? rec['displayName'] : model;
    out.push({ alias: key, model, label: display });
  }
  return out;
}


const customSvg = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#fff" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="3" width="18" height="18" rx="5"/><path d="M12 7.5v9M7.5 12h9"/></svg>`;
const customBadgeBg = 'linear-gradient(135deg, #6366f1, #a855f7)';
const CUSTOM_ID_PATTERN = /^[\p{L}\p{N}][\p{L}\p{N}_-]*$/u;
const defaultCustomCtx = String(contextOptionsFor(false).find((o) => o.value === 262144)?.value ?? contextOptionsFor(false)[0]?.value ?? 262144);

interface CustomModelEntry {
  model: string;
  displayName: string;
  reasoning: boolean;
  image: boolean;
  video: boolean;
}

const customExpanded = ref(false);
const customCardRef = ref<HTMLElement | null>(null);
const customEditingId = ref<string | null>(null);
const customIdTouched = ref(false);
const customSaving = ref(false);
const customFetching = ref(false);
const customShowKey = ref(false);
const customError = ref('');

const customForm = reactive({
  name: '',
  id: 'custom-api',
  type: 'openai' as 'openai' | 'anthropic' | 'kimi',
  baseUrl: '',
  apiKey: '',
  noAuth: false,
  contextSize: defaultCustomCtx,
  extraModels: [] as CustomModelEntry[],
  selected: {} as Record<string, boolean>,
  customInput: '',
  reasoning: true,
  image: false,
  video: false,
});

function suggestCustomId(name: string): string {
  let base = name.trim().toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, '').slice(0, 36);
  if (base.length < 2 || !CUSTOM_ID_PATTERN.test(base)) base = 'custom-api';
  let candidate = base;
  let n = 2;
  while (isProviderConfigured(candidate) && customEditingId.value !== candidate) {
    candidate = `${base}-${n}`;
    n++;
  }
  return candidate;
}

function onCustomNameInput(): void {
  if (customEditingId.value === null && !customIdTouched.value) {
    customForm.id = suggestCustomId(customForm.name);
  }
}

function setCustomType(t: 'openai' | 'anthropic' | 'kimi'): void {
  customForm.type = t;
}

function selectCustomModel(m: string): void {
  customForm.selected[m] = !customForm.selected[m];
}

const customAllModels = computed<CustomModelEntry[]>(() => {
  const seen = new Set<string>();
  const out: CustomModelEntry[] = [];
  for (const item of customForm.extraModels) {
    if (seen.has(item.model)) continue;
    seen.add(item.model);
    out.push(item);
  }
  return out;
});

function addCustomModelEntry(): void {
  const id = customForm.customInput.trim();
  if (!id) return;
  if (!customAllModels.value.some((m) => m.model === id)) {
    customForm.extraModels.unshift({
      model: id,
      displayName: id,
      reasoning: customForm.reasoning,
      image: customForm.image,
      video: customForm.video,
    });
  }
  customForm.selected[id] = true;
  customForm.customInput = '';
}

async function fetchCustomModels(): Promise<void> {
  customError.value = '';
  const baseUrl = customForm.baseUrl.trim();
  const apiKey = customForm.apiKey.trim() || 'local';
  if (!baseUrl) {
    customError.value = '请先填写 API 地址';
    return;
  }
  if (!customForm.apiKey.trim() && !customForm.noAuth) {
    customError.value = '请先填写 API Key（若服务免鉴权请勾选「免鉴权」）';
    return;
  }
  customFetching.value = true;
  try {
    const res = await mp.fetchProviderModels({
      type: customForm.type,
      baseUrl,
      apiKey,
    });
    let mapped: CustomModelEntry[] = [];
    let failMsg = '';
    if (res.ok) {
      for (const raw of res.models) {
        const r = raw as unknown as Record<string, unknown>;
        const mid = String(r['id'] ?? r['model'] ?? '');
        if (!mid) continue;
        mapped.push({
          model: mid,
          displayName: typeof r['name'] === 'string' && r['name'] ? r['name'] : mid,
          reasoning: Boolean(r['reasoning'] ?? true),
          image: Boolean((Array.isArray(r['capabilities']) && (r['capabilities'] as string[]).includes('image_in')) || r['image'] || false),
          video: false,
        });
      }
      if (mapped.length === 0) failMsg = '接口返回的模型列表为空';
    } else {
      failMsg = `拉取失败（${res.kind}${res.status ? ' ' + res.status : ''}）：${res.detail ? String(res.detail).slice(0, 160) : '网络不可达'}`;
    }
    if (mapped.length === 0) {
      const bridged = fetchModelsViaNativeBridge(baseUrl, apiKey);
      if (bridged !== null && bridged.ok && bridged.models && bridged.models.length > 0) {
        mapped = bridged.models.map((m) => ({
          model: m.model,
          displayName: m.displayName,
          reasoning: true,
          image: false,
          video: false,
        }));
      } else {
        const nativeDetail = bridged && !bridged.ok && bridged.detail ? `；原生拉取：${bridged.detail.slice(0, 120)}` : '';
        customError.value = `${failMsg}${nativeDetail}。也可在下方直接输入模型 ID 后点「添加」`;
        return;
      }
    }
    const existingManual = customForm.extraModels.filter((e) => !mapped.some((m) => m.model === e.model));
    const merged = [...mapped, ...existingManual];
    customForm.extraModels = merged;
    const sel: Record<string, boolean> = { ...customForm.selected };
    mapped.slice(0, 6).forEach((m) => { sel[m.model] = true; });
    customForm.selected = sel;
    client.notify({ severity: 'success', title: `已拉取 ${mapped.length} 个模型，已勾选前 ${Math.min(6, mapped.length)} 个` });
  } catch (e) {
    customError.value = (e instanceof Error ? e.message : String(e)) + '。也可手动输入模型 ID';
  } finally {
    customFetching.value = false;
  }
}

function resetCustomForm(): void {
  customEditingId.value = null;
  customIdTouched.value = false;
  customError.value = '';
  customForm.name = '';
  customForm.id = 'custom-api';
  customForm.type = 'openai';
  customForm.baseUrl = '';
  customForm.apiKey = '';
  customForm.noAuth = false;
  customForm.contextSize = defaultCustomCtx;
  customForm.extraModels = [];
  customForm.selected = {};
  customForm.customInput = '';
  customForm.reasoning = true;
  customForm.image = false;
  customForm.video = false;
}

async function editSavedProvider(p: AppProvider): Promise<void> {
  customError.value = '';
  customEditingId.value = p.id;
  customIdTouched.value = true;
  customForm.name = p.displayName || p.id;
  customForm.id = p.id;
  const tStr = String(p.type || 'openai').toLowerCase();
  customForm.type = tStr === 'anthropic' ? 'anthropic' : tStr === 'kimi' ? 'kimi' : 'openai';
  customForm.baseUrl = p.baseUrl || '';
  customForm.noAuth = false;

  const cm = configModels.value ? Object.values(configModels.value) : [];
  const entries: CustomModelEntry[] = [];
  const sel: Record<string, boolean> = {};
  for (const recRaw of cm) {
    if (!recRaw || typeof recRaw !== 'object') continue;
    const rec = recRaw as Record<string, unknown>;
    if (rec['provider'] !== p.id) continue;
    const mid = typeof rec['model'] === 'string' ? rec['model'] : '';
    if (!mid) continue;
    const caps = Array.isArray(rec['capabilities']) ? (rec['capabilities'] as string[]) : [];
    const disp = typeof rec['displayName'] === 'string' && rec['displayName'] ? rec['displayName'] : mid;
    entries.push({
      model: mid,
      displayName: disp,
      reasoning: caps.includes('thinking'),
      image: caps.includes('image_in'),
      video: caps.includes('video_in'),
    });
    sel[mid] = true;
    if (typeof rec['maxContextSize'] === 'number') {
      customForm.contextSize = String(rec['maxContextSize']);
    }
  }
  if (entries.length === 0) {
    for (const r of providerModelRows(p, configModels.value)) {
      if (!entries.some((e) => e.model === r.model)) {
        entries.push({ model: r.model, displayName: r.model, reasoning: true, image: false, video: false });
        sel[r.model] = true;
      }
    }
  }
  customForm.extraModels = entries;
  customForm.selected = sel;
  try {
    const detail = await mp.getProvider(p.id);
    const key = (detail as unknown as { apiKey?: string }).apiKey;
    if (typeof key === 'string') customForm.apiKey = key;
  } catch {
    // user can re-enter key if needed
  }
  customExpanded.value = true;
  await nextTick();
  customCardRef.value?.scrollIntoView({ behavior: 'smooth', block: 'start' });
}

async function saveCustom(): Promise<void> {
  customError.value = '';
  const id = customForm.id.trim();
  const displayName = customForm.name.trim() || id;
  const baseUrl = customForm.baseUrl.trim();
  const apiKey = customForm.apiKey.trim();
  if (!id || !CUSTOM_ID_PATTERN.test(id)) {
    customError.value = '供应商 ID 需以字母或数字开头，只能包含字母、数字、-、_（不含空格或 /）';
    return;
  }
  if (id === MANAGED_KIMI_CODE_PROVIDER_ID) {
    customError.value = '该 ID 为系统保留 ID，请换一个';
    return;
  }
  if (!baseUrl || (!baseUrl.startsWith('http://') && !baseUrl.startsWith('https://'))) {
    customError.value = 'API 地址需以 http:// 或 https:// 开头';
    return;
  }
  if (!apiKey && !customForm.noAuth) {
    customError.value = '请填写 API Key（若接口无需鉴权请勾选「免鉴权」）';
    return;
  }
  const chosen = customAllModels.value.filter((m) => customForm.selected[m.model]);
  if (chosen.length === 0) {
    customError.value = '请至少勾选一个模型，或在下方输入模型 ID 后点「添加」';
    return;
  }
  const effectiveKey = apiKey || 'local';
  const ctxOverride = Math.max(1024, Math.min(1048576, parseInt(customForm.contextSize, 10) || 262144));
  const modelsPayload = chosen.map((item) => ({
    model: item.model,
    maxContextSize: ctxOverride,
    displayName: item.displayName !== item.model ? item.displayName : undefined,
    capabilities: [
      'tool_use',
      ...(item.reasoning ? ['thinking'] : []),
      ...(item.image ? ['image_in'] : []),
      ...(item.video ? ['video_in'] : []),
    ],
    ...(customForm.type !== 'kimi' ? { protocol: customForm.type } : {}),
    maxOutputSize: Math.min(ctxOverride, Math.max(1024, Math.floor(ctxOverride / 2))),
  }));

  customSaving.value = true;
  try {
    const exists = isProviderConfigured(id);
    let err: string | null;
    if (exists) {
      err = await mp.updateProvider(id, {
        displayName,
        type: customForm.type,
        apiKey: effectiveKey,
        baseUrl,
        models: modelsPayload,
      });
    } else {
      err = await mp.addProvider({
        id,
        displayName,
        type: customForm.type,
        apiKey: effectiveKey,
        baseUrl,
        models: modelsPayload,
      });
    }
    if (err !== null) {
      customError.value = err;
      return;
    }
    await mp.setModel(`${id}/${chosen[0]!.model}`);
    if (typeof (client as unknown as { setOnboarded?: (v: boolean) => void }).setOnboarded === 'function') {
      (client as unknown as { setOnboarded: (v: boolean) => void }).setOnboarded(true);
    }
    await Promise.all([mp.loadProviders(), mp.loadModels(), client.loadConfig()]);
    customEditingId.value = id;
    client.notify({ severity: 'success', title: `已保存自定义厂家「${displayName}」，当前模型已切换` });
  } catch (e) {
    customError.value = e instanceof Error ? e.message : String(e);
  } finally {
    customSaving.value = false;
  }
}

onMounted(async () => {
  listLoading.value = true;
  try {
    await Promise.all([mp.loadProviders(), mp.loadModels(), client.loadConfig()]);
    for (const vendor of DOMESTIC_VENDOR_PRESETS) {
      for (const v of vendor.variants) {
        ensureForm(v);
      }
    }
    if (client.providers.value.some((p) => p.id === DOMESTIC_VENDOR_PRESETS[0]!.variants[0]!.id)) {
      expandedVendor.value = 'kimi';
    }
    if (defaultModelId.value === '') {
      const anySaved = DOMESTIC_VENDOR_PRESETS.find((vendor) =>
        vendor.variants.some((v) => isProviderConfigured(v.id)),
      );
      if (anySaved) expandedVendor.value = anySaved.key;
    }
  } finally {
    listLoading.value = false;
  }
});

watch(
  () => client.providers.value.length,
  () => {
    for (const vendor of DOMESTIC_VENDOR_PRESETS) {
      for (const v of vendor.variants) ensureForm(v);
    }
  },
);
</script>

<template>
  <div class="mm-wrap">
    <div class="mm-section-head mm-section-head-top">
      <h3 class="mm-h3">模型服务</h3>
      <span class="mm-count">{{ defaultModelId ? '已就绪' : DOMESTIC_VENDOR_PRESETS.length + ' 家' }}</span>
    </div>

    <div class="mm-vendor-list">
      <div
        ref="customCardRef"
        data-testid="custom-vendor-card"
        class="mm-card"
        :class="{ 'mm-card-open': customExpanded }"
      >
        <button
          type="button"
          data-testid="custom-vendor-toggle"
          class="mm-vendor-row"
          @click="customExpanded = !customExpanded"
        >
          <span class="mm-icon" :style="{ background: customBadgeBg }" v-html="customSvg" />
          <span class="mm-vendor-meta">
            <span class="mm-vendor-name">
              自定义厂家 / API
              <span v-if="customEditingId" class="mm-dot-ok" title="正在编辑自定义配置">●</span>
            </span>
            <span class="mm-vendor-sub">接入任意 OpenAI / Claude / Kimi 兼容接口</span>
          </span>
          <Icon :name="customExpanded ? 'chevron-up' : 'chevron-down'" size="md" />
        </button>

        <div v-if="customExpanded" class="mm-form">
          <p class="mm-hint" style="margin-top: 0;">
            不局限于上方预设：支持任意兼容 OpenAI（/chat/completions）、Anthropic（/v1/messages）或 Kimi 协议的模型厂商、聚合平台、API 中转网关与自建服务，自由填写地址与模型 ID。
          </p>
          <div v-if="customEditingId" class="mm-editing-bar">
            <span>正在编辑：{{ customEditingId }}（ID 已锁定）</span>
            <button type="button" class="mm-small-btn mm-reset-btn" data-testid="custom-reset-btn" @click="resetCustomForm">新建空白</button>
          </div>

          <label class="mm-label">厂家 / 服务名称</label>
          <input
            v-model="customForm.name"
            class="mm-input"
            data-testid="custom-name"
            type="text"
            placeholder="例如：OpenRouter / 硅基流动 / 我的网关"
            autocapitalize="off"
            autocomplete="off"
            @input="onCustomNameInput"
          />

          <label class="mm-label">接口协议</label>
          <div class="mm-seg">
            <button
              type="button"
              class="mm-seg-btn"
              :class="{ on: customForm.type === 'openai' }"
              data-test-custom-type="openai"
              @click="setCustomType('openai')"
            >OpenAI 兼容</button>
            <button
              type="button"
              class="mm-seg-btn"
              :class="{ on: customForm.type === 'anthropic' }"
              data-test-custom-type="anthropic"
              @click="setCustomType('anthropic')"
            >Anthropic</button>
            <button
              type="button"
              class="mm-seg-btn"
              :class="{ on: customForm.type === 'kimi' }"
              data-test-custom-type="kimi"
              @click="setCustomType('kimi')"
            >Kimi 原生</button>
          </div>
          <p v-if="customForm.type === 'anthropic'" class="mm-hint">Anthropic 协议将请求 /v1/messages（Base URL 按厂家文档填写，例如末尾不带 /v1 会自动拼接，带 /v1 亦兼容）。</p>

          <label class="mm-label">供应商 ID（用于配置标识）</label>
          <input
            v-model="customForm.id"
            class="mm-input"
            data-testid="custom-id"
            type="text"
            :disabled="customEditingId !== null"
            spellcheck="false"
            autocapitalize="off"
            autocomplete="off"
            placeholder="custom-api"
            @input="customIdTouched = true"
          />

          <label class="mm-label">API 地址（Base URL）</label>
          <input
            v-model="customForm.baseUrl"
            class="mm-input"
            data-testid="custom-base-url"
            type="text"
            placeholder="https://api.example.com/v1"
            spellcheck="false"
            autocapitalize="off"
            autocomplete="off"
          />

          <label class="mm-label">API Key</label>
          <div class="mm-key-row">
            <input
              v-model="customForm.apiKey"
              class="mm-input mm-key-input"
              data-testid="custom-api-key"
              :type="customShowKey ? 'text' : 'password'"
              :placeholder="customForm.noAuth ? '已勾选免鉴权，可留空' : 'sk-...（粘贴该厂家的 API Key）'"
              spellcheck="false"
              autocapitalize="off"
              autocomplete="off"
            />
            <button type="button" class="mm-eye-btn" @click="customShowKey = !customShowKey">
              {{ customShowKey ? '隐藏' : '显示' }}
            </button>
          </div>
          <div class="mm-cap-toggles">
            <label class="mm-cap-label" data-testid="custom-no-auth-label">
              <input type="checkbox" v-model="customForm.noAuth" data-testid="custom-no-auth" />
              <span>免鉴权（本地/内网免 Key 服务勾选）</span>
            </label>
          </div>

          <label class="mm-label">上下文窗口</label>
          <div class="mm-seg mm-ctx-seg">
            <button
              v-for="opt in contextOptionsFor(false)"
              :key="opt.value"
              type="button"
              class="mm-seg-btn mm-ctx-btn"
              :class="{ on: customForm.contextSize === String(opt.value) }"
              @click="customForm.contextSize = String(opt.value)"
            >{{ opt.label }}</button>
          </div>

          <div class="mm-models-head">
            <span class="mm-label mm-label-inline">选择模型（可多选）</span>
            <button
              type="button"
              class="mm-link-btn"
              data-testid="custom-fetch-btn"
              :disabled="customFetching"
              @click="fetchCustomModels"
            >
              <Spinner v-if="customFetching" size="sm" />
              <span v-else>{{ customForm.extraModels.length ? '重新拉取模型' : '在线拉取模型' }}</span>
            </button>
          </div>
          <div class="mm-chips">
            <button
              v-for="item in customAllModels"
              :key="item.model"
              type="button"
              class="mm-chip"
              :class="{ on: customForm.selected[item.model] }"
              :data-custom-model-chip="item.model"
              @click="selectCustomModel(item.model)"
            >
              <span class="mm-chip-name">{{ item.displayName }}</span>
              <span v-if="item.displayName !== item.model" class="mm-chip-id">{{ item.model }}</span>
            </button>
          </div>

          <div class="mm-cap-toggles">
            <span class="mm-cap-title">新加模型能力</span>
            <label class="mm-cap-label">
              <input type="checkbox" v-model="customForm.reasoning" data-testid="custom-reasoning" />
              <span>思考能力</span>
            </label>
            <label class="mm-cap-label">
              <input type="checkbox" v-model="customForm.image" data-testid="custom-image" />
              <span>图片理解</span>
            </label>
            <label class="mm-cap-label">
              <input type="checkbox" v-model="customForm.video" data-testid="custom-video" />
              <span>视频理解</span>
            </label>
          </div>
          <div class="mm-custom-row">
            <input
              v-model="customForm.customInput"
              class="mm-input"
              data-testid="custom-model-input"
              type="text"
              placeholder="自定义模型 ID / 接入点 ep-..."
              autocapitalize="off"
              autocomplete="off"
              @keyup.enter="addCustomModelEntry"
            />
            <button type="button" class="mm-small-btn" data-testid="custom-model-add" @click="addCustomModelEntry">添加</button>
          </div>

          <p v-if="customError" class="mm-error" data-testid="custom-error">{{ customError }}</p>

          <div class="mm-actions">
            <Button
              variant="primary"
              class="mm-save-btn"
              data-testid="custom-save-btn"
              :disabled="customSaving"
              @click="saveCustom"
            >
              {{ customSaving ? '保存中…' : '保存并启用' }}
            </Button>
          </div>
        </div>
      </div>

      <div
        v-for="vendor in DOMESTIC_VENDOR_PRESETS"
        :key="vendor.key"
        class="mm-card"
        :class="{ 'mm-card-open': expandedVendor === vendor.key }"
      >
        <button type="button" class="mm-vendor-row" @click="toggleVendor(vendor)">
          <span class="mm-icon" :style="{ background: vendor.badgeBg }" v-html="vendor.svg" />
          <span class="mm-vendor-meta">
            <span class="mm-vendor-name">
              {{ vendor.name }}
              <span
                v-if="vendor.variants.some((v) => isProviderConfigured(v.id))"
                class="mm-dot-ok"
                title="已配置"
              >●</span>
            </span>
            <span class="mm-vendor-sub">{{ vendor.subtitle }}</span>
          </span>
          <Icon :name="expandedVendor === vendor.key ? 'chevron-up' : 'chevron-down'" size="md" />
        </button>

        <div v-if="expandedVendor === vendor.key" class="mm-form">
          <div v-if="vendor.variants.length > 1" class="mm-seg">
            <button
              v-for="(v, idx) in vendor.variants"
              :key="v.key"
              type="button"
              class="mm-seg-btn"
              :class="{ on: (variantIndexByVendor[vendor.key] ?? 0) === idx }"
              @click="selectVariant(vendor, idx)"
            >
              {{ v.label }}
            </button>
          </div>

          <template v-for="v in [variantFor(vendor)]" :key="v.id">
            <label class="mm-label">API 地址</label>
            <input
              v-model="forms[v.id]!.baseUrl"
              class="mm-input"
              type="text"
              spellcheck="false"
              autocapitalize="off"
              autocomplete="off"
            />

            <label class="mm-label">{{ v.local ? 'API Key（本地服务可留空）' : 'API Key' }}</label>
            <div class="mm-key-row">
              <input
                v-model="forms[v.id]!.apiKey"
                class="mm-input mm-key-input"
                :type="showKeyFor[v.id] ? 'text' : 'password'"
                :placeholder="v.keyPlaceholder"
                spellcheck="false"
                autocapitalize="off"
                autocomplete="off"
              />
              <button type="button" class="mm-eye-btn" @click="showKeyFor[v.id] = !showKeyFor[v.id]">
                {{ showKeyFor[v.id] ? '隐藏' : '显示' }}
              </button>
            </div>
            <p v-if="v.hint" class="mm-hint">{{ v.hint }}</p>

            <template v-if="v.local">
              <div class="mm-scan-row">
                <button type="button" class="mm-scan-btn" :disabled="scanningKey === v.id" @click="scanLocalServers(v)">
                  <Spinner v-if="scanningKey === v.id" size="sm" />
                  <span>{{ scanningKey === v.id ? '正在扫描本机端口…' : '扫描本机模型服务（自动填模型）' }}</span>
                </button>
              </div>
              <p v-if="forms[v.id]!.scanMessage" class="mm-hint" style="margin-top: 6px;">{{ forms[v.id]!.scanMessage }}</p>
            </template>

            <label class="mm-label">上下文窗口</label>
            <div class="mm-seg mm-ctx-seg" :data-local="v.local ? '1' : '0'">
              <button
                v-for="opt in contextOptionsFor(!!v.local)"
                :key="opt.value"
                type="button"
                class="mm-seg-btn mm-ctx-btn"
                :class="{ on: forms[v.id]!.contextSize === String(opt.value) }"
                @click="forms[v.id]!.contextSize = String(opt.value)"
              >{{ opt.label }}</button>
            </div>

            <div class="mm-models-head">
              <span class="mm-label mm-label-inline">选择模型（可多选）</span>
              <button
                type="button"
                class="mm-link-btn"
                :disabled="fetchingKey === v.id"
                @click="fetchOnlineModels(v)"
              >
                <Spinner v-if="fetchingKey === v.id" size="sm" />
                <span v-else>{{ forms[v.id]!.fetchedLoaded ? '重新拉取模型' : '在线拉取模型' }}</span>
              </button>
            </div>
            <div class="mm-chips">
              <button
                v-for="item in allModelsFor(v)"
                :key="item.model"
                type="button"
                class="mm-chip"
                :class="{ on: forms[v.id]!.selected[item.model] }"
                @click="toggleModel(v, item.model)"
              >
                <span class="mm-chip-name">{{ item.displayName }}</span>
                <span class="mm-chip-id">{{ item.model }}</span>
              </button>
            </div>

            <div class="mm-cap-toggles">
              <span class="mm-cap-title">自定义模型能力</span>
              <label class="mm-cap-label">
                <input type="checkbox" v-model="forms[v.id]!.customImage" />
                <span>图片理解</span>
              </label>
              <label class="mm-cap-label">
                <input type="checkbox" v-model="forms[v.id]!.customVideo" />
                <span>视频理解</span>
              </label>
              <label v-if="v.local" class="mm-cap-label">
                <input type="checkbox" v-model="forms[v.id]!.customReasoning" />
                <span>思考能力</span>
              </label>
            </div>
            <div class="mm-custom-row">
              <input
                v-model="forms[v.id]!.customInput"
                class="mm-input"
                type="text"
                placeholder="自定义模型 ID / 接入点 ep-..."
                autocapitalize="off"
                autocomplete="off"
                @keyup.enter="addCustomModel(v)"
              />
              <button type="button" class="mm-small-btn" @click="addCustomModel(v)">添加</button>
            </div>

            <p v-if="formErrors[v.id]" class="mm-error">{{ formErrors[v.id] }}</p>

            <div class="mm-actions">
              <Button
                variant="primary"
                class="mm-save-btn"
                :disabled="savingKey === v.id"
                @click="saveVariant(v)"
              >
                {{ savingKey === v.id ? '保存中…' : '保存并启用' }}
              </Button>
            </div>
          </template>
        </div>
      </div>
    </div>

    <div class="mm-section-head">
      <h3 class="mm-h3">已添加</h3>
      <Spinner v-if="listLoading" size="sm" />
    </div>

    <div v-if="customProviders.length === 0 && !listLoading" class="mm-empty">
      暂未添加
    </div>

    <div v-for="p in customProviders" :key="p.id" class="mm-saved-card">
      <div class="mm-saved-head">
        <div class="mm-saved-title">
          <span class="mm-saved-id">{{ p.displayName || p.id }}</span>
          <span class="mm-saved-type">{{ p.type }}</span>
        </div>
        <div class="mm-saved-actions">
          <button
            type="button"
            class="mm-edit-link"
            :data-edit-provider="p.id"
            @click="editSavedProvider(p)"
          >编辑</button>
          <button
            type="button"
            class="mm-danger-link"
            :disabled="deletingId === p.id"
            @click="removeProvider(p.id)"
          >
            {{ deletingId === p.id ? '删除中' : '删除' }}
          </button>
        </div>
      </div>
      <div class="mm-saved-url">{{ p.baseUrl || '默认地址' }}</div>
      <div class="mm-saved-models">
        <button
          v-for="item in modelsOfProvider(p)"
          :key="item.alias"
          type="button"
          class="mm-model-pill"
          :class="{ 'mm-model-pill-active': defaultModelId === item.alias }"
          @click="activateModel(item.alias)"
        >
          <Icon v-if="defaultModelId === item.alias" name="check" size="sm" />
          <span>{{ item.label }}</span>
        </button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.mm-wrap {
  padding: 4px 14px 28px;
  display: flex;
  flex-direction: column;
  gap: 12px;
  font-family: var(--font-ui);
  color: var(--color-text);
  background: var(--color-bg);
  flex: 1;
  min-height: 0;
  height: 100%;
  overflow-y: auto;
  -webkit-overflow-scrolling: touch;
  box-sizing: border-box;
}
.mm-banner {
  border: var(--p-hairline) solid var(--color-line);
  border-radius: var(--radius-lg, 12px);
  padding: 14px;
  background: var(--color-fill-1, var(--color-bg));
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.mm-banner-top {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}
.mm-badge {
  font-size: 11px;
  font-weight: var(--weight-medium, 500);
  padding: 3px 8px;
  border-radius: 999px;
  background: var(--color-accent-soft, rgba(0,0,0,0.06));
  color: var(--color-accent);
}
.mm-badge-green {
  color: var(--color-success, #22a06b);
  background: var(--color-success-soft, rgba(34, 160, 107, 0.12));
}
.mm-banner-desc {
  margin: 0;
  font-size: 12.5px;
  line-height: 1.6;
  color: var(--color-text-muted);
}
.mm-current {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--color-text);
  word-break: break-all;
}
.mm-current-warn {
  color: var(--color-warning, #d97706);
}
.mm-section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 6px;
  padding: 0 2px;
}
.mm-section-head-top {
  margin-top: 2px;
}
.mm-h3 {
  margin: 0;
  font-size: 14px;
  font-weight: var(--weight-semibold, 600);
}
.mm-count {
  font-size: 11px;
  color: var(--color-text-faint);
}
.mm-vendor-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.mm-card {
  border: var(--p-hairline) solid var(--color-line);
  border-radius: var(--radius-lg, 12px);
  background: var(--color-bg);
  overflow: hidden;
  transition: border-color 0.2s ease, box-shadow 0.25s ease, background-color 0.2s ease;
}
.mm-card:active {
  background: var(--color-fill-1);
}
.mm-card-open {
  border-color: var(--color-accent);
  box-shadow: 0 4px 16px rgba(26, 136, 255, 0.08);
}
.mm-vendor-row {
  width: 100%;
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 12px 14px;
  background: transparent;
  border: none;
  text-align: left;
  color: inherit;
  cursor: pointer;
}
.mm-icon {
  width: 36px;
  height: 36px;
  border-radius: 10px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  color: #fff;
}
.mm-icon :deep(svg) {
  width: 22px;
  height: 22px;
  display: block;
}
.mm-vendor-meta {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 3px;
}
.mm-vendor-name {
  font-size: 14px;
  font-weight: var(--weight-medium, 600);
  display: flex;
  align-items: center;
  gap: 6px;
}
.mm-dot-ok {
  color: var(--color-success, #22a06b);
  font-size: 11px;
}
.mm-vendor-sub {
  font-size: 11.5px;
  color: var(--color-text-faint);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.mm-form {
  border-top: var(--p-hairline) solid var(--color-line);
  padding: 12px 14px 14px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.mm-seg {
  display: flex;
  gap: 4px;
  padding: 3px;
  border-radius: 9px;
  background: var(--color-fill-2, rgba(127,127,127,0.12));
  margin-bottom: 4px;
}
.mm-seg-btn {
  flex: 1;
  border: none;
  background: transparent;
  padding: 7px 4px;
  font-size: 12px;
  border-radius: 7px;
  color: var(--color-text-muted);
  cursor: pointer;
  font-family: var(--font-ui);
  white-space: nowrap;
  transition: background-color 0.2s ease, color 0.2s ease, box-shadow 0.2s ease;
}
.mm-seg-btn.on {
  background: var(--color-bg);
  color: var(--color-text);
  font-weight: var(--weight-medium, 600);
  box-shadow: 0 1px 3px rgba(0,0,0,0.08);
}
.mm-label {
  font-size: 12px;
  color: var(--color-text-muted);
  margin-top: 4px;
}
.mm-label-inline {
  margin: 0;
}
.mm-input {
  width: 100%;
  height: 38px;
  box-sizing: border-box;
  padding: 0 10px;
  border-radius: 8px;
  border: var(--p-hairline) solid var(--color-line);
  background: var(--color-bg);
  color: var(--color-text);
  font-size: 13px;
  font-family: var(--font-ui);
  outline: none;
}
.mm-input {
  transition: border-color 0.2s ease, box-shadow 0.2s ease;
}
.mm-input:focus {
  border-color: var(--color-accent);
  box-shadow: 0 0 0 3px rgba(26, 136, 255, 0.12);
}
.mm-key-row {
  display: flex;
  gap: 8px;
  align-items: center;
}
.mm-key-input {
  flex: 1;
}
.mm-eye-btn {
  border: var(--p-hairline) solid var(--color-line);
  background: var(--color-bg);
  color: var(--color-text-muted);
  height: 38px;
  padding: 0 12px;
  border-radius: 8px;
  font-size: 12px;
  cursor: pointer;
}
.mm-hint {
  margin: 0;
  font-size: 11px;
  line-height: 1.5;
  color: var(--color-text-faint);
}
.mm-models-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 6px;
}
.mm-link-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  border: none;
  background: transparent;
  color: var(--color-accent);
  font-size: 12px;
  cursor: pointer;
  padding: 4px 0;
}
.mm-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 7px;
  max-height: 230px;
  overflow-y: auto;
}
.mm-chip {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 1px;
  padding: 7px 10px;
  border-radius: 9px;
  border: var(--p-hairline) solid var(--color-line);
  background: var(--color-bg);
  color: var(--color-text);
  cursor: pointer;
  text-align: left;
  max-width: 100%;
  transition: transform 0.14s ease, background-color 0.18s ease, border-color 0.18s ease;
}
.mm-chip:active {
  transform: scale(0.97);
}
.mm-chip.on {
  border-color: var(--color-accent);
  background: var(--color-accent-soft, rgba(0,0,0,0.05));
}
.mm-chip-name {
  font-size: 12px;
  font-weight: var(--weight-medium, 500);
}
.mm-chip-id {
  font-size: 10.5px;
  color: var(--color-text-faint);
  word-break: break-all;
}
.mm-cap-toggles {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 4px;
}
.mm-cap-title {
  font-size: 11.5px;
  color: var(--color-text-faint);
}
.mm-cap-label {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 12px;
  color: var(--color-text-muted);
}
.mm-ctx-seg { margin-top: 6px; margin-bottom: 6px; }
.mm-scan-row {
  margin-top: 10px;
}
.mm-scan-btn {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  padding: 10px 12px;
  border-radius: 10px;
  border: 1px solid rgba(26, 136, 255, 0.35);
  background: rgba(26, 136, 255, 0.08);
  color: #1a88ff;
  font-size: 13px;
  font-family: var(--font-ui);
  cursor: pointer;
}
.mm-scan-btn:active {
  transform: scale(0.985);
}
.mm-custom-row {
  display: flex;
  gap: 8px;
  margin-top: 2px;
}
.mm-custom-row .mm-input {
  flex: 1;
}
.mm-small-btn {
  padding: 0 14px;
  height: 38px;
  border-radius: 8px;
  border: var(--p-hairline) solid var(--color-line);
  background: var(--color-bg);
  color: var(--color-text);
  font-size: 12px;
  cursor: pointer;
}
.mm-error {
  margin: 4px 0 0;
  font-size: 12px;
  color: var(--color-error, #e5484d);
  word-break: break-all;
  line-height: 1.45;
}
.mm-actions {
  margin-top: 6px;
}
.mm-save-btn {
  width: 100%;
}
.mm-empty {
  font-size: 12px;
  color: var(--color-text-faint);
  line-height: 1.6;
  padding: 10px 12px;
  border-radius: 10px;
  background: var(--color-fill-1, rgba(127,127,127,0.06));
}
.mm-saved-card {
  border: var(--p-hairline) solid var(--color-line);
  border-radius: 10px;
  padding: 11px 12px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.mm-saved-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.mm-saved-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  font-weight: var(--weight-medium, 600);
}
.mm-saved-type {
  font-size: 10px;
  font-weight: normal;
  padding: 2px 6px;
  border-radius: 4px;
  background: var(--color-fill-2, rgba(127,127,127,0.12));
  color: var(--color-text-muted);
}
.mm-danger-link {
  border: none;
  background: transparent;
  color: var(--color-error, #e5484d);
  font-size: 12px;
  cursor: pointer;
}
.mm-saved-url {
  font-size: 11px;
  color: var(--color-text-faint);
  word-break: break-all;
}
.mm-saved-models {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 2px;
}
.mm-model-pill {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 5px 9px;
  border-radius: 999px;
  border: var(--p-hairline) solid var(--color-line);
  background: var(--color-bg);
  color: var(--color-text-muted);
  font-size: 11.5px;
  cursor: pointer;
}
.mm-model-pill-active {
  border-color: var(--color-accent);
  color: var(--color-accent);
  background: var(--color-accent-soft, rgba(0,0,0,0.05));
}

.mm-saved-actions {
  display: flex;
  align-items: center;
  gap: 12px;
}
.mm-edit-link {
  border: none;
  background: transparent;
  color: var(--color-accent, #1a88ff);
  font-size: 12px;
  cursor: pointer;
}
.mm-edit-link,
.mm-danger-link {
  display: inline-flex;
  align-items: center;
  height: 28px;
  padding: 0 4px;
}
.mm-editing-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 8px 10px;
  border-radius: 8px;
  background: var(--color-fill-1, rgba(26, 136, 255, 0.08));
  color: var(--color-text);
  font-size: 12px;
  margin-bottom: 6px;
}
.mm-reset-btn {
  height: 30px;
  padding: 0 10px;
  flex-shrink: 0;
}
</style>
