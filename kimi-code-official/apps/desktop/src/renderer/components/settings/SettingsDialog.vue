<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue';
import { useI18n } from 'vue-i18n';
import { useKimiWebClient } from '@moonshot-ai/app-client/client';
import type { AppSession } from '../../api/types';
import { serverEndpointLabel } from '../../api/config';
import { useDialogFocus } from '@moonshot-ai/app-components';
import { useConfirmDialog, useWorkspaceViews } from '@moonshot-ai/app-client/composables';
import LanguageSwitcher from './LanguageSwitcher.vue';
import { BrowserTabTitleSetting, FontSettingsPage, FontSettingsRow, GlobalAgentsMdSetting, useSettingsSubpage } from '@moonshot-ai/app-components';
import type { FontTarget } from '@moonshot-ai/app-core/composables';
import ShortcutsPanel from './ShortcutsPanel.vue';
import type { ShortcutActionId } from '../../../shared/action-ids';
import { usePlugins } from '@moonshot-ai/app-client/composables';
import { PluginsPanel, ProvidersPanel, HostsPanel, WorktreesPanel } from '@moonshot-ai/app-components';
import { canOpenInNative, listNativeOpenInApps, openInAppIcon, openTextFileInNative } from '../../lib/nativeOpenIn';
import { canPickWorkspaceDirectory, pickNativeFile } from '../../lib/nativeWorkspacePicker';
import { saveDefaultOpenInTarget, useDefaultOpenInTarget } from '@moonshot-ai/app-components';
import { canSetDockIconChoice, useDockIconChoice, type DockIconChoice } from '../../lib/dockIconChoice';
import {
  groupModelsByProvider,
  logWarn,
  nativePath,
  workspaceRootKey,
} from '@moonshot-ai/app-core/lib';
import { track } from '../../lib/track';
import DockIconPicker from './DockIconPicker.vue';
import BrowserSettingsTab from '../browser/BrowserSettingsTab.vue';
import { copyTextToClipboard, hasDesktopBridge, isLinuxDesktop, isMacosDesktop, isRcLocation, prefersNativeTitleBar, providerDisplayName } from '@moonshot-ai/app-core/lib';
import { useContextInspector, useSessionMentions, useSidebarTabs } from '@moonshot-ai/app-core/composables';
import { configStore, hostsStore, workspacesStore, modelsStore } from '@moonshot-ai/app-client/stores';
import { runningSendModeOptions, useActivityRunFolding, useInlineSlashTrigger, usePasteImageAutoMention, useRunningSendMode, useTurnFolding, type RunningSendMode, type SettingsHighlightKey } from '@moonshot-ai/app-client';
import { useVibrancy } from '../../composables/useVibrancy';
import { usePreventSystemSleep } from '../../composables/usePreventSystemSleep';
import { useTerminalScreenReader } from '../../composables/useTerminalScreenReader';
import { isSleepPreventionMode } from '../../../shared/prevent-sleep';
import { debugModeLockSource, downloadTraceLog, isDebugModeEnabled, setDebugModeEnabled } from '@moonshot-ai/app-client/trace';
import { useDebugContextOverlay, useUpdateStatus, type UpdateCheckResult } from '@moonshot-ai/app-client/composables';
import type { ColorScheme, FontScale } from '@moonshot-ai/app-client/client';
import type {
  AppConfig,
  AppConfigPatch,
  AppModel,
  ManagedQuotaResult,
  ManagedUserInfo,
  SecondaryModelConfigPatch,
} from '../../api/types';
import PlanUsageCard from './PlanUsageCard.vue';
import { SecondaryModelSettings } from '@moonshot-ai/app-components';
import { PlanUpgradeCard } from '@moonshot-ai/app-components';
import { Avatar, Badge, Button, Dialog, Icon, IconButton, SegmentedControl, Select, Switch, Tooltip } from '@moonshot-ai/app-ui';
import type { BrowserSettingsSection } from '../../../shared/browser-data';
import {
  visibleSettingsTabs,
  type SettingsTab,
  type SettingsTabDef,
} from '../../lib/settingsTabs';
import PhoneEngineSettings from './PhoneEngineSettings.vue';
import RemoteControlPanel from '../remote-control/RemoteControlPanel.vue';
import { useRemoteControl } from '../../composables/useRemoteControl';
import RuntimeEnvironmentDialog from './RuntimeEnvironmentDialog.vue';
import { createRuntimeEnvironmentVersionTrigger } from '../../lib/runtimeEnvironment';
import { useRuntimeEnvironment } from '../../composables/useRuntimeEnvironment';

const { t } = useI18n();
const providerCatalog = modelsStore();

const { vibrancy, setVibrancy } = useVibrancy();
const { preventSleepState, lidSleepStopped, setPreventSystemSleep, setPreventLidSleep } = usePreventSystemSleep();

const { sidebarTabs } = useSidebarTabs();
const { contextInspectorEnabled } = useContextInspector();

const { turnFolding, setTurnFolding } = useTurnFolding();
const { workspaceById } = useWorkspaceViews();
const { activityRunFolding, setActivityRunFolding } = useActivityRunFolding();
const { pasteImageAutoMention, setPasteImageAutoMention } = usePasteImageAutoMention();
const { inlineSlashTrigger, setInlineSlashTrigger } = useInlineSlashTrigger();
const { runningSendMode, setRunningSendMode } = useRunningSendMode();
const { terminalScreenReader, setTerminalScreenReader } = useTerminalScreenReader();

function onRunningSendModeChange(mode: RunningSendMode): void {
  setRunningSendMode(mode);
  track('settings_changed', { key: 'running-send-mode', value: mode, source_panel: 'settings' });
}

const runningSendOptions = computed(() => runningSendModeOptions(t));

const { sessionMentions } = useSessionMentions();
const desktopBridge = hasDesktopBridge();
const showAndroidNotes = (() => {
  try { return localStorage.getItem('kimi-force-desktop-ui') === '1'; } catch { return false; }
})();

const petBridgeSupported = (() => {
  try { return typeof (window as unknown as { KimiAndroid?: { setPetEnabled?: unknown } }).KimiAndroid?.setPetEnabled === 'function'; } catch { return false; }
})();
const petEnabled = ref<boolean>((() => {
  try {
    const b = (window as unknown as { KimiAndroid?: { getPetEnabled?: () => boolean } }).KimiAndroid;
    if (b && typeof b.getPetEnabled === 'function') return !!b.getPetEnabled();
  } catch {}
  try { return localStorage.getItem('kimi-pet-enabled') === '1'; } catch { return false; }
})());
const petEnableNote = ref('');
function onPetEnabledChange(val: boolean): void {
  petEnabled.value = val;
  petEnableNote.value = '';
  try { localStorage.setItem('kimi-pet-enabled', val ? '1' : '0'); } catch {}
  try {
    const bridge = (window as unknown as { KimiAndroid?: { setPetEnabled?: (v: boolean) => string } }).KimiAndroid;
    if (bridge && typeof bridge.setPetEnabled === 'function') {
      const msg = bridge.setPetEnabled(val);
      if (typeof msg === 'string' && msg.trim()) petEnableNote.value = msg.trim();
    }
  } catch {}
}
type PetFeatKey = 'pet_approval_alert' | 'pet_smart_avoid' | 'pet_mood_face';
type PetSizeLevel = 'large' | 'standard' | 'small';
const petSizeLevel = ref<PetSizeLevel>('standard');
const PET_FEAT_KEYS: PetFeatKey[] = ['pet_approval_alert', 'pet_smart_avoid', 'pet_mood_face'];
const petFeatState = ref<Record<PetFeatKey, boolean>>({
  pet_approval_alert: true,
  pet_smart_avoid: true,
  pet_mood_face: true,
});
function loadPetSizeLevel(): void {
  if (!petBridgeSupported) return;
  try {
    const b = (window as unknown as { KimiAndroid?: { getPetSizeLevel?: () => string } }).KimiAndroid;
    if (b && typeof b.getPetSizeLevel === 'function') {
      const lv = b.getPetSizeLevel();
      if (lv === 'large' || lv === 'small' || lv === 'standard') petSizeLevel.value = lv;
    }
  } catch {}
}
function onPetSizeChange(lv: PetSizeLevel): void {
  petSizeLevel.value = lv;
  try {
    const b = (window as unknown as { KimiAndroid?: { setPetSizeLevel?: (lv: PetSizeLevel) => void } }).KimiAndroid;
    if (b && typeof b.setPetSizeLevel === 'function') b.setPetSizeLevel(lv);
  } catch {}
}
function loadPetFeatures(): void {
  if (!petBridgeSupported) return;
  try {
    const b = (window as unknown as { KimiAndroid?: { getPetFeature?: (k: string) => boolean } }).KimiAndroid;
    if (b && typeof b.getPetFeature === 'function') {
      for (const k of PET_FEAT_KEYS) petFeatState.value[k] = !!b.getPetFeature(k);
    }
  } catch {}
  loadPetSizeLevel();
}
loadPetFeatures();
function onPetFeatureChange(k: PetFeatKey, val: boolean): void {
  petFeatState.value[k] = val;
  try {
    const b = (window as unknown as { KimiAndroid?: { setPetFeature?: (key: string, v: boolean) => void } }).KimiAndroid;
    if (b && typeof b.setPetFeature === 'function') b.setPetFeature(k, val);
  } catch {}
}

if (petBridgeSupported && typeof window !== 'undefined') {
  window.addEventListener('focus', () => {
    try {
      const b = (window as unknown as { KimiAndroid?: { getPetEnabled?: () => boolean } }).KimiAndroid;
      if (b && typeof b.getPetEnabled === 'function') petEnabled.value = !!b.getPetEnabled();
      loadPetFeatures();
    } catch {}
  });
}

const betaMasterState = computed(() => configStore().experimentalBeta);
const betaMasterEnabled = computed(() => betaMasterState.value?.enabled === true);
const betaMasterLockedByEnv = computed(() => betaMasterState.value?.source === 'env');
const labProfilePending = computed(() => !desktopBridge && betaMasterState.value === null);

function findExperimentalFeature(id: string) {
  return configStore().experimentalFeatures.find((feature) => feature.id === id);
}

const contextInspectorFeature = computed(() => findExperimentalFeature('context_inspector'));
const contextInspectorToggleEnabled = computed(
  () => contextInspectorFeature.value?.enabled ?? contextInspectorEnabled.value,
);
const contextInspectorLockedByEnv = computed(
  () => contextInspectorFeature.value?.source === 'env',
);
const contextInspectorLocked = computed(
  () =>
    contextInspectorLockedByEnv.value || betaMasterLockedByEnv.value || labProfilePending.value,
);

const promptPredictionFeature = computed(() => findExperimentalFeature('prompt_prediction'));
const promptPredictionEnabled = computed(
  () =>
    promptPredictionFeature.value?.enabled ??
    (betaMasterEnabled.value || configStore().experimentalFlags['prompt_prediction'] === true),
);
const promptPredictionLockedByEnv = computed(
  () => promptPredictionFeature.value?.source === 'env',
);
const promptPredictionLocked = computed(
  () =>
    promptPredictionLockedByEnv.value || betaMasterLockedByEnv.value || labProfilePending.value,
);

const notifyUserFeature = computed(() => findExperimentalFeature('notify_user'));
const notifyUserEnabled = computed(
  () => notifyUserFeature.value?.enabled ?? configStore().experimentalFlags['notify_user'] === true,
);
const notifyUserLockedByEnv = computed(() => notifyUserFeature.value?.source === 'env');
const notifyUserLocked = computed(() => notifyUserLockedByEnv.value || labProfilePending.value);

