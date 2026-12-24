<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue';
import { Button, Icon, IconButton, Switch } from '@moonshot-ai/app-ui';

withDefaults(defineProps<{ mobile?: boolean }>(), { mobile: false });

interface PhoneEngineStatus {
  appVersion: string;
  engineStatus: string;
  enginePort: number;
  serverUrl: string;
  workspace: string;
  kimiHome: string;
  allFilesAccess: boolean;
  accessibilityEnabled: boolean;
  overlayGranted: boolean;
  mediaGranted: boolean;
  petEnabled: boolean;
}

type BridgeType = {
  getPhoneEngineStatus?: () => string;
  setPetEnabled?: (v: boolean) => string;
  openAllFilesSettings?: () => void;
  openAccessibilitySettings?: () => void;
  openOverlaySettings?: () => void;
  openAppDetailsSettings?: () => void;
  requestMediaPermissions?: () => void;
  restartEngine?: () => void;
  copyText?: (t: string) => void;
};

function bridge(): BridgeType | undefined {
  return (window as unknown as { KimiAndroid?: BridgeType }).KimiAndroid;
}

const status = ref<PhoneEngineStatus>({
  appVersion: '',
  engineStatus: '',
  enginePort: 0,
  serverUrl: '',
  workspace: '',
  kimiHome: '',
  allFilesAccess: false,
  accessibilityEnabled: false,
  overlayGranted: false,
  mediaGranted: false,
  petEnabled: false,
});
const petEnabled = ref(false);
const petNote = ref('');
const showTech = ref(false);
const restarting = ref(false);
const restartNote = ref('');
const copiedQq = ref(false);

function refresh(): void {
  try {
    const b = bridge();
    if (!b?.getPhoneEngineStatus) return;
    const raw = b.getPhoneEngineStatus();
    const obj = JSON.parse(raw) as Partial<PhoneEngineStatus>;
    status.value = { ...status.value, ...obj };
    petEnabled.value = !!obj.petEnabled;
  } catch {
    // ignore bridge read errors
  }
}

let pollTimer: ReturnType<typeof setInterval> | null = null;

onMounted(() => {
  refresh();
  pollTimer = setInterval(refresh, 1500);
  window.addEventListener('focus', refresh);
});

onUnmounted(() => {
  if (pollTimer !== null) clearInterval(pollTimer);
  window.removeEventListener('focus', refresh);
});

const engineRunning = computed(() => status.value.engineStatus === 'RUNNING' && status.value.enginePort > 0);
const engineStatusLabel = computed(() => (engineRunning.value ? '运行中' : '启动中 / 未就绪'));
const versionLabel = computed(() => `KimiCoder v${status.value.appVersion || '-'}`);
const serverAddrLabel = computed(() => status.value.serverUrl || (status.value.enginePort > 0 ? `http://127.0.0.1:${status.value.enginePort}` : '—'));

function onPetChange(val: boolean): void {
  petEnabled.value = val;
  petNote.value = '';
  try {
    const msg = bridge()?.setPetEnabled?.(val);
    if (typeof msg === 'string' && msg.trim()) petNote.value = msg.trim();
  } catch {
    // ignore
  }
  setTimeout(refresh, 250);
}

function openAllFiles(): void {
  try { bridge()?.openAllFilesSettings?.(); } catch {}
}

function openAccessibility(): void {
  try { bridge()?.openAccessibilitySettings?.(); } catch {}
}

function openOverlay(): void {
  try { bridge()?.openOverlaySettings?.(); } catch {}
}

function onMediaAction(): void {
  try {
    if (status.value.mediaGranted) bridge()?.openAppDetailsSettings?.();
    else bridge()?.requestMediaPermissions?.();
  } catch {}
}

function copyQq(): void {
  try {
    bridge()?.copyText?.('2053157713');
    copiedQq.value = true;
    setTimeout(() => { copiedQq.value = false; }, 1500);
  } catch {}
}

function onRestart(): void {
  if (restarting.value) return;
  restarting.value = true;
  restartNote.value = '正在重启本地引擎，界面将短暂断开并自动重连…';
  try {
    bridge()?.restartEngine?.();
  } catch (e) {
    restartNote.value = `重启调用失败：${e instanceof Error ? e.message : String(e)}`;
    restarting.value = false;
    return;
  }
  setTimeout(() => {
    restarting.value = false;
    refresh();
  }, 9000);
}
</script>

