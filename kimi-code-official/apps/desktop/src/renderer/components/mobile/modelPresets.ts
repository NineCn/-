import { kimiSvg, deepseekSvg, minimaxSvg, qwenSvg, zhipuSvg, doubaoSvg } from './brandIcons';
const doubaoMonoSvg = doubaoSvg;

export interface PresetModelItem {
  model: string;
  displayName: string;
  maxContextSize: number;
  maxOutputSize?: number;
  reasoning: boolean;
  image?: boolean;
  video?: boolean;
  supportEfforts?: string[];
  offEffort?: string;
}

export interface EndpointVariant {
  key: string;
  label: string;
  id: string;
  displayName: string;
  type: string;
  protocol?: 'openai' | 'anthropic';
  baseUrl: string;
  keyPlaceholder: string;
  hint?: string;
  models: PresetModelItem[];
  local?: boolean;
  contextSize?: number;
}

export interface VendorPreset {
  key: string;
  name: string;
  subtitle: string;
  svg: string;
  badgeBg: string;
  variants: EndpointVariant[];
}

function m(
  model: string,
  displayName: string,
  maxContextSize: number,
  maxOutputSize?: number,
  reasoning = true,
  image = false,
  video = false,
  supportEfforts?: string[],
  offEffort?: string,
): PresetModelItem {
  return {
    model,
    displayName,
    maxContextSize,
    maxOutputSize,
    reasoning,
    image,
    video,
    ...(supportEfforts !== undefined ? { supportEfforts } : {}),
    ...(offEffort !== undefined ? { offEffort } : {}),
  };
}