const waitForFeature = computed(() => findExperimentalFeature('wait_for'));
const waitForToggleEnabled = computed(
  () => waitForFeature.value?.enabled ?? configStore().experimentalFlags['wait_for'] === true,
);
const waitForLockedByEnv = computed(() => waitForFeature.value?.source === 'env');
const waitForLocked = computed(() => waitForLockedByEnv.value || labProfilePending.value);

const readMediaMergedFeature = computed(() => findExperimentalFeature('read_media_merged'));
const readMediaMergedToggleEnabled = computed(
  () => readMediaMergedFeature.value?.enabled ?? configStore().experimentalFlags['read_media_merged'] === true,
);
const readMediaMergedLockedByEnv = computed(() => readMediaMergedFeature.value?.source === 'env');
const readMediaMergedLocked = computed(() => readMediaMergedLockedByEnv.value || labProfilePending.value);

const sessionMentionsFeature = computed(() => findExperimentalFeature('session_mentions'));
const sessionMentionsToggleEnabled = computed(
  () => sessionMentionsFeature.value?.enabled ?? sessionMentions.value,
);
const sessionMentionsLockedByEnv = computed(
  () => sessionMentionsFeature.value?.source === 'env',
);
const sessionMentionsLocked = computed(
  () => sessionMentionsLockedByEnv.value || labProfilePending.value,
);

const sidebarTabsFeature = computed(() => findExperimentalFeature('sidebar_multi_tab'));
const sidebarTabsToggleEnabled = computed(
  () => sidebarTabsFeature.value?.enabled ?? sidebarTabs.value,
);
const sidebarTabsLockedByEnv = computed(
  () => sidebarTabsFeature.value?.source === 'env',
);
const sidebarTabsLocked = computed(() => sidebarTabsLockedByEnv.value || labProfilePending.value);

const towerFeature = computed(() => findExperimentalFeature('tower'));
const towerToggleEnabled = computed(
  () => towerFeature.value?.enabled ?? configStore().experimentalFlags['tower'] === true,
);
const towerLockedByEnv = computed(() => towerFeature.value?.source === 'env');
const towerLocked = computed(() => towerLockedByEnv.value || labProfilePending.value);

const autoReviewFeature = computed(() => findExperimentalFeature('auto_review'));
const autoReviewToggleEnabled = computed(
  () => autoReviewFeature.value?.enabled ?? configStore().experimentalFlags['auto_review'] === true,
);
const autoReviewLockedByEnv = computed(() => autoReviewFeature.value?.source === 'env');
const autoReviewLocked = computed(() => autoReviewLockedByEnv.value || labProfilePending.value);

async function onBetaMasterChange(on: boolean): Promise<void> {
  if (on) {
    const confirmed = await confirm({
      title: t('settings.lab.enableAllBetaConfirmTitle'),
      message: t('settings.lab.enableAllBetaConfirmMessage'),
      confirmLabel: t('settings.lab.enableAllBetaConfirmAction'),
      variant: 'primary',
    });
    if (!confirmed) return;
  }
  if (await configStore().setBetaFeaturesEnabled(on)) {
    track('settings_changed', { key: 'beta-features', value: on ? 'on' : 'off', source_panel: 'settings' });
  }
}

async function onContextInspectorChange(on: boolean): Promise<void> {
  if (await configStore().setExperimentalFlag('context_inspector', on)) {
    track('settings_changed', { key: 'context-inspector', value: on ? 'on' : 'off', source_panel: 'settings' });
  }
}

async function onPromptPredictionChange(on: boolean): Promise<void> {
  if (await configStore().setPromptPredictionEnabled(on)) {
    track('settings_changed', { key: 'prompt-prediction', value: on ? 'on' : 'off', source_panel: 'settings' });
  }
}

async function onNotifyUserChange(on: boolean): Promise<void> {
  if (await configStore().setNotifyUserEnabled(on)) {
    track('settings_changed', { key: 'notify-user', value: on ? 'on' : 'off', source_panel: 'settings' });
  }
}

async function onWaitForChange(on: boolean): Promise<void> {
  if (await configStore().setExperimentalFlag('wait_for', on)) {
    track('settings_changed', { key: 'wait-for', value: on ? 'on' : 'off', source_panel: 'settings' });
  }
}

async function onReadMediaMergedChange(on: boolean): Promise<void> {
  if (await configStore().setExperimentalFlag('read_media_merged', on)) {
    track('settings_changed', { key: 'read-media-merged', value: on ? 'on' : 'off', source_panel: 'settings' });
  }
}

async function onSessionMentionsChange(on: boolean): Promise<void> {
  if (await configStore().setExperimentalFlag('session_mentions', on)) {
    track('settings_changed', { key: 'session-mentions', value: on ? 'on' : 'off', source_panel: 'settings' });
  }
}

async function onSidebarTabsChange(on: boolean): Promise<void> {
  if (await configStore().setExperimentalFlag('sidebar_multi_tab', on)) {
    track('settings_changed', { key: 'sidebar-multi-tab', value: on ? 'on' : 'off', source_panel: 'settings' });
  }
}

async function onTowerChange(on: boolean): Promise<void> {
  if (await configStore().setExperimentalFlag('tower', on)) {
    track('settings_changed', { key: 'tower', value: on ? 'on' : 'off', source_panel: 'settings' });
  }
}

async function onAutoReviewChange(on: boolean): Promise<void> {
  if (await configStore().setExperimentalFlag('auto_review', on)) {
    track('settings_changed', { key: 'auto-review', value: on ? 'on' : 'off', source_panel: 'settings' });
    if (on && showAutoReviewFallbackNotice.value) {
      void confirm({
        title: t('settings.lab.autoReviewFallbackNoticeTitle'),
        message: t('settings.lab.autoReviewFallbackNoticeMessage'),
        confirmLabel: t('settings.lab.autoReviewFallbackNoticeConfirm'),
        variant: 'primary',
        hideCancel: true,
      });
    }
  }
}

function onColorScheme(scheme: ColorScheme): void {
  emit('setColorScheme', scheme);
}

function onFontScale(scale: FontScale): void {
  emit('setFontScale', scale);
}

function onVibrancyChange(on: boolean): void {
  setVibrancy(on);
  track('settings_changed', { key: 'vibrancy', value: on ? 'on' : 'off', source_panel: 'settings' });
}

const preventSleepBusy = ref(false);
const preventSystemSleepFailed = ref(false);

async function onPreventSystemSleepChange(mode: string): Promise<void> {
  if (!isSleepPreventionMode(mode) || preventSleepBusy.value) return;
  preventSleepBusy.value = true;
  preventSystemSleepFailed.value = false;
  try {
    await setPreventSystemSleep(mode);
  } catch {
    preventSystemSleepFailed.value = true;
    return;
  } finally {
    preventSleepBusy.value = false;
  }
  track('settings_changed', { key: 'prevent-system-sleep', value: mode, source_panel: 'settings' });
}

const preventLidSleepFailed = ref(false);

const lidSettingsVisible = computed(() => preventSleepState.system !== 'allow-sleep');

const preventLidSleepHint = computed(() => {
  if (!preventSleepState.lidSupported) return t('settings.preventLidSleepUnsupported');
  if (preventLidSleepFailed.value || lidSleepStopped.value) return t('settings.preventLidSleepFailed');
  return t('settings.preventLidSleepDesc');
});

async function onPreventLidSleepChange(on: boolean): Promise<void> {
  if (preventSleepBusy.value) return;
  preventSleepBusy.value = true;
  preventLidSleepFailed.value = false;
  try {
    await setPreventLidSleep(on);
  } catch {
    preventLidSleepFailed.value = true;
    return;
  } finally {
    preventSleepBusy.value = false;
  }
  track('settings_changed', { key: 'prevent-lid-sleep', value: on ? 'on' : 'off', source_panel: 'settings' });
}

async function onPreventLidSleepRepair(): Promise<void> {
  if (preventSleepBusy.value) return;
  preventSleepBusy.value = true;
  preventLidSleepFailed.value = false;
  try {
    await setPreventLidSleep(preventSleepState.lid);
  } catch {
    preventLidSleepFailed.value = true;
  } finally {
    preventSleepBusy.value = false;
  }
}

const nativeTitleBar = ref(prefersNativeTitleBar);

function nativeTitleBarBridge():
  | { setLinuxNativeTitleBar?: (enabled: boolean) => Promise<{ status: string }> }
  | undefined {
  return (window as typeof window & { kimiDesktop?: { setLinuxNativeTitleBar?: (enabled: boolean) => Promise<{ status: string }> } })
    .kimiDesktop;
}

async function onNativeTitleBarChange(on: boolean): Promise<void> {
  const bridge = nativeTitleBarBridge();
  if (on === nativeTitleBar.value || !bridge?.setLinuxNativeTitleBar) return;
  const ok = await confirm({
    title: t('settings.nativeTitleBarRestartTitle'),
    message: t('settings.nativeTitleBarRestartMessage'),
    confirmLabel: t('settings.nativeTitleBarRestartConfirm'),
  });
  if (!ok) return;
  const result = await bridge.setLinuxNativeTitleBar(on);
  if (result.status !== 'relaunching') return;
  nativeTitleBar.value = on;
  track('settings_changed', { key: 'native-title-bar', value: on ? 'on' : 'off', source_panel: 'settings' });
}

function onNotifyChange(on: boolean): void {
  emit('setNotify', on);
  track('settings_changed', { key: 'notifications', value: on ? 'on' : 'off', source_panel: 'settings' });
}

const props = defineProps<{
  colorScheme: ColorScheme;
  fontScale: FontScale;
  managedProviderStatus?: string | null;
  managedUserInfo?: ManagedUserInfo | null;
  onFetchUsage: () => Promise<ManagedQuotaResult>;
  notify: boolean;
  notifyPermission?: string;
  notifySound: boolean;
  config?: AppConfig | null;
  models?: AppModel[];
  configSaving?: boolean;
  /** Tab to open on (default 'general'); deep links like the onboarding
      custom-provider entry land on 'providers'. Read once at mount. */
  initialTab?: SettingsTab;
  highlightKey?: SettingsHighlightKey;
  initialBrowserSection?: BrowserSettingsSection;
  initialShortcutAction?: ShortcutActionId;
  serverVersion?: string;
}>();

const emit = defineEmits<{
  setColorScheme: [colorScheme: ColorScheme];
  setFontScale: [scale: FontScale];
  setNotify: [on: boolean];
  setNotifySound: [on: boolean];
  login: [];
  logout: [];
  updateConfig: [patch: AppConfigPatch];
  openBrowserUrl: [url: string];
  createProject: [hostId: string];
  close: [];
}>();

const signedIn = computed(() => props.managedProviderStatus === 'authenticated');
const rcMode = isRcLocation(window.location);

const accountName = computed(() => {
  if (!signedIn.value) return t('sidebar.notSignedIn');
  return props.managedUserInfo?.nickname || t('sidebar.defaultUserName');
});

const accountLevel = computed(() => props.managedUserInfo?.userLevelName?.trim() ?? '');

const accountSubtitle = computed(() =>
  signedIn.value ? t('settings.signedIn') : t('settings.signedOutHint'),
);

const activeTab = ref<SettingsTab>(
  props.initialTab === 'phone' && !petBridgeSupported
    ? 'general'
    : (props.initialTab ?? (props.highlightKey === 'running-send-mode' ? 'agent' : 'general')),
);
const runningSendRowRef = ref<HTMLElement | null>(null);
const highlightedSetting = ref<SettingsHighlightKey | null>(null);
let highlightTimer: ReturnType<typeof setTimeout> | null = null;

