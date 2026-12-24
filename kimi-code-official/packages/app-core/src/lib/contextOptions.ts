export interface ContextOption {
  label: string;
  value: number;
}

export const NORMAL_CONTEXT_OPTIONS: readonly ContextOption[] = [
  { label: '1M', value: 1048576 },
  { label: '512k', value: 524288 },
  { label: '256k', value: 262144 },
];

export const LOCAL_CONTEXT_OPTIONS: readonly ContextOption[] = [
  { label: '128k', value: 131072 },
  { label: '64k', value: 65536 },
  { label: '32k', value: 32768 },
  { label: '16k', value: 16384 },
];

export function contextOptionsFor(isLocal: boolean): readonly ContextOption[] {
  return isLocal ? LOCAL_CONTEXT_OPTIONS : NORMAL_CONTEXT_OPTIONS;
}

export function defaultContextSizeFor(isLocal: boolean): number {
  return isLocal ? 131072 : 1048576;
}

export function isLocalModelBaseUrl(baseUrl: string | undefined | null): boolean {
  return typeof baseUrl === 'string' && /^https?:\/\/(127\.0\.0\.1|localhost)(:|\/|$)/i.test(baseUrl.trim());
}

export function isLocalProviderId(providerId: string | undefined | null): boolean {
  return typeof providerId === 'string' && (providerId.startsWith('local-') || providerId === 'local');
}

export function isLocalModelContext(providerId: string | undefined | null, baseUrl?: string | null): boolean {
  return isLocalProviderId(providerId) || isLocalModelBaseUrl(baseUrl);
}

export function formatContextOptionLabel(size: number | undefined, isLocal: boolean): string {
  if (!size || !Number.isFinite(size) || size <= 0) {
    return formatContextOptionLabel(defaultContextSizeFor(isLocal), isLocal);
  }
  for (const opt of contextOptionsFor(isLocal)) {
    if (opt.value === size) return opt.label;
  }
  if (size >= 990000 && size <= 1100000) return '1M';
  if (size >= 495000 && size <= 530000) return '512k';
  if (size >= 255000 && size <= 263000) return '256k';
  if (size >= 126000 && size <= 132000) return '128k';
  if (size >= 63000 && size <= 66000) return '64k';
  if (size >= 31500 && size <= 33000) return '32k';
  if (size >= 15800 && size <= 16500) return '16k';
  if (size >= 1048576) return `${Math.round(size / 1048576)}M`;
  return `${Math.round(size / 1024)}k`;
}
