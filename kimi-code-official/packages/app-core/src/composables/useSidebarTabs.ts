import { readonly, ref } from 'vue';
import { STORAGE_KEYS, safeGetString } from '../lib/storage';

const forceDesktopTabs = (() => {
  if (typeof window === 'undefined') return false;
  try {
    return window.localStorage?.getItem('kimi-force-desktop-ui') === '1' ||
      new URLSearchParams(window.location.search).get('desktopUi') === '1';
  } catch {
    return false;
  }
})();

const sidebarTabsState = ref<boolean>(forceDesktopTabs || safeGetString(STORAGE_KEYS.sidebarMultiTab) === '1');

export function setSidebarTabs(on: boolean): void {
  sidebarTabsState.value = on;
}

export function useSidebarTabs() {
  return {
    sidebarTabs: readonly(sidebarTabsState),
    setSidebarTabs,
  };
}