function clearHighlightTimer(): void {
  if (highlightTimer !== null) {
    clearTimeout(highlightTimer);
    highlightTimer = null;
  }
}

function prefersReducedMotion(): boolean {
  return (
    typeof window !== 'undefined' &&
    typeof window.matchMedia === 'function' &&
    window.matchMedia('(prefers-reduced-motion: reduce)').matches
  );
}

function triggerSettingHighlight(key: SettingsHighlightKey | undefined): void {
  clearHighlightTimer();
  if (!key) {
    highlightedSetting.value = null;
    return;
  }
  if (key === 'running-send-mode' && activeTab.value !== 'agent') {
    activeTab.value = 'agent';
  }
  highlightedSetting.value = key;
  void nextTick(() => {
    const el = key === 'running-send-mode' ? runningSendRowRef.value : null;
    el?.scrollIntoView?.({
      block: 'center',
      behavior: prefersReducedMotion() ? 'auto' : 'smooth',
    });
  });
  highlightTimer = setTimeout(() => {
    highlightedSetting.value = null;
    highlightTimer = null;
  }, 2200);
}

watch(
  () => props.highlightKey,
  (key) => {
    triggerSettingHighlight(key);
  },
);

const bodyScrolling = ref(false);
let bodyScrollHideTimer: ReturnType<typeof setTimeout> | null = null;

function onBodyScroll(): void {
  bodyScrolling.value = true;
  if (bodyScrollHideTimer) clearTimeout(bodyScrollHideTimer);
  bodyScrollHideTimer = setTimeout(() => {
    bodyScrolling.value = false;
    bodyScrollHideTimer = null;
  }, 900);
}

const { state: pluginsState, probeSupport: probePluginSupport } = usePlugins();
const remoteControl = useRemoteControl();
function onOpenPhoneSettingsTabEvent(): void {
  if (petBridgeSupported) activeTab.value = 'phone';
}

onMounted(() => {
  void probePluginSupport();
  window.addEventListener('kimi-open-phone-settings', onOpenPhoneSettingsTabEvent);
});
onUnmounted(() => {
  window.removeEventListener('kimi-open-phone-settings', onOpenPhoneSettingsTabEvent);
});
const forceDesktopApiOnly = (() => {
  try {
    return typeof window !== 'undefined' && window.localStorage?.getItem('kimi-force-desktop-ui') === '1';
  } catch {
    return false;
  }
})();
const visibleTabs = computed<SettingsTabDef[]>(() => {
  const base = visibleSettingsTabs(desktopBridge, pluginsState.unsupported).filter(
    (tb) => !forceDesktopApiOnly || (tb.id !== 'account' && tb.id !== 'remoteControl'),
  );
  if (petBridgeSupported) {
    const phoneDef: SettingsTabDef = { id: 'phone', labelKey: 'settings.tabs.phone', icon: 'device-mobile' };
    const gi = base.findIndex((tb) => tb.id === 'general');
    return [...base.slice(0, gi + 1), phoneDef, ...base.slice(gi + 1)];
  }
  return base;
});
watch(
  () => pluginsState.unsupported,
  (unsupported) => {
    if (unsupported && activeTab.value === 'plugins') activeTab.value = 'general';
  },
);

const USER_AGREEMENT_URL = 'https://www.kimi.com/user/agreement/modelUse?version=v2';
const PRIVACY_POLICY_URL = 'https://www.kimi.com/user/agreement/userPrivacy?version=v2';

function openAgreement(url: string): void {
  window.open(url, '_blank', 'noopener');
}

const dialogRef = ref<HTMLElement | null>(null);
useDialogFocus(dialogRef);

const { isConfirmOpen, confirm } = useConfirmDialog();

function handleKeydown(e: KeyboardEvent): void {
  if (e.key === 'Escape' && !e.defaultPrevented && !isConfirmOpen.value && !remoteControl.conflictDialogOpen.value && !runtimeEnvironmentOpen.value) {
    e.stopPropagation();
    void requestClose();
  }
}
onMounted(() => {
  document.addEventListener('keydown', handleKeydown);
  if (props.highlightKey) triggerSettingHighlight(props.highlightKey);
});
onUnmounted(() => {
  document.removeEventListener('keydown', handleKeydown);
  if (bodyScrollHideTimer) clearTimeout(bodyScrollHideTimer);
  clearHighlightTimer();
});

const openInAppOptions = ref<Array<{ value: string; label: string; icon?: string }> | null>(null);
const defaultOpenInApp = useDefaultOpenInTarget();

function onDefaultOpenInChange(appId: string): void {
  saveDefaultOpenInTarget(appId);
  track('settings_changed', { key: 'open-in-default', value: appId === '' ? 'auto' : appId, source_panel: 'settings' });
}

const openInSelectValue = computed(() => {
  const options = openInAppOptions.value ?? [];
  const current = defaultOpenInApp.value;
  return current !== null && options.some((o) => o.value === current)
    ? current
    : (options[0]?.value ?? '');
});

onMounted(async () => {
  if (!canOpenInNative()) return;
  const apps = await listNativeOpenInApps();
  if (apps.length === 0) return;
  openInAppOptions.value = apps.map((app) => ({
    value: app.id,
    label: app.label,
    icon: openInAppIcon(app.id) || undefined,
  }));
});

const dockIconChoice = useDockIconChoice();
const showDockIconRow = isMacosDesktop && canSetDockIconChoice();

function onDockIconChange(value: DockIconChoice): void {
  dockIconChoice.value = value;
  track('settings_changed', { key: 'dock-icon', value, source_panel: 'settings' });
}

function exportLog(): void {
  downloadTraceLog();
}

const brandLabelText = (() => {
  try {
    const b = new URLSearchParams(window.location.search).get('brand') || window.localStorage?.getItem('kimi-app-brand') || 'KimiCoder';
    return b === 'KimiCode' ? 'Kimi Code' : 'KimiCoder';
  } catch {
    return 'KimiCoder';
  }
})();

const appVersionText = (() => {
  if (forceDesktopApiOnly) {
    try {
      const hostBridge = (window as unknown as { DshBridge?: { getHostVersionName?: () => string } }).DshBridge;
      if (hostBridge?.getHostVersionName) return hostBridge.getHostVersionName();
      const raw = (window as unknown as { KimiAndroid?: { getAppInfo: () => string } }).KimiAndroid?.getAppInfo?.();
      const v = raw ? (JSON.parse(raw) as { versionName?: string }).versionName : undefined;
      if (v) return v;
    } catch {
      // fallback below
    }
    return '1.0';
  }
  return typeof __KIMI_CLIENT_VERSION__ === 'string' && __KIMI_CLIENT_VERSION__.trim()
    ? __KIMI_CLIENT_VERSION__
    : '-';
})();

const runtimeEnv = useRuntimeEnvironment();
const runtimeEnvironmentOpen = ref(false);

async function openRuntimeEnvironment(): Promise<void> {
  await runtimeEnv.refreshState();
  if (!runtimeEnv.available.value) return;
  runtimeEnvironmentOpen.value = true;
}

const onAppVersionClick = createRuntimeEnvironmentVersionTrigger(openRuntimeEnvironment);

const daemonEndpoint = serverEndpointLabel();
const copiedServerVersion = ref(false);
const copiedServerAddress = ref(false);

function copyServerVersion(): void {
  if (!props.serverVersion) return;
  void copyTextToClipboard(props.serverVersion).then((ok) => {
    if (!ok) return;
    copiedServerVersion.value = true;
    setTimeout(() => { copiedServerVersion.value = false; }, 1500);
  });
}

function copyServerAddress(): void {
  void copyTextToClipboard(daemonEndpoint).then((ok) => {
    if (!ok) return;
    copiedServerAddress.value = true;
    setTimeout(() => { copiedServerAddress.value = false; }, 1500);
  });
}

const copiedQq = ref(false);
function copyQqNumber(): void {
  void copyTextToClipboard('2053157713').then((ok) => {
    if (!ok) return;
    copiedQq.value = true;
    setTimeout(() => { copiedQq.value = false; }, 1500);
  });
}

const updateTracker = useUpdateStatus();
const { debugContextVisible, setDebugContextVisible } = useDebugContextOverlay();
const checkingUpdate = ref(false);
const checkResult = ref<UpdateCheckResult | null>(null);

function onAutoDownloadChange(on: boolean): void {
  updateTracker.setAutoDownload(on, 'settings');
}

async function onCheckUpdate(): Promise<void> {
  if (checkingUpdate.value) return;
  checkingUpdate.value = true;
  checkResult.value = null;
  try {
    checkResult.value = await updateTracker.checkAndOpen();
  } finally {
    checkingUpdate.value = false;
  }
}

const checkResultText = computed(() => {
  const result = checkResult.value;
  if (result === null) return '';
  switch (result.outcome) {
    case 'available':
      if (updateTracker.status.value.state === 'downloaded') {
        return t('settings.updateCheckDownloaded', { version: result.version ?? '' });
      }
      if (updateTracker.status.value.state === 'downloading' || updateTracker.autoDownload.value) {
        return t('settings.updateCheckAvailableAuto', { version: result.version ?? '' });
      }
      return t('settings.updateCheckAvailable', { version: result.version ?? '' });
    case 'latest':
      return t('settings.updateCheckLatest');
    case 'unsupported':
      return t('settings.updateCheckUnsupported');
    case 'error':
      return t('settings.updateCheckFailed');
  }
});

type ModelOption = { id: string; label: string; provider: string };

const modelOptions = computed<ModelOption[]>(() => {
  const byId = new Map<string, ModelOption>();
  for (const model of props.models ?? []) {
    byId.set(model.id, {
      id: model.id,
      label: model.displayName ?? model.model ?? model.id,
      provider: model.provider,
    });
  }
  for (const [id, raw] of Object.entries(props.config?.models ?? {})) {
    if (byId.has(id)) continue;
    const provider = extractConfigModelProvider(raw);
    byId.set(id, {
      id,
      label: formatConfigModelLabel(id, raw, provider),
      provider: provider ?? id,
    });
  }
  return Array.from(byId.values());
});

const modelGroups = computed(() =>
  groupModelsByProvider(modelOptions.value, t, providerCatalog.providers),
);

function extractConfigModelProvider(raw: unknown): string | undefined {
  if (!raw || typeof raw !== 'object') return undefined;
  const source = raw as Record<string, unknown>;
  const provider = typeof source['provider'] === 'string' ? source['provider'] : undefined;
  return provider;
}

function formatConfigModelLabel(id: string, raw: unknown, provider?: string): string {
  if (!raw || typeof raw !== 'object') return id;
  const source = raw as Record<string, unknown>;
  const model = typeof source['model'] === 'string' ? source['model'] : undefined;
  const resolvedProvider = provider ?? extractConfigModelProvider(raw);
  if (model && resolvedProvider) return `${id} (${providerDisplayName(resolvedProvider, t, providerCatalog.providers)}/${model})`;
  if (model) return `${id} (${model})`;
  return id;
}

const modelInfoById = computed(() =>
  Object.fromEntries((props.models ?? []).map((model) => [model.id, model])),
);

const effectiveConfig = computed(() => configStore().config ?? props.config ?? null);
const hasConfiguredAutoReview = computed(() => {
  const model = effectiveConfig.value?.autoReview?.model;
  return typeof model === 'string' && model.trim().length > 0;
});
const showAutoReviewFallbackNotice = computed(
  () => !signedIn.value && !hasConfiguredAutoReview.value,
);