<template>
  <div class="pe-root" :class="{ 'pe-mobile': mobile }">
    <section class="sec pe-sec">
      <h3 class="sec-title">手机权限与屏幕能力</h3>
      <div class="settings-group">
        <div class="row pe-row">
          <span class="rlabel">
            所有文件读写
            <span class="pe-status" :class="{ ok: status.allFilesAccess }">{{ status.allFilesAccess ? '已开启 · 可读写手机存储' : '未开启 · 开启后可读写手机文件' }}</span>
          </span>
          <Button variant="secondary" size="xs" class="pe-btn" @click="openAllFiles">{{ status.allFilesAccess ? '管理' : '去开启' }}</Button>
        </div>
        <div class="row pe-row">
          <span class="rlabel">
            屏幕操作与截屏（无障碍）
            <span class="pe-status" :class="{ ok: status.accessibilityEnabled }">{{ status.accessibilityEnabled ? '已开启 · 支持截屏、点击与悬浮球' : '未开启 · 用于操控手机与悬浮球显示' }}</span>
          </span>
          <Button variant="secondary" size="xs" class="pe-btn" @click="openAccessibility">{{ status.accessibilityEnabled ? '管理' : '去开启' }}</Button>
        </div>
        <div class="row pe-row">
          <span class="rlabel">
            相册图片 / 视频读取
            <span class="pe-status" :class="{ ok: status.mediaGranted }">{{ status.mediaGranted ? '已开启 · 可读取相册媒体' : '未开启 · 用于把相册图片、视频作为模型输入' }}</span>
          </span>
          <Button variant="secondary" size="xs" class="pe-btn" @click="onMediaAction">{{ status.mediaGranted ? '管理' : '授权' }}</Button>
        </div>
        <div class="row pe-row">
          <span class="rlabel">
            悬浮窗显示权限
            <span class="pe-status" :class="{ ok: status.overlayGranted }">{{ status.overlayGranted ? '已开启 · 无无障碍时也可显示桌宠' : '未开启 · 无障碍关闭时需此项显示悬浮窗' }}</span>
          </span>
          <Button variant="secondary" size="xs" class="pe-btn" @click="openOverlay">{{ status.overlayGranted ? '管理' : '去开启' }}</Button>
        </div>
      </div>
    </section>

    <section class="sec pe-sec">
      <h3 class="sec-title">桌宠</h3>
      <div class="settings-group">
        <div class="row">
          <span class="rlabel">
            启用桌宠
            <span class="hint">{{ petNote || '吉祥物常驻屏幕并轻轻摆动；非手机操控时点击蓝球回到 KimiCoder' }}</span>
          </span>
          <Switch :model-value="petEnabled" label="启用桌宠" @update:model-value="onPetChange" />
        </div>
      </div>
    </section>

    <section class="sec pe-sec">
      <h3 class="sec-title">引擎与版本</h3>
      <div class="settings-group">
        <div class="row">
          <span class="rlabel">
            运行状态
            <span class="hint">{{ serverAddrLabel }}</span>
          </span>
          <span class="pe-badge" :class="{ on: engineRunning }">
            <span class="pe-dot" />
            {{ engineStatusLabel }}
          </span>
        </div>
        <div class="row">
          <span class="rlabel">软件版本</span>
          <span class="rvalue">{{ versionLabel }}</span>
        </div>
        <div class="row">
          <span class="rlabel">作者</span>
          <span class="rvalue-wrap">
            <span class="rvalue">Nine · QQ: 2053157713</span>
            <IconButton
              size="sm"
              :label="copiedQq ? '已复制 QQ 号' : '复制 QQ 号'"
              :tooltip="copiedQq ? '已复制' : '复制 QQ 号'"
              @click="copyQq"
            >
              <Icon :name="copiedQq ? 'check' : 'copy'" size="md" :class="{ 'pe-check': copiedQq }" />
            </IconButton>
          </span>
        </div>
        <div class="row pe-src-row">
          <span class="rlabel">开源说明</span>
          <span class="pe-src-text">本软件为基于 Kimi Code 官方开源仓库的社区开源项目</span>
        </div>
        <button type="button" class="row pe-tech-toggle" @click="showTech = !showTech">
          <span class="rlabel">技术详情</span>
          <span class="pe-tech-toggle-right">
            <span class="hint">{{ showTech ? '收起' : '展开' }}</span>
            <Icon name="chevron-right" size="sm" class="pe-chev" :class="{ open: showTech }" />
          </span>
        </button>
        <div v-if="showTech" class="pe-tech-panel">
          <div class="pe-tech-item">
            <span class="pe-tech-k">服务地址</span>
            <span class="pe-tech-v">{{ serverAddrLabel }}</span>
          </div>
          <div class="pe-tech-item">
            <span class="pe-tech-k">工作目录</span>
            <span class="pe-tech-v">{{ status.workspace || '—' }}</span>
          </div>
          <div class="pe-tech-item">
            <span class="pe-tech-k">配置目录</span>
            <span class="pe-tech-v">{{ status.kimiHome || '—' }}</span>
          </div>
        </div>
      </div>
    </section>

    <section class="sec pe-sec pe-restart-sec">
      <Button variant="primary" class="pe-restart-btn" :disabled="restarting" :loading="restarting" @click="onRestart">
        {{ restarting ? '正在重启本地引擎…' : '重启本地引擎进程' }}
      </Button>
      <p class="pe-foot-note">{{ restartNote || '引擎异常或服务卡住时可尝试重启；配置与会话会保留。' }}</p>
    </section>
  </div>