const localPhoneSvg = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="6" y="2.5" width="12" height="19" rx="2.6"/><path d="M10 18.2h4"/><path d="M9.5 10.5 12 8l2.5 2.5M12 8v5"/></svg>`;

export const DOMESTIC_VENDOR_PRESETS: VendorPreset[] = [
  {
    key: 'kimi',
    name: 'Kimi（月之暗面）',
    subtitle: 'Kimi For Coding 套餐 / Moonshot 开放平台',
    svg: kimiSvg,
    badgeBg: '#0b0b0e',
    variants: [
      {
        key: 'coding-native',
        label: '官方原生',
        id: 'kimi-coding-native',
        displayName: 'Kimi 订阅套餐（官方原生）',
        type: 'kimi',
        baseUrl: 'https://api.kimi.com/coding/v1',
        keyPlaceholder: '套餐专用 API Key（sk-...）',
        hint: '在 kimi.com/code 控制台创建套餐专用 API Key，与开放平台按量 Key 不通用。也可将地址改为国际站 https://api.kimi.ai/coding/v1。',
        models: [
          m('k3.2-flash', 'Kimi K3.2 Flash', 1048576, undefined, true, true, true),
          m('k3.1-pro', 'Kimi K3.1 Pro', 1048576, undefined, true, true, true),
          m('k3.1-pro-highspeed', 'Kimi K3.1 Pro 高速版', 1048576, undefined, true, true, true),
          m('k3', 'Kimi K3', 1048576, undefined, true, true, true),
          m('k3-256k', 'Kimi K3 (256K)', 262144, undefined, true, true, true),
          m('kimi-for-coding', 'Kimi For Coding (K2.8)', 1048576, 32768, true, true, true),
          m('kimi-for-coding-highspeed', 'Kimi For Coding 高速版', 262144, 32768, true, true, true),
        ],
      },
      {
        key: 'coding-openai',
        label: 'OpenAI',
        id: 'kimi-coding-openai',
        displayName: 'Kimi 订阅套餐（OpenAI 兼容）',
        type: 'openai',
        protocol: 'openai',
        baseUrl: 'https://api.kimi.com/coding/v1',
        keyPlaceholder: '套餐专用 API Key（sk-...）',
        models: [
          m('k3.2-flash', 'Kimi K3.2 Flash', 1048576, undefined, true, true),
          m('k3.1-pro', 'Kimi K3.1 Pro', 1048576, undefined, true, true),
          m('k3', 'Kimi K3', 1048576, undefined, true, true),
          m('kimi-for-coding', 'Kimi For Coding (K2.8)', 1048576, 32768, true, true),
        ],
      },
      {
        key: 'coding-anthropic',
        label: 'Claude',
        id: 'kimi-coding-anthropic',
        displayName: 'Kimi 订阅套餐（Anthropic 兼容）',
        type: 'anthropic',
        protocol: 'anthropic',
        baseUrl: 'https://api.kimi.com/coding/',
        keyPlaceholder: '套餐专用 API Key（sk-...）',
        hint: '对应 Claude Code 使用的 Anthropic 端点，请求会自动落到 /coding/v1/messages。',
        models: [
          m('k3.1-pro', 'Kimi K3.1 Pro', 1048576, undefined, true, true),
          m('k3.2-flash', 'Kimi K3.2 Flash', 1048576, undefined, true, true),
          m('k3', 'Kimi K3', 1048576, undefined, true, true),
          m('kimi-for-coding', 'Kimi For Coding', 262144, 32768, true, true),
        ],
      },
      {
        key: 'standard',
        label: '按量 API',
        id: 'moonshotai-cn',
        displayName: 'Kimi 开放平台（按量）',
        type: 'openai',
        protocol: 'openai',
        baseUrl: 'https://api.moonshot.cn/v1',
        keyPlaceholder: '开放平台 API Key（sk-...）',
        models: [
          m('kimi-k3.1-pro', 'Kimi K3.1 Pro', 1048576, undefined, true, true),
          m('kimi-k2.7-code', 'Kimi K2.7 Code', 262144, undefined, true, true),
          m('kimi-k2.7-code-highspeed', 'Kimi K2.7 Code 高速版', 262144, undefined, true, true),
          m('kimi-k3', 'Kimi K3', 1048576, undefined, true, true),
        ],
      },
    ],
  },
  {
    key: 'deepseek',
    name: 'DeepSeek',
    subtitle: 'DeepSeek 官方 API（OpenAI 兼容）',
    svg: deepseekSvg,
    badgeBg: '#4d6bfe',
    variants: [
      {
        key: 'standard',
        label: '官方按量 API',
        id: 'deepseek',
        displayName: 'DeepSeek',
        type: 'openai',
        protocol: 'openai',
        baseUrl: 'https://api.deepseek.com',
        keyPlaceholder: 'sk-...',
        models: [
          m('deepseek-v4-flash', 'DeepSeek V4 Flash', 1048576, 393216, true, false, false, ['low', 'high', 'max'], 'none'),
          m('deepseek-v4-pro', 'DeepSeek V4 Pro', 1048576, 393216, true, false, false, ['low', 'high', 'max'], 'none'),
          m('deepseek-flash', 'DeepSeek Flash (V4.1)', 1048576, 393216, true, true, false, ['low', 'high', 'max'], 'none'),
        ],
      },
    ],
  },
  {
    key: 'minimax',
    name: 'MiniMax',
    subtitle: 'MiniMax M Plan（套餐 API Key）/ 按量 API',
    svg: minimaxSvg,
    badgeBg: 'linear-gradient(135deg, #e2167e, #fe603c)',
    variants: [
      {
        key: 'coding-cn',
        label: 'M Plan 国内',
        id: 'minimax-cn-coding-plan',
        displayName: 'MiniMax M Plan',
        type: 'anthropic',
        protocol: 'anthropic',
        baseUrl: 'https://api.minimaxi.com/anthropic',
        keyPlaceholder: 'sk-cp-...（粘贴 M Plan 专用 API Key）',
        hint: '支持 M Plan（Token Plan）套餐专用 API Key。已内置 M4 与 MiniMax 自部署 DeepSeek Flash（模型 ID：DeepSeek-Flash），默认勾选这两个。',
        models: [
          m('MiniMax-M4', 'MiniMax M4（旗舰 1M）', 1000000, 262144, true, true, false),
          m('DeepSeek-Flash', 'DeepSeek Flash（MiniMax 自部署 V4.1）', 1000000, 131072, true, true, false),
          m('MiniMax-M3.1-Flash', 'MiniMax M3.1 Flash（1M）', 1000000, 131072, true, true, false),
          m('MiniMax-M3', 'MiniMax M3', 1000000, 131072, true, true, false),
          m('MiniMax-M2.7', 'MiniMax M2.7', 204800, 131072, true, false, false),
        ],
      },
      {
        key: 'coding-global',
        label: 'M Plan 国际',
        id: 'minimax-coding-plan',
        displayName: 'MiniMax M Plan Global',
        type: 'anthropic',
        protocol: 'anthropic',
        baseUrl: 'https://api.minimax.io/anthropic',
        keyPlaceholder: 'sk-cp-...（M Plan 国际站 API Key）',
        hint: 'MiniMax 国际站 M Plan 专用 API Key；含 M4 与 DeepSeek-Flash。Anthropic 协议自动请求 /v1/messages。',
        models: [
          m('MiniMax-M4', 'MiniMax M4（旗舰 1M）', 1000000, 262144, true, true, false),
          m('DeepSeek-Flash', 'DeepSeek Flash（MiniMax 自部署 V4.1）', 1000000, 131072, true, true, false),
          m('MiniMax-M3.1-Flash', 'MiniMax M3.1 Flash（1M）', 1000000, 131072, true, true, false),
          m('MiniMax-M3', 'MiniMax M3', 1000000, 131072, true, true, false),
          m('MiniMax-M2.7', 'MiniMax M2.7', 204800, 131072, true, false, false),
        ],
      },
      {
        key: 'payg-cn',
        label: '按量 API',
        id: 'minimax-payg-cn',
        displayName: 'MiniMax 按量 API',
        type: 'openai',
        protocol: 'openai',
        baseUrl: 'https://api.minimaxi.com/v1',
        keyPlaceholder: 'sk-...（按量计费 API Key）',
        hint: '按量计费 OpenAI 兼容接口（请求 /v1/chat/completions），支持 M4-Highspeed 等按量专属模型。',
        models: [
          m('MiniMax-M4', 'MiniMax M4', 1000000, 262144, true, true, false),
          m('MiniMax-M4-Highspeed', 'MiniMax M4 高速版（按量）', 1000000, 262144, true, true, false),
          m('DeepSeek-Flash', 'DeepSeek Flash（V4.1）', 1000000, 131072, true, true, false),
          m('MiniMax-M3.1-Flash', 'MiniMax M3.1 Flash', 1000000, 131072, true, true, false),
        ],
      },
    ],
  },
  {
    key: 'qwen',
    name: '通义千问 Qwen',
    subtitle: '阿里云百炼 Coding 套餐 / DashScope 按量',
    svg: qwenSvg,
    badgeBg: 'linear-gradient(135deg, #6336e7, #6f69f7)',
    variants: [
      {
        key: 'coding-cn',
        label: 'Coding 套餐',
        id: 'alibaba-coding-plan-cn',
        displayName: '阿里云百炼 Coding 套餐',
        type: 'openai',
        protocol: 'openai',
        baseUrl: 'https://coding.dashscope.aliyuncs.com/v1',
        keyPlaceholder: 'sk-sp-...',
        models: [
          m('qwen3.7-plus', 'Qwen3.7 Plus', 1000000, 131072, true, true),
          m('qwen3.6-plus', 'Qwen3.6 Plus', 1000000, 65536, true, true),
          m('qwen3.5-plus', 'Qwen3.5 Plus', 1000000, 65536, true, true),
        ],
      },
      {
        key: 'standard',
        label: '百炼按量 API',
        id: 'alibaba-cn',
        displayName: '通义千问（百炼）',
        type: 'openai',
        protocol: 'openai',
        baseUrl: 'https://dashscope.aliyuncs.com/compatible-mode/v1',
        keyPlaceholder: 'sk-...',
        models: [
          m('qwen3.8-max', 'Qwen3.8 Max', 1000000, 131072, true, true),
          m('qwen3.7-max', 'Qwen3.7 Max', 1000000, 131072, true, true),
          m('qwen3.7-plus', 'Qwen3.7 Plus', 1000000, 131072, true, true),
          m('qwen-plus', 'Qwen Plus', 1000000, 32768, true, true),
          m('qwen-flash', 'Qwen Flash', 1000000, 32768, true, false),
        ],
      },
    ],
  },
  {
    key: 'glm',
    name: '智谱 GLM',
    subtitle: 'GLM Coding Plan 套餐 / BigModel 开放平台',
    svg: zhipuSvg,
    badgeBg: '#3859ff',
    variants: [
      {
        key: 'coding-cn',
        label: 'Coding 套餐',
        id: 'zhipuai-coding-plan',
        displayName: '智谱 GLM Coding 套餐',
        type: 'openai',
        protocol: 'openai',
        baseUrl: 'https://open.bigmodel.cn/api/coding/paas/v4',
        keyPlaceholder: '...（智谱 API Key）',
        models: [
          m('glm-5.4', 'GLM-5.4', 1000000, 131072, true, true),
          m('glm-5.3', 'GLM-5.3', 1000000, 131072, true, false),
          m('glm-5.3-flash', 'GLM-5.3-Flash', 1000000, 131072, true, true),
        ],
      },
      {
        key: 'standard',
        label: '开放平台按量',
        id: 'zhipuai',
        displayName: '智谱开放平台',
        type: 'openai',
        protocol: 'openai',
        baseUrl: 'https://open.bigmodel.cn/api/paas/v4',
        keyPlaceholder: 'xxx.xxx（智谱 API Key）',
        models: [
          m('glm-5.4', 'GLM-5.4', 1000000, 131072, true, true),
          m('glm-5.3-flash', 'GLM-5.3-Flash', 1000000, 131072, true, true),
          m('glm-4.7-flash', 'GLM-4.7-Flash（免费）', 202752, 131072, true, true),
        ],
      },
    ],
  },
  {
    key: 'seed',
    name: 'Seed（火山方舟）',
    subtitle: '字节豆包 Seed / 火山方舟 Coding Plan',
    svg: doubaoMonoSvg,
    badgeBg: 'linear-gradient(135deg, #3370ff, #00d6b9)',
    variants: [
      {
        key: 'coding-cn',
        label: 'Coding 套餐',
        id: 'volcengine-coding-plan',
        displayName: '火山方舟 Coding Plan',
        type: 'openai',
        protocol: 'openai',
        baseUrl: 'https://ark.cn-beijing.volces.com/api/coding/v3',
        keyPlaceholder: 'ark-... 或方舟 API Key',
        models: [
          m('doubao-seed-2.1-pro', 'Seed 2.1 Pro', 1048576, 262144, true, true),
          m('doubao-seed-2.1-lite', 'Seed 2.1 Lite', 1048576, 262144, true, true),
          m('doubao-seed-evolving', 'Seed Evolving', 1048576, 262144, true, true),
          m('doubao-seed-2.0-mini', 'Seed 2.0 Mini', 262144, 131072, true, true),
        ],
      },
      {
        key: 'standard',
        label: '火山按量 API',
        id: 'volcengine',
        displayName: '火山方舟（Seed）',
        type: 'openai',
        protocol: 'openai',
        baseUrl: 'https://ark.cn-beijing.volces.com/api/v3',
        keyPlaceholder: '方舟 API Key',
        hint: '若使用自建推理接入点，可在下方「自定义模型 ID」填入 ep-xxxxxxxx 接入点编号。',
        models: [
          m('doubao-seed-2-2-turbo-261215', 'Seed 2.2 Turbo', 1048576, 262144, true, true),
          m('doubao-seed-2-1-pro-260628', 'Seed 2.1 Pro', 262144, 262144, true, true),
          m('doubao-seed-2-0-pro-260215', 'Seed 2.0 Pro', 262144, 131072, true, true),
        ],
      },
    ],
  },
  {
    key: 'local-phone',
    name: '手机本地模型',
    subtitle: 'MobiInfer / Tarkh / llama.cpp / Ollama',
    svg: localPhoneSvg,
    badgeBg: 'linear-gradient(135deg, #0ea5e9, #22c55e)',
    variants: [
      {
        key: 'mobiinfer',
        label: 'MobiInfer',
        id: 'local-mobiinfer',
        displayName: 'MobiInfer 本地',
        type: 'openai',
        protocol: 'openai',
        local: true,
        contextSize: 131072,
        baseUrl: 'http://127.0.0.1:8080/v1',
        keyPlaceholder: '未开启鉴权可留空；开启鉴权填本地 Key',
        hint: '适用指南路线 A（MobiInfer v0.5.10+）。先在 MobiInfer 设置中开启 Local API（模型 API 服务）并保持模型已加载，再点下方「扫描本机模型服务」自动获取地址和模型 ID。若改过端口请同步修改上方地址。',
        models: [],
      },
      {
        key: 'tarkh',
        label: 'Tarkh',
        id: 'local-tarkh',
        displayName: 'Tarkh 本地',
        type: 'openai',
        protocol: 'openai',
        local: true,
        contextSize: 131072,
        baseUrl: 'http://127.0.0.1:8080/v1',
        keyPlaceholder: '粘贴 Tarkh「Models → 分享」里的 tk- Key',
        hint: '适用指南路线 B（Tarkh）。Tarkh 固定监听 127.0.0.1:8080（与 MobiInfer 默认端口相同，请勿同时开启），需 Bearer 鉴权：在 Tarkh App「Models → 分享（Share）」复制 API Key（tk-…）粘贴到上面，然后点「在线拉取模型」或点「扫描本机模型服务」。默认模型 ID 为 quanta-local。',
        models: [
          m('quanta-local', 'Tarkh 默认 ID（quanta-local）', 16384, 4096, false, false, false),
        ],
      },
      {
        key: 'openai-local',
        label: '通用 OpenAI 兼容',
        id: 'local-openai',
        displayName: '本地 OpenAI 兼容模型',
        type: 'openai',
        protocol: 'openai',
        local: true,
        contextSize: 131072,
        baseUrl: 'http://127.0.0.1:8080/v1',
        keyPlaceholder: '可留空（自动使用占位 Key）',
        hint: '适用 llama.cpp（llama-server）、Termux Ollama（通常 http://127.0.0.1:11434/v1）、PocketPal 等任何在本机提供 /v1 OpenAI 兼容接口的服务。可直接改端口后点「扫描本机模型服务」自动识别。',
        models: [],
      },
    ],
  }
];

export { doubaoSvg };