function updateSecondaryModel(patch: SecondaryModelConfigPatch | null): void {
  emit('updateConfig', { secondaryModel: patch });
}

function toggleTelemetry(): void {
  const enabled = props.config?.telemetry !== false;
  track('telemetry_consent_changed', { enabled: !enabled });
  emit('updateConfig', { telemetry: !enabled } as Partial<AppConfig>);
}

function setSessionRatingPrompts(enabled: boolean): void {
  emit('updateConfig', { disableFeedbackSurvey: !enabled } as Partial<AppConfig>);
}

function toggleAutoSessionTitle(): void {
  const enabled = props.config?.autoSessionTitle !== false;
  emit('updateConfig', { autoSessionTitle: !enabled } as Partial<AppConfig>);
}

const globalAgentsMdSettingRef = ref<InstanceType<typeof GlobalAgentsMdSetting> | null>(null);
const globalAgentsMdOpen = ref(false);

async function setTab(tab: SettingsTab): Promise<void> {
  if (tab !== activeTab.value) {
    if (globalAgentsMdOpen.value && !(await globalAgentsMdSettingRef.value?.confirmDiscard())) return;
    clearHighlightTimer();
    highlightedSetting.value = null;
  }
  activeTab.value = tab;
}

async function confirmDiscard(): Promise<boolean> {
  if (globalAgentsMdOpen.value && !(await globalAgentsMdSettingRef.value?.confirmDiscard())) return false;
  return true;
}

async function requestClose(): Promise<void> {
  if (!(await confirmDiscard())) return;
  emit('close');
}

const bodyRef = ref<HTMLElement | null>(null);
const fontPage = useSettingsSubpage<FontTarget>(() => bodyRef.value);
const fontPageTarget = fontPage.page;
watch(activeTab, () => {
  fontPage.reset();
  globalAgentsMdSettingRef.value?.reset();
});

const client = useKimiWebClient();

const showPlanUpgrade = computed(() => signedIn.value && client.managedMembership.value === 'free');

const archivedItems = ref<AppSession[]>([]);
const archivedLoading = ref(false);
const archivedLoaded = ref(false);
const archiveQuery = ref('');
const archiveWsFilter = ref<string>('all');
const archiveSort = ref<'archived-desc' | 'created-desc' | 'name-asc'>('archived-desc');

async function loadAllArchived(): Promise<void> {
  if (archivedLoading.value || archivedLoaded.value) return;
  archivedLoading.value = true;
  try {
    archivedItems.value = await client.loadArchivedSessions();
    archivedLoaded.value = true;
  } catch (err) {
    logWarn('loadAllArchived failed', err);
  } finally {
    archivedLoading.value = false;
  }
}

watch(
  activeTab,
  (tab) => {
    if (tab === 'archived' && !archivedLoaded.value) {
      void loadAllArchived();
    }
  },
  { immediate: true },
);

function archiveWorkspaceOf(session: AppSession): { id: string; label: string; path?: string } {
  const id = workspacesStore().workspaceIdForSession(session);
  const workspace = workspacesStore().workspaces.find((w) => w.id === id);
  if (workspace === undefined) return { id: workspaceRootKey(session.cwd), label: nativePath(session.cwd) };
  const shortPath = workspaceById.value.get(id)?.shortPath ?? nativePath(workspace.root);
  return { id, label: workspace.name, path: hostsStore().workspacePathLabel({ shortPath, hostId: workspace.hostId }, t) };
}

const archiveWorkspaces = computed(() => {
  const workspaces = new Map(archivedItems.value.map(archiveWorkspaceOf).map((workspace) => [workspace.id, workspace]));
  return Array.from(workspaces.values(), ({ id, label, path }) => ({ value: id, label, description: path }))
    .sort((a, b) => a.label.localeCompare(b.label));
});
const archiveWorkspaceSelectOptions = computed(() => [
  { value: 'all', label: t('settings.archivedAllWorkspaces') },
  ...archiveWorkspaces.value,
]);

const filteredArchived = computed<AppSession[]>(() => {
  const q = archiveQuery.value.trim().toLowerCase();
  let rows = archivedItems.value.filter((s) => s.archived === true && !client.isSessionDeleted(s.id));
  if (archiveWsFilter.value !== 'all') {
    rows = rows.filter((s) => archiveWorkspaceOf(s).id === archiveWsFilter.value);
  }
  if (q) rows = rows.filter((s) => s.title.toLowerCase().includes(q));
  rows = rows.slice();
  if (archiveSort.value === 'archived-desc') {
    rows.sort((a, b) =>
      (b.archivedAt ?? b.updatedAt).localeCompare(a.archivedAt ?? a.updatedAt),
    );
  } else if (archiveSort.value === 'created-desc') {
    rows.sort((a, b) => b.createdAt.localeCompare(a.createdAt));
  } else {
    rows.sort((a, b) => a.title.localeCompare(b.title, 'zh'));
  }
  return rows;
});

const groupedArchived = computed<{ id: string; label: string; path?: string; items: AppSession[] }[]>(() => {
  const map = new Map<string, { id: string; label: string; path?: string; items: AppSession[] }>();
  for (const s of filteredArchived.value) {
    const workspace = archiveWorkspaceOf(s);
    const group = map.get(workspace.id) ?? { ...workspace, items: [] };
    group.items.push(s);
    map.set(workspace.id, group);
  }
  return Array.from(map.values());
});

async function onRestore(id: string): Promise<void> {
  const ok = await client.restoreSession(id);
  if (ok) {
    archivedItems.value = archivedItems.value.filter((s) => s.id !== id);
  }
}

async function onDeleteArchived(s: AppSession): Promise<void> {
  await client.deleteSessionWithToast(s.id, { title: s.title, worktree: s.worktree });
  if (client.isSessionDeleted(s.id)) {
    archivedItems.value = archivedItems.value.filter((x) => x.id !== s.id);
  }
}

function openWorktreeSession(sessionId: string): void {
  emit('close');
  void client.selectSession(sessionId);
}