</template>

<style scoped src="@moonshot-ai/app-components/settings-common.css"></style>

<style scoped>
.pe-root {
  display: flex;
  flex-direction: column;
  padding-bottom: var(--space-4);
}
.pe-sec {
  padding: var(--space-4) 0;
}
.pe-root > .pe-sec:first-child {
  padding-top: 0;
}
.pe-row .rlabel {
  min-width: 0;
  flex: 1;
}
.pe-status {
  font-family: var(--font-ui);
  font-size: var(--text-xs);
  line-height: var(--leading-normal);
  color: var(--color-text-faint);
}
.pe-status.ok {
  color: var(--color-success);
}
.pe-btn {
  flex: none;
}
.pe-badge {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  flex: none;
  padding: 4px 10px;
  border-radius: var(--radius-full);
  background: var(--color-accent-soft);
  color: var(--color-accent);
  font-family: var(--font-ui);
  font-size: var(--text-xs);
  font-weight: var(--weight-medium);
}
.pe-badge.on {
  color: var(--color-success);
}
.pe-dot {
  width: 6px;
  height: 6px;
  border-radius: var(--radius-full);
  background: currentColor;
}
.pe-check {
  color: var(--color-success);
}
.pe-src-row {
  flex-wrap: wrap;
}
.pe-src-text {
  flex: 1;
  min-width: 180px;
  font-family: var(--font-ui);
  font-size: var(--text-xs);
  line-height: var(--leading-normal);
  color: var(--color-text-muted);
  text-align: right;
}
.pe-tech-toggle {
  font-family: var(--font-ui);
}
.pe-tech-toggle-right {
  display: inline-flex;
  align-items: center;
  gap: var(--space-1);
}
.pe-chev {
  color: var(--color-text-faint);
  transition: transform var(--duration-fast) var(--ease-out);
}
.pe-chev.open {
  transform: rotate(90deg);
}
.pe-tech-panel {
  border-top: var(--p-hairline) solid var(--color-line);
  padding: var(--space-3) var(--space-4);
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
}
.pe-tech-item {
  display: flex;
  flex-direction: column;
  gap: 2px;
  user-select: text;
}
.pe-tech-k {
  font-family: var(--font-ui);
  font-size: var(--text-xs);
  color: var(--color-text-faint);
}
.pe-tech-v {
  font-family: var(--font-mono);
  font-size: var(--text-xs);
  line-height: 1.5;
  color: var(--color-text-muted);
  word-break: break-all;
  white-space: normal;
}
.pe-restart-sec {
  padding-bottom: 0;
}
.pe-restart-btn {
  width: 100%;
}
.pe-foot-note {
  margin: var(--space-2) 0 0;
  font-family: var(--font-ui);
  font-size: var(--text-xs);
  line-height: var(--leading-normal);
  color: var(--color-text-faint);
  text-align: center;
}
@media (max-width: 420px) {
  .pe-src-text {
    text-align: left;
  }
}
</style>