function archiveTime(iso: string): string {
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return iso;
  const pad = (n: number): string => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

defineExpose({ confirmDiscard });
</script>

<template>
  <Dialog :open="true" :close-on-esc="false" forward-esc :aria-label="t('settings.title')" size="xl" height="fixed" :panel-class="'settings-dialog'" :panel-style="fontPage.fitHeight.value === null ? undefined : { height: `${fontPage.fitHeight.value}px` }" :padded="false" level="grouped" @close="requestClose">
    <div ref="dialogRef" class="sd">
      <nav class="settings-tabs" role="tablist" :aria-label="t('settings.title')">
        <header class="settings-tabs-header">
          <h2 class="settings-dialog-title">{{ t('settings.title') }}</h2>
        </header>
        <div class="settings-tab-list">
          <button
            v-for="tb in visibleTabs"
            :key="tb.id"
            type="button"
            class="tab"
            role="tab"
            :aria-selected="activeTab === tb.id"
            :class="{ on: activeTab === tb.id }"
            @click="setTab(tb.id)"
          >
            <Icon :name="tb.icon" size="md" />
            <span>{{ tb.id === 'phone' ? '手机与引擎' : t(tb.labelKey) }}</span>
          </button>
        </div>
      </nav>

      <section class="settings-region">
        <header class="settings-region-header">
          <IconButton size="sm" :label="t('settings.close')" :tooltip="t('settings.close')" @click="requestClose">
            <Icon name="close" size="md" />
          </IconButton>
        </header>
        <div ref="bodyRef" class="body" :class="{ scrolling: bodyScrolling }" @scroll="onBodyScroll">
        <section v-show="activeTab === 'general'" class="panel">
          <FontSettingsPage v-if="fontPageTarget" :key="fontPageTarget" :target="fontPageTarget" @back="fontPage.back()" />
          <div v-show="!fontPageTarget" class="panel-sections">
          <section class="sec">
            <h3 class="sec-title">{{ t('settings.appearance') }}</h3>
            <div class="settings-group">
            <div class="row">
              <span class="rlabel">
                {{ t('theme.colorSchemeLabel') }}
                <span class="hint">{{ t('settings.colorSchemeHint') }}</span>
              </span>
              <SegmentedControl
                class="theme-scheme-seg"
                :model-value="colorScheme"
                :options="[
                  { value: 'light', label: t('theme.light'), icon: 'light-mode' },
                  { value: 'dark', label: t('theme.dark'), icon: 'dark-mode' },
                  { value: 'phantom', label: t('theme.phantom'), icon: 'aurora' },
                  { value: 'system', label: t('theme.system') },
                ]"
                @update:model-value="onColorScheme($event as ColorScheme)"
              />
            </div>
            <div v-if="petBridgeSupported" class="row pet-toggle-row">
              <span class="rlabel">
                启用桌宠
                <span class="hint">{{ petEnableNote || '吉祥物常驻屏幕并轻轻呼吸摆动；非手机操控时点击蓝球直接回到 KimiCoder' }}</span>
              </span>
              <Switch
                :model-value="petEnabled"
                label="启用桌宠"
                @update:model-value="onPetEnabledChange"
              />
            </div>
            <template v-if="petBridgeSupported">
              <div class="row pet-toggle-row pet-size-row" data-testid="pet-size-row">
                <span class="rlabel">桌宠大小<span class="hint">调整小精灵整体尺寸：大为标准的 140%，小为标准的 70%</span></span>
                <div class="pet-size-seg" role="group" aria-label="桌宠大小">
                  <button type="button" class="pet-size-btn" :class="{ on: petSizeLevel === 'large' }" data-testid="pet-size-large" @click="onPetSizeChange('large')">大</button>
                  <button type="button" class="pet-size-btn" :class="{ on: petSizeLevel === 'standard' }" data-testid="pet-size-standard" @click="onPetSizeChange('standard')">标准</button>
                  <button type="button" class="pet-size-btn" :class="{ on: petSizeLevel === 'small' }" data-testid="pet-size-small" @click="onPetSizeChange('small')">小</button>
                </div>
              </div>
              <div class="row pet-toggle-row">
                <span class="rlabel">审批 / 卡住提醒<span class="hint">有待审批工具或任务长时间无进展时，小精灵跳动提醒并切换提醒表情</span></span>
                <Switch :model-value="petFeatState.pet_approval_alert" label="审批 / 卡住提醒" @update:model-value="onPetFeatureChange('pet_approval_alert', $event)" />
              </div>
              <div class="row pet-toggle-row">
                <span class="rlabel">键盘避让与贴边偷看<span class="hint">自动躲开键盘；连续 5 分钟无交互时悄悄贴边只露半张脸</span></span>
                <Switch :model-value="petFeatState.pet_smart_avoid" label="键盘避让与贴边偷看" @update:model-value="onPetFeatureChange('pet_smart_avoid', $event)" />
              </div>
              <div class="row pet-toggle-row">
                <span class="rlabel">任务阶段情绪表情<span class="hint">思考、执行手机操作、报错、等待提醒时切换不同的小表情动作</span></span>
                <Switch :model-value="petFeatState.pet_mood_face" label="任务阶段情绪表情" @update:model-value="onPetFeatureChange('pet_mood_face', $event)" />
              </div>
            </template>
            <div class="row language-row">
              <span class="rlabel">
                {{ t('sidebar.language') }}
                <span class="hint">{{ t('settings.languageHint') }}</span>
              </span>
              <LanguageSwitcher />
            </div>
            <BrowserTabTitleSetting v-if="!desktopBridge" source-panel="settings" />
            <label v-if="isMacosDesktop" class="row">
              <span class="rlabel">
                {{ t('settings.vibrancy') }}
                <span class="hint">{{ t('settings.vibrancyHint') }}</span>
              </span>
              <Switch
                :model-value="vibrancy"
                :label="t('settings.vibrancy')"
                @update:model-value="onVibrancyChange"
              />
            </label>
            <label v-if="isLinuxDesktop" class="row">
              <span class="rlabel">
                {{ t('settings.nativeTitleBar') }}
                <span class="hint">{{ t('settings.nativeTitleBarHint') }}</span>
              </span>
              <Switch
                :model-value="nativeTitleBar"
                :label="t('settings.nativeTitleBar')"
                @update:model-value="onNativeTitleBarChange"
              />
            </label>
            <div v-if="showDockIconRow" class="row">
              <span class="rlabel">
                {{ t('settings.appIcon') }}
                <span class="hint">{{ t('settings.appIconHint') }}</span>
              </span>
              <DockIconPicker :model-value="dockIconChoice" @update:model-value="onDockIconChange" />
            </div>
            </div>
          </section>

          <section class="sec">
            <h3 class="sec-title">{{ t('settings.fonts') }}</h3>
            <div class="settings-group">
            <div class="row font-size-row">
              <span class="rlabel">
                {{ t('settings.uiFontSize') }}
                <span class="hint">{{ t('settings.uiFontSizeHint') }}</span>
              </span>
              <SegmentedControl
                :model-value="fontScale"
                :options="[
                  { value: 'small', label: t('settings.uiFontSizeSmall') },
                  { value: 'medium', label: t('settings.uiFontSizeMedium') },
                  { value: 'large', label: t('settings.uiFontSizeLarge') },
                  { value: 'xlarge', label: t('settings.uiFontSizeXlarge') },
                ]"
                :aria-label="t('settings.uiFontSize')"
                @update:model-value="onFontScale($event as FontScale)"
              />
            </div>
            <FontSettingsRow target="ui" @open="fontPage.open" />
            <FontSettingsRow target="transcript" @open="fontPage.open" />
            <FontSettingsRow target="code" @open="fontPage.open" />
            <FontSettingsRow v-if="desktopBridge" target="terminal" @open="fontPage.open" />
            </div>
          </section>

          <section v-if="desktopBridge" class="sec">
            <h3 class="sec-title">{{ t('settings.sleep') }}</h3>
            <div class="settings-group">
            <div class="row">
              <span class="rlabel">
                {{ t('settings.preventSystemSleep') }}
                <span class="hint">{{ t('settings.preventSystemSleepDesc') }}</span>
                <span v-if="preventSystemSleepFailed" class="hint" role="alert">{{ t('settings.preventSystemSleepFailed') }}</span>
              </span>
              <div class="select-wrap">
                <Select
                  :model-value="preventSleepState.system"
                  :aria-label="t('settings.preventSystemSleep')"
                  :disabled="preventSleepBusy"
                  :options="[
                    { value: 'allow-sleep', label: t('settings.sleepModeAllow'), description: t('settings.sleepModeAllowDesc') },
                    { value: 'prevent-app-suspension', label: t('settings.sleepModeSystem'), description: t('settings.sleepModeSystemDesc') },
                    { value: 'prevent-display-sleep', label: t('settings.sleepModeDisplay'), description: t('settings.sleepModeDisplayDesc') },
                  ]"
                  @update:model-value="onPreventSystemSleepChange"
                />
              </div>
            </div>
            <label v-if="lidSettingsVisible" class="row">
              <span class="rlabel">
                {{ t('settings.preventLidSleep') }}
                <span class="hint">{{ preventLidSleepHint }}</span>
              </span>
              <Switch
                :model-value="preventSleepState.lid"
                :label="t('settings.preventLidSleep')"
                :disabled="!preventSleepState.lidSupported || preventSleepBusy"
                @update:model-value="onPreventLidSleepChange"
              />
            </label>
            <div v-if="lidSettingsVisible && preventSleepState.lidNeedsRepair" class="row">
              <span class="rlabel">
                <span class="hint">{{ t('settings.preventLidSleepNeedsRepair') }}</span>
              </span>
              <Button variant="secondary" :disabled="preventSleepBusy" @click="onPreventLidSleepRepair">
                {{ t('settings.preventLidSleepRepair') }}
              </Button>
            </div>
            </div>
          </section>

          <section class="sec notification-settings">
            <h3 class="sec-title">{{ t('settings.notifications') }}</h3>
            <div class="settings-group">
            <label class="row">
              <span class="rlabel">
                {{ t('settings.notifyEnabled') }}
                <span class="hint">{{ t('settings.notifyEnabledHint') }}</span>
                <span v-if="notifyPermission === 'denied'" class="hint">{{ t('settings.notifyDenied') }}</span>
              </span>
              <Switch
                :model-value="notify"
                :disabled="notifyPermission === 'denied'"
                :label="t('settings.notifyEnabled')"
                @update:model-value="onNotifyChange"
              />
            </label>
            <label class="row">
              <span class="rlabel">
                {{ t('settings.notifySound') }}
                <span class="hint">{{ t('settings.notifySoundHint') }}</span>
              </span>
              <Switch
                :model-value="notifySound"
                :label="t('settings.notifySound')"
                @update:model-value="emit('setNotifySound', $event)"
              />
            </label>
            </div>
          </section>

          <section v-if="openInAppOptions" class="sec">
            <h3 class="sec-title">{{ t('settings.openWith') }}</h3>
            <div class="settings-group">
            <div class="row">
              <span class="rlabel">
                {{ t('settings.defaultOpenInApp') }}
                <span class="hint">{{ t('settings.defaultOpenInAppHint') }}</span>
              </span>
              <div class="select-wrap">
                <Select
                  :model-value="openInSelectValue"
                  :options="openInAppOptions"
                  :aria-label="t('settings.defaultOpenInApp')"
                  @update:model-value="onDefaultOpenInChange"
                />
              </div>
            </div>
            </div>
          </section>

          <section v-if="config" class="sec">
            <h3 class="sec-title">{{ t('settings.privacy') }}</h3>
            <p v-if="showAndroidNotes" style="margin: 0 0 10px; font-size: 12px; line-height: 1.55; color: var(--color-text-muted);">
              本软件为 API 直连模式：你的对话、代码和文件只发送给你填写的模型厂商，不会发给 Kimi 官方。「帮助改进 Kimi Code」遥测默认已关闭（不会向 Kimi 上报使用统计）；只有你手动开启并重启后才会上报匿名设备 ID 与使用统计数据。
            </p>
            <div class="settings-group">
            <label class="row">
              <span class="rlabel">
                {{ t('settings.telemetry') }}
                <span class="hint">{{ t('settings.telemetryHint') }}</span>
              </span>
              <Switch
                :model-value="config.telemetry !== false"
                :disabled="configSaving"
                :label="t('settings.telemetry')"
                @update:model-value="toggleTelemetry()"
              />
            </label>
            <label v-if="desktopBridge" class="row">
              <span class="rlabel">
                {{ t('settings.sessionRatingPrompts') }}
                <span class="hint">{{ t('settings.sessionRatingPromptsHint') }}</span>
              </span>
              <Switch
                :model-value="config.disableFeedbackSurvey !== true"
                :disabled="configSaving"
                :label="t('settings.sessionRatingPrompts')"
                @update:model-value="setSessionRatingPrompts"
              />
            </label>
            </div>
          </section>
          </div>
        </section>
        <section v-if="activeTab === 'hosts'" class="panel">
          <HostsPanel
            :open-ssh-config="canOpenInNative() ? (path: string) => void openTextFileInNative(path) : undefined"
            :pick-identity-file="canPickWorkspaceDirectory() ? (defaultPath?: string) => pickNativeFile({ title: t('settings.hosts.identityLabel'), defaultPath }) : undefined"
            :create-project="(hostId) => emit('createProject', hostId)"
          />
        </section>

        <section v-if="activeTab === 'remoteControl'" class="panel">
          <RemoteControlPanel
            :controller="remoteControl"
            :signed-in="signedIn"
            @login="emit('login')"
          />
        </section>

        <section v-if="activeTab === 'browser'" class="panel">
          <BrowserSettingsTab
            :initial-section="initialBrowserSection"
            @open-url="emit('openBrowserUrl', $event)"
          />
        </section>

        <section v-show="activeTab === 'account'" class="panel">
          <section class="sec">
            <h3 class="sec-title">{{ t('settings.account') }}</h3>
            <div class="settings-group">
            <div class="account-row">
              <Avatar :src="props.managedUserInfo?.avatar" size="lg" shape="circle" aria-hidden="true" />
              <span class="account-meta">
                <span class="account-name-row">
                  <span class="account-name">{{ accountName }}</span>
                  <Badge v-if="accountLevel" class="account-level" variant="neutral" size="sm">{{ accountLevel }}</Badge>
                </span>
                <span class="account-sub">{{ accountSubtitle }}</span>
              </span>
              <Button v-if="signedIn && !rcMode" variant="secondary" danger @click="emit('logout')">{{ t('sidebar.signOut') }}</Button>
              <Button v-else-if="!signedIn" variant="primary" @click="emit('login')">{{ t('sidebar.signIn') }}</Button>
            </div>
            </div>
          </section>
          <PlanUpgradeCard v-if="showPlanUpgrade" />
          <PlanUsageCard
            v-else-if="signedIn"
            :on-fetch-usage="props.onFetchUsage"
            :active="activeTab === 'account'"
          />
        </section>

        <section v-show="activeTab === 'agent'" class="panel">
          <GlobalAgentsMdSetting ref="globalAgentsMdSettingRef" @open-change="globalAgentsMdOpen = $event" />

          <div v-show="!globalAgentsMdOpen">
          <SecondaryModelSettings
            v-if="config"
            :config="config.secondaryModel"
            :groups="modelGroups"
            :model-info-by-id="modelInfoById"
            @update="updateSecondaryModel"
          />

          <section class="sec">
            <h3 class="sec-title">{{ t('settings.composerSection') }}</h3>
            <div class="settings-group">
            <div
              ref="runningSendRowRef"
              class="row"
              :class="{ 'row-highlighted': highlightedSetting === 'running-send-mode' }"
              :data-setting-highlighted="highlightedSetting === 'running-send-mode' ? 'true' : undefined"
            >
              <span class="rlabel">
                {{ t('settings.runningSendMode') }}
                <span class="hint">{{ t('settings.runningSendModeHint') }}</span>
              </span>
              <SegmentedControl
                :model-value="runningSendMode"
                :options="runningSendOptions"
                :aria-label="t('settings.runningSendMode')"
                @update:model-value="onRunningSendModeChange($event as RunningSendMode)"
              />
            </div>
            <label class="row">
              <span class="rlabel">
                {{ t('settings.pasteImageAutoMention') }}
                <span class="hint">{{ t('settings.pasteImageAutoMentionHint') }}</span>
              </span>
              <Switch
                :model-value="pasteImageAutoMention"
                :label="t('settings.pasteImageAutoMention')"
                @update:model-value="setPasteImageAutoMention"
              />
            </label>
            <label class="row">
              <span class="rlabel">
                {{ t('settings.inlineSlashTrigger') }}
                <span class="hint">{{ t('settings.inlineSlashTriggerHint') }}</span>
              </span>
              <Switch
                :model-value="inlineSlashTrigger"
                :label="t('settings.inlineSlashTrigger')"
                @update:model-value="setInlineSlashTrigger"
              />
            </label>
            </div>
          </section>

          <!-- 消息折叠：两个独立开关，各管一个折叠层级。消息自动折叠默认关（回合
               工作过程始终平铺，不出现折叠行）；工具调用汇总默认开（现状，
               结束后折回摘要行）。 -->
          <section class="sec">
            <h3 class="sec-title">{{ t('settings.messageFolding') }}</h3>
            <div class="settings-group">
            <label class="row">
              <span class="rlabel">
                {{ t('settings.turnFolding') }}
                <span class="hint">{{ t('settings.turnFoldingHint') }}</span>
              </span>
              <Switch
                :model-value="turnFolding"
                :label="t('settings.turnFolding')"
                @update:model-value="setTurnFolding"
              />
            </label>
            <label class="row">
              <span class="rlabel">
                {{ t('settings.activityRunFolding') }}
                <span class="hint">{{ t('settings.activityRunFoldingHint') }}</span>
              </span>
              <Switch
                :model-value="activityRunFolding"
                :label="t('settings.activityRunFolding')"
                @update:model-value="setActivityRunFolding"
              />
            </label>
            </div>
          </section>

          <section class="sec">
            <h3 class="sec-title">{{ t('settings.sessionTitleSection') }}</h3>
            <div class="settings-group">
            <label class="row">
              <span class="rlabel">
                {{ t('settings.autoSessionTitle') }}
                <span class="hint">{{ t('settings.autoSessionTitleHint') }}</span>
              </span>
              <Switch
                :model-value="config?.autoSessionTitle !== false"
                :label="t('settings.autoSessionTitle')"
                @update:model-value="toggleAutoSessionTitle"
              />
            </label>
            </div>
          </section>
          </div>
        </section>

        <section v-if="activeTab === 'phone' && petBridgeSupported" class="panel">
          <PhoneEngineSettings />
        </section>

        <section v-show="activeTab === 'advanced'" class="panel">
          <section class="sec">
            <h3 class="sec-title">应用信息</h3>
            <div class="settings-group">
              <div class="row">
                <span class="rlabel">软件名称</span>
                <span class="rvalue">{{ brandLabelText }}</span>
              </div>
              <div class="row">
                <span class="rlabel">版本号</span>
                <span class="rvalue">{{ appVersionText }}</span>
              </div>
              <div class="row">
                <span class="rlabel">作者</span>
                <span class="rvalue">Nine</span>
              </div>
              <div class="row">
                <span class="rlabel">联系方式</span>
                <span class="rvalue-wrap">
                  <span class="rvalue">QQ: 2053157713</span>
                  <IconButton
                    size="sm"
                    :label="copiedQq ? '已复制 QQ 号' : '复制 QQ 号'"
                    :tooltip="copiedQq ? '已复制 QQ 号' : '复制 QQ 号'"
                    @click="copyQqNumber"
                  >
                    <Icon v-if="!copiedQq" name="copy" size="md" />
                    <Icon v-else class="sd-check" name="check" size="md" />
                  </IconButton>
                </span>
              </div>
              <div class="row" style="flex-direction: column; align-items: flex-start; gap: 6px;">
                <span class="rlabel">开源说明</span>
                <span class="rvalue" style="text-align: left; font-weight: normal; line-height: 1.6; white-space: normal !important; overflow: visible !important; text-overflow: clip !important; display: block; max-width: 100%;">本软件为基于 Kimi Code 官方开源仓库的社区开源项目</span>
              </div>
            </div>
          </section>

          <section class="sec">
            <h3 class="sec-title">{{ t('settings.versionAndUpdates') }}</h3>
            <div class="settings-group">
            <div class="row">
              <span class="rlabel">
                {{ t('settings.appVersion') }}
                <span class="hint">{{ t('settings.appVersionHint') }}</span>
              </span>
              <button class="rvalue app-version-trigger" type="button" @click="onAppVersionClick">{{ appVersionText }}</button>
            </div>
            <div v-if="!desktopBridge && !forceDesktopApiOnly" class="row">
              <span class="rlabel">
                {{ t('settings.serverVersion') }}
                <span class="hint">{{ t('settings.serverVersionHint') }}</span>
              </span>
              <span class="rvalue-wrap">
                <span class="rvalue">{{ serverVersion || '-' }}</span>
                <IconButton
                  v-if="serverVersion"
                  size="sm"
                  :label="copiedServerVersion ? t('settings.copied') : t('settings.copyServerVersion')"
                  :tooltip="copiedServerVersion ? t('settings.copied') : t('settings.copyServerVersion')"
                  @click="copyServerVersion"
                >
                  <Icon v-if="!copiedServerVersion" name="copy" size="md" />
                  <Icon v-else class="sd-check" name="check" size="md" />
                </IconButton>
              </span>
            </div>
            <div v-if="!desktopBridge && !forceDesktopApiOnly" class="row">
              <span class="rlabel">
                {{ t('settings.serverAddress') }}
                <span class="hint">{{ t('settings.serverAddressHint') }}</span>
              </span>
              <span class="rvalue-wrap">
                <span class="rvalue">{{ daemonEndpoint }}</span>
                <IconButton
                  size="sm"
                  :label="copiedServerAddress ? t('settings.copied') : t('settings.copyServerAddress')"
                  :tooltip="copiedServerAddress ? t('settings.copied') : t('settings.copyServerAddress')"
                  @click="copyServerAddress"
                >
                  <Icon v-if="!copiedServerAddress" name="copy" size="md" />
                  <Icon v-else class="sd-check" name="check" size="md" />
                </IconButton>
              </span>
            </div>
            <div v-if="updateTracker.canCheck" class="row">
              <span class="rlabel">
                {{ t('settings.checkUpdate') }}
                <span v-if="checkResultText" class="hint">{{ checkResultText }}</span>
                <span v-else class="hint">{{ t('settings.checkUpdateHint') }}</span>
              </span>
              <Button variant="secondary" :disabled="checkingUpdate" @click="onCheckUpdate">
                {{ checkingUpdate ? t('settings.updateChecking') : t('settings.checkUpdateBtn') }}
              </Button>
            </div>
            <label v-if="updateTracker.canToggleAutoDownload" class="row">
              <span class="rlabel">
                {{ t('settings.autoDownloadUpdate') }}
                <span class="hint">{{ t('settings.autoDownloadUpdateHint') }}</span>
              </span>
              <Switch
                :model-value="updateTracker.autoDownload.value"
                :label="t('settings.autoDownloadUpdate')"
                @update:model-value="onAutoDownloadChange"
              />
            </label>
            </div>
          </section>

          <section class="sec">
            <h3 class="sec-title">{{ t('settings.diagnostics') }}</h3>
            <div class="settings-group">
            <label class="row">
              <span class="rlabel">
                {{ t('settings.debugMode') }}
                <span class="hint">{{ t('settings.debugModeHint') }}</span>
                <span v-if="debugModeLockSource() === 'KIMI_CODE_DEBUG'" class="hint">
                  {{ t('settings.lab.lockedByEnv', { env: 'KIMI_CODE_DEBUG' }) }}
                </span>
                <span v-else-if="debugModeLockSource() === '?debug=1'" class="hint">
                  {{ t('settings.debugModeLockedByUrl') }}
                </span>
              </span>
              <Switch
                :model-value="isDebugModeEnabled()"
                :disabled="debugModeLockSource() !== null"
                :label="t('settings.debugMode')"
                @update:model-value="setDebugModeEnabled"
              />
            </label>
            <label v-if="isDebugModeEnabled()" class="row debug-context-row">
              <span class="rlabel">
                {{ t('settings.debugContext') }}
                <span class="hint">{{ t('settings.debugContextHint') }}</span>
              </span>
              <Switch
                :model-value="debugContextVisible"
                :label="t('settings.debugContext')"
                @update:model-value="setDebugContextVisible"
              />
            </label>
            <div class="row">
              <span class="rlabel">
                {{ t('settings.exportLog') }}
                <span class="hint">{{ t('settings.exportLogHint') }}</span>
              </span>
              <Button variant="secondary" @click="exportLog">{{ t('settings.exportLogBtn') }}</Button>
            </div>
            </div>
          </section>

          <section v-if="desktopBridge" class="sec">
            <h3 class="sec-title">{{ t('settings.accessibility') }}</h3>
            <div class="settings-group">
            <label class="row">
              <span class="rlabel">
                {{ t('settings.terminalScreenReader') }}
                <span class="hint">{{ t('settings.terminalScreenReaderHint') }}</span>
              </span>
              <Switch
                :model-value="terminalScreenReader"
                :label="t('settings.terminalScreenReader')"
                @update:model-value="setTerminalScreenReader"
              />
            </label>
            </div>
          </section>

          <section class="sec">
            <h3 class="sec-title">{{ t('settings.agreements') }}</h3>
            <div class="settings-group">
            <div class="row">
              <span class="rlabel">{{ t('settings.userAgreement') }}</span>
              <IconButton
                size="sm"
                :label="t('settings.userAgreement')"
                :tooltip="t('settings.userAgreement')"
                @click="openAgreement(USER_AGREEMENT_URL)"
              >
                <Icon name="external-link" size="md" />
              </IconButton>
            </div>
            <div class="row">
              <span class="rlabel">{{ t('settings.privacyPolicy') }}</span>
              <IconButton
                size="sm"
                :label="t('settings.privacyPolicy')"
                :tooltip="t('settings.privacyPolicy')"
                @click="openAgreement(PRIVACY_POLICY_URL)"
              >
                <Icon name="external-link" size="md" />
              </IconButton>
            </div>
            </div>
          </section>
        </section>

        <section v-show="activeTab === 'lab'" class="panel">
          <section class="sec">
            <div class="sec-head lab-sec-head">
              <div class="lab-sec-heading">
                <h3 class="sec-title">{{ t('settings.lab.betaGroup') }}</h3>
                <span class="lab-sec-desc">{{ t('settings.lab.betaGroupHint') }}</span>
              </div>
              <Tooltip
                v-if="betaMasterState !== null"
                :text="betaMasterLockedByEnv ? t('settings.lab.lockedByEnv', { env: betaMasterState.env }) : null"
              >
                <div class="lab-beta-toggle">
                  <span class="lab-beta-toggle-label">{{ t('settings.lab.enableAll') }}</span>
                  <Switch
                    :model-value="betaMasterEnabled"
                    :disabled="betaMasterLockedByEnv"
                    :label="t('settings.lab.enableAllBeta')"
                    @update:model-value="onBetaMasterChange"
                  />
                </div>
              </Tooltip>
            </div>
            <div class="settings-group">
            <label class="row">
              <span class="rlabel">
                {{ t('settings.lab.contextInspector') }}
                <span class="hint">{{ t('settings.lab.contextInspectorHint') }}</span>
                <span v-if="contextInspectorLockedByEnv && contextInspectorFeature" class="hint">
                  {{ t('settings.lab.lockedByEnv', { env: contextInspectorFeature.env }) }}
                </span>
              </span>
              <Switch
                :model-value="contextInspectorToggleEnabled"
                :disabled="contextInspectorLocked"
                :label="t('settings.lab.contextInspector')"
                @update:model-value="onContextInspectorChange"
              />
            </label>
            <label class="row">
              <span class="rlabel">
                {{ t('settings.lab.promptPrediction') }}
                <span class="hint">{{ t('settings.lab.promptPredictionHint') }}</span>
                <span v-if="promptPredictionLockedByEnv && promptPredictionFeature" class="hint">
                  {{ t('settings.lab.lockedByEnv', { env: promptPredictionFeature.env }) }}
                </span>
              </span>
              <Switch
                :model-value="promptPredictionEnabled"
                :disabled="promptPredictionLocked"
                :label="t('settings.lab.promptPrediction')"
                @update:model-value="onPromptPredictionChange"
              />
            </label>
            </div>
          </section>

          <section class="sec">
            <div class="sec-head lab-sec-head">
              <div class="lab-sec-heading">
                <h3 class="sec-title">{{ t('settings.lab.experimentalGroup') }}</h3>
                <span class="lab-sec-desc">{{ t('settings.lab.experimentalGroupHint') }}</span>
              </div>
            </div>
            <div class="settings-group">
            <label class="row">
              <span class="rlabel">
                {{ t('settings.lab.notifyUser') }}
                <span class="hint">{{ t('settings.lab.notifyUserHint') }}</span>
                <span v-if="notifyUserLockedByEnv && notifyUserFeature" class="hint">
                  {{ t('settings.lab.lockedByEnv', { env: notifyUserFeature.env }) }}
                </span>
              </span>
              <Switch
                :model-value="notifyUserEnabled"
                :disabled="notifyUserLocked"
                :label="t('settings.lab.notifyUser')"
                @update:model-value="onNotifyUserChange"
              />
            </label>
            <label class="row">
              <span class="rlabel">
                {{ t('settings.lab.waitFor') }}
                <span class="hint">{{ t('settings.lab.waitForHint') }}</span>
                <span v-if="waitForLockedByEnv && waitForFeature" class="hint">
                  {{ t('settings.lab.lockedByEnv', { env: waitForFeature.env }) }}
                </span>
              </span>
              <Switch
                :model-value="waitForToggleEnabled"
                :disabled="waitForLocked"
                :label="t('settings.lab.waitFor')"
                @update:model-value="onWaitForChange"
              />
            </label>
            <label class="row">
              <span class="rlabel">
                {{ t('settings.lab.readMediaMerged') }}
                <span class="hint">{{ t('settings.lab.readMediaMergedHint') }}</span>
                <span v-if="readMediaMergedLockedByEnv && readMediaMergedFeature" class="hint">
                  {{ t('settings.lab.lockedByEnv', { env: readMediaMergedFeature.env }) }}
                </span>
              </span>
              <Switch
                :model-value="readMediaMergedToggleEnabled"
                :disabled="readMediaMergedLocked"
                :label="t('settings.lab.readMediaMerged')"
                @update:model-value="onReadMediaMergedChange"
              />
            </label>
            <label class="row">
              <span class="rlabel">
                {{ t('settings.lab.sessionMentions') }}
                <span class="hint">{{ t('settings.lab.sessionMentionsHint') }}</span>
                <span v-if="sessionMentionsLockedByEnv && sessionMentionsFeature" class="hint">
                  {{ t('settings.lab.lockedByEnv', { env: sessionMentionsFeature.env }) }}
                </span>
              </span>
              <Switch
                :model-value="sessionMentionsToggleEnabled"
                :disabled="sessionMentionsLocked"
                :label="t('settings.lab.sessionMentions')"
                @update:model-value="onSessionMentionsChange"
              />
            </label>
            <label class="row">
              <span class="rlabel">
                {{ t('settings.sidebarTabs') }}
                <span class="hint">{{ t('settings.sidebarTabsHint') }}</span>
                <span v-if="sidebarTabsLockedByEnv && sidebarTabsFeature" class="hint">
                  {{ t('settings.lab.lockedByEnv', { env: sidebarTabsFeature.env }) }}
                </span>
              </span>
              <Switch
                :model-value="sidebarTabsToggleEnabled"
                :disabled="sidebarTabsLocked"
                :label="t('settings.sidebarTabs')"
                @update:model-value="onSidebarTabsChange"
              />
            </label>
            <label class="row">
              <span class="rlabel">
                {{ t('settings.lab.tower') }}
                <span class="hint">{{ t('settings.lab.towerHint') }}</span>
                <span v-if="towerLockedByEnv && towerFeature" class="hint">
                  {{ t('settings.lab.lockedByEnv', { env: towerFeature.env }) }}
                </span>
              </span>
              <Switch
                :model-value="towerToggleEnabled"
                :disabled="towerLocked"
                :label="t('settings.lab.tower')"
                @update:model-value="onTowerChange"
              />
            </label>
            <label class="row">
              <span class="rlabel">
                {{ t('settings.lab.autoReview') }}
                <span class="hint">{{ t('settings.lab.autoReviewHint') }}</span>
                <span v-if="autoReviewLockedByEnv && autoReviewFeature" class="hint">
                  {{ t('settings.lab.lockedByEnv', { env: autoReviewFeature.env }) }}
                </span>
              </span>
              <Switch
                :model-value="autoReviewToggleEnabled"
                :disabled="autoReviewLocked"
                :label="t('settings.lab.autoReview')"
                @update:model-value="onAutoReviewChange"
              />
            </label>
            </div>
          </section>
        </section>

        <!-- Archived sessions -->
        <section v-show="activeTab === 'archived'" class="panel">
          <div class="panel-head">
            <h4 class="panel-title">{{ t('settings.archivedTitle') }}</h4>
            <p class="panel-desc">{{ t('settings.archivedDesc') }}</p>
          </div>

          <div class="archive-toolbar">
            <label class="archive-search">
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><circle cx="11" cy="11" r="7" /><path d="m21 21-4.3-4.3" /></svg>
              <input v-model="archiveQuery" :placeholder="t('settings.archivedSearch')" />
            </label>
            <Select
              :model-value="archiveWsFilter"
              :options="archiveWorkspaceSelectOptions"
              size="sm"
              :aria-label="t('settings.archivedAllWorkspaces')"
              @update:model-value="archiveWsFilter = $event as string"
            />
            <SegmentedControl
              size="sm"
              :model-value="archiveSort"
              :options="[
                { value: 'archived-desc', label: t('settings.archivedSortArchived'), icon: 'clock' },
                { value: 'created-desc', label: t('settings.archivedSortCreated'), icon: 'calendar-schedule' },
                { value: 'name-asc', label: t('settings.archivedSortName'), icon: 'sort' },
              ]"
              @update:model-value="archiveSort = $event as 'archived-desc' | 'created-desc' | 'name-asc'"
            />
          </div>

          <div v-if="archivedLoading" class="archive-empty">
            {{ t('settings.archivedLoadingAll') }}
          </div>

          <template v-else>
            <div v-if="groupedArchived.length > 0" class="archive-list">
              <section v-for="g in groupedArchived" :key="g.id" class="archive-card">
                <div class="archive-workspace">
                  <Icon name="folder-closed" size="md" />
                  <span class="path">{{ g.label }}</span>
                  <span v-if="g.path" class="path hint">{{ g.path }}</span>
                  <span class="count">{{ t('settings.archivedSessionsCount', { count: g.items.length }) }}</span>
                </div>
                <div class="setting-card">
                  <div v-for="s in g.items" :key="s.id" class="archive-row">
                    <div class="archive-meta">
                      <div class="archive-name">{{ s.title }}</div>
                      <div class="archive-time">{{ t('settings.archivedAt', { time: archiveTime(s.archivedAt ?? s.updatedAt) }) }}</div>
                    </div>
                    <Button variant="secondary" @click="onRestore(s.id)">
                      <Icon name="undo" size="sm" />
                      <span>{{ t('settings.archivedRestore') }}</span>
                    </Button>
                    <Button variant="secondary" danger @click="onDeleteArchived(s)">
                      <Icon name="trash" size="sm" />
                      <span>{{ t('admin.delete') }}</span>
                    </Button>
                  </div>
                </div>
              </section>
            </div>
            <div v-else class="archive-empty">
              {{ archivedItems.length === 0 ? t('settings.archivedEmpty') : t('settings.archivedNoMatch') }}
            </div>
          </template>
        </section>

        <!-- Providers (accordion management). v-if (not v-show): the panel
             refetches providers/models on mount, so reopening the tab always
             shows fresh data. -->
        <section v-if="activeTab === 'providers'" class="panel">
          <ProvidersPanel @login="emit('login')" />
        </section>

        <section v-if="activeTab === 'plugins'" class="panel">
          <p v-if="showAndroidNotes" style="margin: 0 0 10px; font-size: 12px; line-height: 1.55; color: var(--color-text-muted);">
            手机端提示：插件市场和下载安装无需登录 Kimi 账号；纯技能类插件可直接下载并在会话中生效。依赖电脑浏览器扩展、桌面 Chrome、Python 运行环境或外部云服务账号授权的插件，安装后对应外部工具可能无法在手机端运行。
          </p>
          <PluginsPanel />
        </section>

        <section v-if="activeTab === 'worktrees'" class="panel">
          <WorktreesPanel @open-session="openWorktreeSession" />
        </section>

        <!-- Hotkeys (desktop-only). v-if (not v-show): the panel
             owns a document-level recording listener, so it must unmount
             when the tab is hidden — a hidden-but-mounted recorder would
             keep swallowing keys typed in the now-visible tab. -->
        <section v-if="activeTab === 'shortcuts'" class="panel">
          <ShortcutsPanel :initial-action="props.initialShortcutAction" />
        </section>

        </div>
      </section>
    </div>
    <RuntimeEnvironmentDialog v-model:open="runtimeEnvironmentOpen" />
  </Dialog>
</template>

<style scoped src="@moonshot-ai/app-components/settings-common.css"></style>

<style scoped>
.settings-group > .row.debug-context-row {
  padding-left: calc(var(--space-4) + var(--space-6));
}
.sd {
  display: grid;
  grid-template-columns: 184px 1fr;
  grid-template-areas: "tabs region";
  min-height: 0;
  height: 100%;
  user-select: none;
}
.sd :is(input, textarea, [contenteditable='true']) {
  user-select: text;
}
.settings-region { display: flex; min-width: 0; min-height: 0; flex-direction: column; grid-area: region; }
.settings-region-header,
.settings-tabs-header {
  display: flex;
  align-items: center;
  height: calc(var(--space-4) + var(--icon-button-sm) + var(--space-2));
  box-sizing: border-box;
}
.settings-region-header { justify-content: flex-end; padding-right: var(--space-5); }
.settings-tabs-header { padding-inline: var(--space-3); flex: none; }
.settings-dialog-title {
  margin: 0;
  font-family: var(--font-ui);
  font-size: var(--text-lg);
  font-weight: var(--weight-medium);
  line-height: var(--leading-tight);
  color: var(--color-text);
}

.settings-tabs {
  display: flex;
  flex-direction: column;
  width: 184px;
  padding: 0 var(--space-2) var(--space-2);
  gap: 2px;
  min-height: 0;
  overflow: hidden;
  border-right: var(--p-hairline) solid var(--color-line);
  grid-area: tabs;
}
.settings-tab-list {
  display: flex;
  flex: 1;
  flex-direction: column;
  gap: 2px;
  min-height: 0;
  overflow-y: auto;
  padding-block: var(--p-focus-ring-w);
  margin-block: calc(-1 * var(--p-focus-ring-w));
}
.tab {
  display: flex;
  flex: none;
  align-items: center;
  gap: var(--space-2);
  text-align: left;
  padding: 8px 10px;
  border: none;
  border-radius: var(--radius-md);
  background: transparent;
  color: var(--color-text-muted);
  font-family: var(--font-ui);
  font-size: var(--text-sm);
  font-weight: var(--weight-ui-strong);
  cursor: pointer;
  transition: background var(--duration-fast) var(--ease-out), color var(--duration-fast) var(--ease-out);
}
.tab:hover { background: var(--color-hover); color: var(--color-text-strong); }
.tab.on { background: var(--color-hover); color: var(--color-text); }
.tab:focus-visible { outline: none; box-shadow: var(--p-focus-ring); }

.body { display: flex; flex-direction: column; overflow-y: auto; scrollbar-gutter: stable; padding: var(--space-2) 32px var(--space-5); flex: 1; min-width: 0; }
.body::-webkit-scrollbar { width: 4px; }
.body::-webkit-scrollbar-track { background: transparent; }
.body::-webkit-scrollbar-thumb {
  background: transparent;
  border-radius: var(--radius-full);
  transition: background var(--duration-base) var(--ease-out);
}
.body.scrolling::-webkit-scrollbar-thumb {
  background: color-mix(in srgb, var(--color-text) 12%, transparent);
}
.body.scrolling::-webkit-scrollbar-thumb:hover {
  background: color-mix(in srgb, var(--color-text) 25%, transparent);
}
.panel { display: block; }
.sec { padding: var(--space-4) 0; }
.panel > .sec:first-child,
.panel-sections > .sec:first-child { padding-top: 0; }
.sec-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-3);
  margin-bottom: var(--space-3);
}

.notification-settings { user-select: none; }
.sec-head .sec-title { margin-bottom: 0; }
.lab-sec-head {
  align-items: center;
  min-height: 24px;
}
.lab-sec-heading {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  column-gap: var(--space-2);
  row-gap: var(--space-05);
  min-width: 0;
}
.lab-sec-desc {
  font-family: var(--font-ui);
  font-size: var(--text-xs);
  line-height: var(--leading-normal);
  color: var(--color-text-faint);
}
.lab-beta-toggle {
  display: inline-flex;
  align-items: center;
  gap: var(--space-2);
  flex: none;
  padding-right: var(--space-4);
}
.lab-beta-toggle-label {
  font-family: var(--font-ui);
  font-size: var(--text-xs);
  line-height: var(--leading-normal);
  color: var(--color-text-muted);
  white-space: nowrap;
}




.account-row {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  padding: var(--space-4);
}
.account-name-row {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  min-width: 0;
}
.account-level {
  min-width: 0;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
}
.account-meta {
  display: flex;
  flex: 1;
  min-width: 0;
  flex-direction: column;
  gap: 2px;
}
.account-name {
  font-family: var(--font-ui);
  font-size: var(--text-sm);
  font-weight: var(--weight-medium);
  color: var(--color-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.account-sub {
  font-family: var(--font-ui);
  font-size: var(--text-xs);
  line-height: var(--leading-tight);
  color: var(--color-text-faint);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}


.rvalue.mono { font-family: var(--font-mono); font-size: var(--text-xs); }
.app-version-trigger {
  padding: 0;
  border: none;
  background: transparent;
  color: inherit;
  font: inherit;
  text-align: right;
  cursor: default;
}
.app-version-trigger:focus-visible {
  outline: none;
  box-shadow: var(--p-focus-ring);
}


.sd-check { color: var(--color-success); }
.hint { font-family: var(--font-ui); font-size: var(--text-xs); line-height: var(--leading-normal); color: var(--color-text-faint); }

.body :deep(.ui-seg),
.body :deep(.ui-select__trigger),
.body :deep(.ui-button),
.archive-search {
  border-width: var(--p-hairline);
}



@media (max-width: 640px) {
  .sd {
    grid-template-columns: 1fr;
    grid-template-rows: auto 1fr;
    grid-template-areas:
      "tabs"
      "region";
  }
  .settings-tabs {
    width: auto;
    min-width: 0;
    padding: 0;
    border-right: none;
    border-bottom: var(--p-hairline) solid var(--color-line);
  }
  .settings-tabs-header {
    padding: var(--space-3);
  }
  .settings-tab-list {
    flex: none;
    flex-direction: row;
    gap: var(--space-1);
    overflow-x: auto;
    padding: 0 var(--space-3) var(--space-2);
    margin-block: 0;
  }
  .settings-region-header { padding: var(--space-3); }
  .body { padding-inline: var(--space-3); }
  .tab { white-space: nowrap; }
  .row {
    align-items: flex-start;
    flex-direction: column;
  }
  .settings-group { margin-inline: 0; }
  .lab-beta-toggle { padding-right: 0; }
  .select-wrap {
    width: 100%;
    max-width: none;
  }
}
.setting-card { border-radius: var(--radius-xl); overflow: hidden; background: var(--color-surface); }
.panel-head { margin-bottom: var(--space-4); }
.panel-title { margin: 0 0 var(--space-2); font-family: var(--font-ui); font-size: var(--text-base); font-weight: var(--weight-medium); letter-spacing: 0; color: var(--color-text); }
.panel-desc { margin: 0; font-family: var(--font-ui); font-size: var(--text-xs); line-height: var(--leading-normal); color: var(--color-text-muted); max-width: 560px; }
.archive-toolbar { display: flex; align-items: center; gap: var(--space-3); margin-bottom: var(--space-4); flex-wrap: wrap; }
.archive-search { flex: 1; min-width: 200px; height: 36px; display: flex; align-items: center; gap: var(--space-2); padding: 0 var(--space-3); border-radius: var(--radius-md); border: var(--p-hairline) solid var(--color-line); color: var(--color-text-faint); font-size: var(--text-xs); background: var(--color-surface-overlay); transition: border-color var(--duration-fast) var(--ease-out), box-shadow var(--duration-fast) var(--ease-out); }
.archive-search:focus-within { border-color: var(--color-accent); box-shadow: var(--p-focus-ring); color: var(--color-text-muted); }
.archive-search svg { width: 15px; height: 15px; flex: none; }
.archive-search input { width: 100%; border: none; outline: none; background: transparent; font: inherit; color: var(--color-text); }
.archive-list { display: flex; flex-direction: column; gap: var(--space-4); }
.archive-card .setting-card { margin-bottom: 0; }
.archive-workspace { display: flex; align-items: center; gap: var(--space-2); margin: 0 2px var(--space-2); color: var(--color-text-muted); font-size: var(--text-xs); font-weight: var(--weight-medium); }
.archive-workspace svg { width: 16px; height: 16px; color: var(--color-text-faint); flex: none; }
.archive-workspace .path { font-family: var(--font-ui); font-size: var(--text-xs); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.archive-workspace .count { margin-left: auto; color: var(--color-text-faint); font-weight: var(--weight-medium); font-size: var(--text-xs); flex: none; }
.archive-row { display: grid; grid-template-columns: minmax(0, 1fr) auto auto; gap: var(--space-3); align-items: center; padding: var(--space-3) var(--space-4); border-top: var(--p-hairline) solid var(--color-line); }
.archive-row:first-child { border-top: none; }
.archive-row:hover { background: var(--color-hover); }
.archive-meta { min-width: 0; }
.archive-name { font-size: var(--text-sm); font-weight: var(--weight-medium); color: var(--color-text); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.archive-time { margin-top: 2px; font-size: var(--text-xs); color: var(--color-text-faint); font-family: var(--font-ui); }
.archive-draining { margin-bottom: var(--space-3); padding: var(--space-2) var(--space-3); border-radius: var(--radius-md); background: var(--color-accent-soft); color: var(--color-accent-hover); font-size: var(--text-xs); }
.archive-empty { padding: var(--space-6) var(--space-4); border-radius: var(--radius-xl); color: var(--color-text-faint); font-size: var(--text-xs); text-align: center; background: var(--color-surface); }
@media (max-width: 640px) {
  .archive-toolbar { flex-direction: column; align-items: stretch; }
  .archive-search { min-width: 0; }
}
:deep(.ui-dialog--fixed-height) { height: min(780px, calc(var(--app-height, 100vh) - var(--space-8) * 2)); }
</style>

<style>
.ui-dialog.settings-dialog {
  width: min(980px, 96vw);
  max-width: min(880px, 96vw);
}
.ui-dialog.ui-dialog--fixed-height.settings-dialog {
  transition: height var(--duration-slow) var(--ease-in-out);
}
@media (prefers-reduced-motion: reduce) {
  .ui-dialog.ui-dialog--fixed-height.settings-dialog { transition: none; }
}
</style>

<style>
@media (max-width: 820px) {
  .ui-dialog.settings-dialog {
    position: fixed !important;
    top: 0 !important;
    right: 0 !important;
    bottom: 0 !important;
    left: 0 !important;
    width: auto !important;
    max-width: none !important;
    height: auto !important;
    max-height: none !important;
    border-radius: 0 !important;
    margin: 0 !important;
    transform: none !important;
    z-index: 5900 !important;
  }
  .ui-dialog.settings-dialog .settings-tabs-header {
    position: relative !important;
    flex: none !important;
    padding-right: 56px !important;
  }
  .ui-dialog.settings-dialog .settings-tab-list {
    flex: none !important;
    margin-bottom: 4px !important;
  }
  .ui-dialog.settings-dialog .settings-tabs,
  .ui-dialog.settings-dialog .settings-tab-list,
  .ui-dialog.settings-dialog .settings-tabs-header {
    scrollbar-width: none !important;
  }
  .ui-dialog.settings-dialog .settings-tabs::-webkit-scrollbar,
  .ui-dialog.settings-dialog .settings-tab-list::-webkit-scrollbar,
  .ui-dialog.settings-dialog .settings-tabs-header::-webkit-scrollbar {
    display: none !important;
    height: 0 !important;
    width: 0 !important;
  }
  .ui-dialog.settings-dialog .settings-region {
    min-height: 0 !important;
  }
  .ui-dialog.settings-dialog .settings-region-header {
    height: 0 !important;
    min-height: 0 !important;
    padding: 0 !important;
    margin: 0 !important;
    border: none !important;
    overflow: visible !important;
    flex: none !important;
  }
  .ui-dialog.settings-dialog .settings-region-header > * {
    position: fixed !important;
    top: 12px !important;
    right: 10px !important;
    z-index: 6000 !important;
    display: flex !important;
    align-items: center !important;
  }
  .ui-dialog.settings-dialog .panel {
    padding-top: 4px !important;
  }
}
</style>

<style>
.ui-dialog.settings-dialog .pet-toggle-row,
.settings-dialog .pet-toggle-row,
.pet-toggle-row {
  display: flex !important;
  flex-direction: row !important;
  align-items: center !important;
  justify-content: space-between !important;
  flex-wrap: nowrap !important;
  gap: 14px !important;
}
.ui-dialog.settings-dialog .pet-toggle-row > .rlabel,
.pet-toggle-row > .rlabel {
  flex: 1 1 auto !important;
  min-width: 0 !important;
  text-align: left !important;
}
.ui-dialog.settings-dialog .pet-toggle-row > .rlabel .hint,
.pet-toggle-row > .rlabel .hint {
  display: block !important;
}
.ui-dialog.settings-dialog .pet-toggle-row > .ui-switch,
.pet-toggle-row > .ui-switch {
  flex: 0 0 auto !important;
  margin-left: auto !important;
  margin-right: 2px !important;
  align-self: center !important;
}
.pet-size-seg {
  flex: 0 0 auto !important;
  margin-left: auto !important;
  display: inline-flex;
  align-items: center;
  padding: 2px;
  border-radius: 10px;
  background: var(--color-fill-1, var(--color-surface));
  border: var(--p-hairline) solid var(--color-line, rgba(127, 127, 127, 0.2));
}
.pet-size-btn {
  border: none;
  background: transparent;
  color: var(--color-text-secondary, var(--color-text));
  font-size: 12px;
  line-height: 1;
  height: 26px;
  min-width: 38px;
  padding: 0 10px;
  border-radius: 8px;
  cursor: pointer;
  transition: background 0.15s ease, color 0.15s ease;
}
.pet-size-btn.on {
  background: var(--color-accent, #1a88ff);
  color: #fff;
  font-weight: 600;
}
</style>
