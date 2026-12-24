# KimiCoder for Android（基于官方源码的手机版 · v3.1）

基于 GitHub 官方开源仓库 [`MoonshotAI/kimi-code`](https://github.com/MoonshotAI/kimi-code)，将官方 **Agent 引擎（`agent-core-v2` + `kap-server`）** 和**桌面版主界面组件**直接运行在安卓手机本地；模型仅通过 API Key 接入国内各厂商（含 Coding 套餐路径），**不含 Kimi 账号登录功能**。

## 架构与还原方式

1. **官方桌面版主分支组件**
   - 使用官方 `apps/desktop` Web 构建（`vite.web.config.ts`），默认走官方 `App.vue` 桌面分支（`!isMobile`），不采用远程控制壳 `MobileAppShell`。
   - 首页为官方 `ConversationPane` 桌面非移动分支：`KIMI⟨Coder⟩` 字标（`Coder` 字号已加大）、小鲸鱼 `KimiMascotPeek`、左对齐的 `默认工作区` 胶囊（已隐藏「本地」环境胶囊，胶囊行与输入卡片保留 14px 间距）、`输入 @ 引用文件，以 / 开头使用命令或技能`、权限胶囊、模型/推理档位胶囊（未配置模型时显示「选择模型」）、圆形发送按钮。输入卡片宽度铺满（左右各留 8px），占位提示词完整显示不省略。
   - 聊天页使用官方桌面 `ChatHeader`、工具卡、代码块、Diff 与审批卡片。
2. **手机窄屏抽屉适配**
   - 官方 `Sidebar.vue` 原组件（`Kimi Code` 标识、`新建会话`、`搜索`、`进行中 / 已完成 / 项目` 分段、项目分组会话树、底部放大的设置齿轮与放大的 KimiCoder 字样（模型/API 入口统一收进模型选择菜单「添加 / 管理模型 API」，手机与引擎设置在设置弹窗「手机与引擎」页签内）），在宽度 `< 820px` 时作为固定抽屉滑出（0.28s 缓出曲线 + 遮罩淡入淡出），点击会话、新建会话或点击遮罩自动收起。左上角 `panel-expand` 按钮唤出。
   - 抽屉模式下覆盖官方 `ChatHeader` 的 `max-width: 640px` 隐藏规则，保留桌面顶栏会话标题和菜单。
   - 官方 `SettingsDialog.vue` 自带窄屏响应式布局，点侧栏右下角齿轮打开官方设置（外观、语言、模型供应商等）。

## 去除的说明文案与视觉/交互打磨

- 启动页：去掉「官方开源引擎 · 手机本地运行 · API 直连」副标题和常驻 JSON 日志框；只保留吉祥物 PNG 图标（居中平滑淡入，无位移跳变）、`KimiCoder` 名称与蓝色细进度条。系统级启动窗（Android 12+ `windowSplashScreen*`）使用透明占位图标 + 浅色背景（避免 SystemUI 对矢量图标的圆形裁切与不绘制问题，也不再出现正方形 Logo 突跳），与浅色启动页背景 `#FFFFFF` 一致；状态栏为浅色底深色图标。日志仅在启动失败时手动点「查看日志」展开。
- 模型配置页：去掉「API 直连 / 无需登录 Kimi 账号」徽章和长段宣传说明，以及底部冗余解释文案；只保留简洁的「模型服务」与「已添加」列表。
- 图标：桌面/自适应图标与启动页图标统一使用官方原文件 `apps/desktop/build/icon.png`（蓝色吉祥物 + 深色终端 `>_`），替换掉原来的黑底白 K 图标。
- 动效：WebView 进入 420ms 淡入；抽屉滑出/遮罩淡入淡出；模型弹窗遮罩淡入 + 面板 `scale` 缩放过渡；首页字标与输入框轻量错峰上浮入场；卡片、模型 chips、输入框聚焦光晕与按钮按压缩放过渡；支持 `prefers-reduced-motion` 无障碍降级。

## 为什么移除了 Kimi 账号登录

官方代码的 Kimi 登录走的是 RFC 8628 设备码授权（`verification_uri` + `user_code`，无需在客户端输密码），技术上能在手机发起。但登录后获得的是个人 **Kimi Code 订阅套餐 token**，本工程属于个人修改、非官方构建的第三方客户端，官方并未承诺非官方客户端使用订阅套餐不会触发风控/封禁，存在不可排除的账号风险。因此按「有封号风险则去掉登录」原则，在代码中彻底禁用了登录功能：

- `App.vue` 强制桌面 API 模式不渲染 `LoginDialog`（即使组件 emit `login` 也不会弹授权框）。
- `Composer.vue` 中原本未登录时的 `Sign in` 胶囊替换为「选择模型」胶囊（点选 API 模型或模型菜单入口）。
- `Sidebar.vue` 底部去掉 `UserMenu`（`未登录`）账户菜单，替换为静态 `Kimi Code` 标识；同时不挂载 `RcDeviceSwitcher`（避免远程控制模块发起需要 Kimi 登录的后台接口轮询）。
- `SettingsDialog.vue` 过滤掉「账户」与「远程控制」Tab。
- `ProvidersPanel.vue` 隐藏官方 `Kimi 订阅（内置托管）` 分组与 `ManagedProviderView`，只保留自定义 API 供应商管理。

## 内置 API 厂商预设（模型弹窗）

侧栏底部蓝色立方体按钮（或首次启动未配置模型时自动弹出）打开「模型」弹窗（`MobileModelsView`），直接调用官方 client 的 `addProvider` / `updateProvider` / `deleteProvider` / `setModel` / `fetchProviderModels` 写入官方 `config.toml`：

- **Kimi（月之暗面）**：订阅套餐支持 4 个并列入口（使用 kimi.com/code 控制台创建的**套餐专用 API Key**，官方文档支持第三方工具以 API Key 方式接入，无需 OAuth 账号登录）：
  - `官方原生`：`https://api.kimi.com/coding/v1`，`type: kimi`（官方原生请求器）
  - `OpenAI`：`https://api.kimi.com/coding/v1`（OpenAI 兼容格式）
  - `Claude`：`https://api.kimi.com/coding/`（Anthropic 兼容格式，落到 `/coding/v1/messages`）
  - `按量 API`：`https://api.moonshot.cn/v1`（开放平台按量 Key）
  - 套餐模型 ID 内置 `k3.2-flash`、`k3.1-pro`、`k3.1-pro-highspeed`、`k3`、`k3-256k`、`kimi-for-coding`、`kimi-for-coding-highspeed`，支持「在线拉取模型」与自定义模型 ID；国际套餐可直接把地址改为 `https://api.kimi.ai/coding/v1`。
- **DeepSeek**：`https://api.deepseek.com`
- **MiniMax**（支持 M Plan / Token Plan 套餐专用 API Key，通常为 `sk-cp-...`，提示语明示）：三个并列入口：
  - `M Plan 国内`：`https://api.minimaxi.com/anthropic`（Anthropic 协议，自动请求 `/v1/messages`，地址不带 `/v1`），模型内置 `MiniMax-M4`（1M 上下文，默认勾选）、`DeepSeek-Flash`（MiniMax 自部署 DeepSeek V4.1 Flash，官方模型 ID 为 `DeepSeek-Flash`，1M 上下文、支持图片输入，默认勾选）、`MiniMax-M3.1-Flash`、`MiniMax-M3`、`MiniMax-M2.7`
  - `M Plan 国际`：`https://api.minimax.io/anthropic`（Anthropic 协议，模型同国内 M Plan）
  - `按量 API`：`https://api.minimaxi.com/v1`（OpenAI 兼容协议，按量计费 Key）
- **通义千问 Qwen**：Coding `https://coding.dashscope.aliyuncs.com/v1`、百炼按量 `https://dashscope.aliyuncs.com/compatible-mode/v1`
- **智谱 GLM**：Coding `https://open.bigmodel.cn/api/coding/paas/v4`、按量 `https://open.bigmodel.cn/api/paas/v4`
- **Seed（字节火山方舟）**：Coding Plan `https://ark.cn-beijing.volces.com/api/coding/v3`、按量 `https://ark.cn-beijing.volces.com/api/v3`

支持自定义 baseUrl、自定义模型 ID（如火山 `ep-xxx`）、在线拉取模型列表。

## 应用品牌、版本与署名

- 软件名：**KimiCoder**（`AndroidManifest.xml` 标签、`strings.xml`、启动页、侧栏头部与底部、Web `<title>`、首页字标 `KIMI⟨Coder⟩` 均已统一）。
- 当前版本：**3.2**（`app/build.gradle.kts` 中 `versionName = "3.2"`、`versionCode = 54`）。后续每次小升级迭代将 `versionName` **+0.1** 并将 `versionCode` 同步 **+1**（保证 Android 可覆盖升级）；界面「关于 → 应用信息 → 版本号」直接通过 `KimiAndroid.getAppInfo()` 读取 `BuildConfig.VERSION_NAME`，会自动跟随 Gradle 版本号，无需手工改界面文本。
- 在 设置 →「关于」（应用信息）栏中标注：
  - 软件名称：KimiCoder
  - 版本号：3.2（运行时读取 `BuildConfig.VERSION_NAME`）
  - 作者：Nine
  - 联系方式：QQ: 2053157713（右侧带官方复制图标按钮，点击复制 QQ 号）
  - 开源说明：本软件为基于 Kimi Code 官方开源仓库的社区开源项目（完整显示、无省略截断）
  - 该栏同时隐藏了内部服务端版本号/监听地址以免与软件版本混淆；原生权限设置卡中也同步标注了作者与开源说明。


## v1.2 更新与修复记录

- **默认主题改为月之亮面（浅色）**：`useAppearance.ts` 未设置 `kimi-web.color-scheme` 时默认返回 `light`，原生启动窗/启动页/状态栏/导航栏底色同步为 `#FFFFFF` 并启用深色状态栏图标；手动切换主题仍正常保存。
- **首页视觉调整**：`KimiCodeWordmark.vue` 中 `Coder` 字号从 40 调到 45、字宽相应放大并微调两侧尖括号位置；工作区胶囊行左端与下方输入卡片左端对齐（均为 `x=8px`），隐藏「本地」环境胶囊，胶囊行与卡片间距从 0 增至 14px。
- **模型下拉与二级菜单**：修复 Android WebView 中 `vh/dvh` 计算为 0 导致菜单 `max-height: 0` 打不开的问题，改用 JS 同步的像素变量 `--kimi-win-h`；模型菜单宽度/位置约束在屏幕内；「思考强度 / 切换供应商」等子菜单改为覆盖在主菜单区域内的手机端二级页面（带「‹ 返回」按钮，点击只关闭子菜单，不再超出屏幕或重叠）。
- **在线拉取模型 TLS 修复**：针对内嵌 Node 报 `SELF_SIGNED_CERT_IN_CHAIN`（`fetch failed`）问题，启动时拼接系统根证书到 `filesDir/sys-cacerts.pem` 并注入 `SSL_CERT_FILE`、`NODE_EXTRA_CA_CERTS`、`SSL_CERT_DIR`；同时增加原生 `HttpURLConnection` 拉取 `/models` 兜底（`AndroidBridge.fetchModelsNative`）。
- **输入框与错误文案**：首页与聊天底部输入卡片加宽至 `innerWidth - 16px`（412px 屏宽下为 396px），提示词整句显示；修复聊天输入框被 `<Teleport>` 拉入右侧面板的问题；模型请求重试/失败信息允许换行完整显示，不再 `...` 截断。
- **设置页**：窄屏全屏固定于顶部 `top: 0`，收起空白标题占位栏，将 `×` 关闭按钮固定在右上角并避让 Tab 栏，隐藏移动端横向滚动条灰条。
- **其它交互修复**：安卓物理返回键优先依次关闭模型菜单/模型弹窗/设置弹窗/侧栏抽屉，不误退 App；自定义模型的「图片理解 / 视频理解」勾选默认关闭并标注「自定义模型能力」。

## 本地引擎与构建

- 官方 `@moonshot-ai/kap-server`（含 `agent-core-v2`）经 esbuild 打成单文件 `server.mjs`（`scripts/build-server.mjs`），由内置 Termux Node.js 26（`bionic` `/system/bin/linker64`）在应用沙箱执行，监听 `127.0.0.1` 随机端口，WebView 加载 `http://127.0.0.1:<port>/?kimi_onboarded=1&desktopUi=1`。
- 内置 Termux `bash`、`rg`、`fd`、`git`（含 HTTPS helper）及全部 ELF 依赖；可执行文件以 `lib*_bin.so` 放 `jniLibs` 并开启 `extractNativeLibs`，版本号 soname 安全改写为 `.so` 结尾（`scripts/prepare_native_libs.py`）。支持 `arm64-v8a` 与 `x86_64`。
- `KIMI_SHELL_PATH` 指向内置 `bash`；`KIMI_CODE_HOME` 指向应用私有目录存 `config.toml`；默认工作区为 `filesDir/workspace`（自动注册并信任）。
- CSS 兼容后处理 `scripts/patch-web-dist.mjs` 在每次 `pnpm --filter kimi-code-app run build:web` 后执行（展开 `inset`、补 `mask-*` 前缀，字符状态机处理转义并校验引号/括号平衡），再同步到 `app/src/main/assets/web-dist` 后用 `./gradlew.bat :app:assembleDebug` 打包。

## 实测验证

在 Android 14（WebView 113）与 Android 11（WebView 83 兼容）模拟器安装验证：全新安装首次进入显示干净的深色启动页与模型弹窗；首页输入框已紧凑、无 `Sign in` 登录按钮；抽屉、官方设置（无账户 Tab、无订阅卡）、模型供应商面板均正常；本地 OpenAI 兼容 Mock 驱动官方 Agent 完成 Bash/Write（审批+落盘+Diff）/Grep 工具调用。真实厂商模型响应需填入用户自己的 API Key 调用。

## 手机文件读写、屏幕操作与多模态能力

1. **手机全盘文件读写**
   - Manifest 声明 `MANAGE_EXTERNAL_STORAGE`、媒体读取权限（Android 13+ `READ_MEDIA_IMAGES` / `READ_MEDIA_VIDEO`）与启动器应用 `<queries>`。
   - 原生「手机权限与屏幕设置」页（侧栏底部滑块图标，或桥接 `KimiAndroid.openNativeSettings()`）实时显示权限状态并提供一键跳转系统「所有文件访问权限」设置、无障碍设置与媒体权限申请；状态每 1.2 秒自动刷新。
   - 授权后，应用内 Node 中的官方 `Read`/`Write`/`Edit`/`Bash`/`Grep`/`Glob`/`ReadMediaFile` 可直接读写 `/storage/emulated/0/Documents`、`DCIM`、`Download` 等公共目录。默认工作区内放置 `sdcard` 软链接指向 `/storage/emulated/0`（`$HOME/sdcard` 同样存在），方便文件浏览器直接选入。
   - 模拟器已实测：Bash 写入/读回 `/storage/emulated/0/Documents/KimiTest/rw.txt`，`Read` 读取用户预置的 `from_user.txt`（返回 `1 USER_PHONE_TEXT_12345`）。

2. **屏幕操作 + 屏幕理解（无障碍 + 官方 MCP）**
   - 原生无障碍服务 `KimiAccessibilityService`（「Kimi Code 屏幕助手」，声明 `canPerformGestures`、`canRetrieveWindowContent`、`canTakeScreenshot`）支持：无障碍截屏（无需 MediaProjection 弹窗）、点击、长按、滑动、输入文本（SET_TEXT + 剪贴板粘贴兜底）、系统返回/桌面/最近任务/通知栏、按包名或中文名启动 App、跨窗口合并读取可见 UI 控件树（含 centerX/centerY 触控坐标）。
   - 内置本地回环 HTTP MCP 服务器 `AndroidMcpServer`（`127.0.0.1` 随机端口），提供 8 个工具：`android_screenshot`、`android_ui_tree`、`android_tap`、`android_long_press`、`android_swipe`、`android_input_text`、`android_key`、`android_launch_app`。
   - 启动 Node 前自动把 `{ transport: "http", url: "http://127.0.0.1:<port>/mcp", enabled: true, deferred: false }` 写入 `$KIMI_CODE_HOME/mcp.json` 的 `mcpServers["android-device"]`，由**官方 `agent-core-v2` 原生 MCP 子系统**加载并转换为 `mcp__android-device__*` 工具注入模型。
   - 官方 `output.ts` 会把 MCP 返回的 `type: "image"` 块转成模型图像输入：已实测模型调用 `mcp__android-device__android_screenshot` 后，下一轮模型请求中出现 `data:image/jpeg;base64` 真实手机截屏（`SCREENSHOT_IMAGE_REACHED_LLM=true`）；调用 `mcp__android-device__android_tap` 成功派发触控（返回「已点击屏幕坐标」）。
   - 注意：截屏理解需要所选模型具备 `image_in` 能力（Kimi、GLM 视觉版、Qwen 视觉版等）；标注 `FLAG_SECURE` 的银行/隐私页面由系统禁止截屏，无障碍服务也无法读取其内容。

3. **图片、视频输入与理解**
   - 桌面输入框 `+` 附件走原生系统文件选择器（WebView `onShowFileChooser`，`<input type="file" multiple>` 支持图片、视频与任意文件），已实测同时注入手机 PNG 与 MP4 后输入框显示官方缩略图附件卡（图片 `1` + 带播放图标视频 `2`），发送后模型输入收到图片块（`COMPOSER_IMAGE_IN_PROMPT=true`）。
   - `ReadMediaFile` 工具可直接读取手机路径的图片和视频：图片已实测以 `data:image/png;base64` 图像块进入模型输入；视频写入会话媒体库并产出 `video_url` 引用，在 Kimi 原生（`type: 'kimi'`）请求器下通过官方 `kimiFiles` 上传给模型理解（无需手机本地 ffmpeg 解码）。
   - Kimi 预设模型默认开启 `image_in` 与 `video_in` 能力标识；自定义模型输入下方提供「图片输入/理解」「视频输入/理解」勾选框，供按所选模型能力显式开启。

截图见 `screenshots/`（01–05 为基础 UI，06 为图片+视频附件上传，07 为权限面板，08 为 MCP 截屏实采画面）。

## v1.3 更新说明

- **MiniMax M Plan 模型更新**：依据 MiniMax 官方 Model Overview 文档，M Plan 国内/国际套餐模型列表更新为 `MiniMax-M4`（1M 上下文、原生多模态）、`DeepSeek-Flash`（MiniMax 自部署的 DeepSeek V4.1 Flash，官方指定模型 ID 为 `DeepSeek-Flash`，1M 上下文、支持文本与图片输入）、`MiniMax-M3.1-Flash`、`MiniMax-M3`、`MiniMax-M2.7`；默认勾选 `MiniMax-M4` + `DeepSeek-Flash`（对应官方 M4 规划 + DeepSeek Flash 执行的高性价比组合）。按量 API 入口额外提供 `MiniMax-M4-Highspeed`。

## v1.4 更新说明

- **模型选择卡片紧凑化**：主模型菜单行高压缩（双行项 44px、单行操作项 34px、标签 22px），「最近使用」「供应商列表」分区限高（2.5 / 3 行后内部滚动），整体卡片高度更紧凑美观；「思考强度 / 切换供应商」二级菜单改为与内容等高的单卡片内嵌视图（去掉原先 300px 最小高度与绝对定位产生的底部大片空白和外层边框残影）。
- **Coder 字样继续放大**：字标中 `Coder` 的 `font-size` 从 45 提至 54、宽度比例与两侧尖括号位置同步调整，整体字标宽度微增至约 74vw，保持与 `KIMI` 基线对齐。

## v1.5 更新说明

- **缩小 `Coder` 与尖括号间距**：在 `KimiCodeWordmark.vue` 中把左尖括号 `<` 向右移（`translate(-2, 0)`）、右尖括号 `>` 向左移（`translate(-1, 0)`），`Coder` 字宽比例由 132 调整为 126（字号仍保持 54），两侧视觉间隙各缩小约一半，并收紧字标 `viewBox` 宽度避免整体缩回。

## v1.6 更新说明

- **修复未配置模型时「选择模型」下拉为空的问题**：原官方桌面菜单在没有任何已保存模型时只渲染「思考强度 + 搜索模型」。现在：
  - 未保存任何模型时点首页/输入框的「选择模型」胶囊，直接打开六厂商 API 配置弹窗（`MobileModelsView`）。
  - `configure-model` 事件统一改为打开该 API 配置弹窗（原先打开官方设置里的供应商页），侧栏、聊天输入框、模型菜单行为一致。
  - 模型下拉菜单底部常驻「添加 / 管理模型 API」入口（点击关闭下拉并打开 API 配置弹窗）；空列表状态下拉改为显示引导文案 + 「＋ 选择 / 添加模型」按钮，并隐藏无意义的思考强度与搜索框。

## v1.7 更新说明

- **启动动画上移**：启动页吉祥物与文字整体中心上移至屏幕几何中心上方（吉祥物中心上移 68dp、文案栏同步上移），不再偏下。
- **首页间距与下拉宽度**：工作区胶囊行与输入卡片间距从 14px 收到 7px（吉祥物仍贴在卡片右上角边缘）；模型下拉菜单宽度改为 `min(310px, 84vw)` 并右对齐到输入工具栏内侧，不再横贯全屏。
- **权限默认「完全自动」**：`config.toml` 缺省写入 `default_permission_mode = "auto"`（不覆盖用户已有设置），前端 `permissionMode` / `loadStickyPermission` / `permissionsStore` 默认值同步从 `manual` 改为 `auto`（对应 UI 标签「完全自动」，与「必要时询问」`yolo` 区分）。
- **DeepSeek 四档推理（Off / Low / High / Max）**：DeepSeek 预设模型声明 `supportEfforts = ["low", "high", "max"]` 与 `offEffort = "none"`，菜单显示 `Off / Low / High / Max`；并在 OpenAI 协议层 `encodeThinking` 为 `deepseek-*` 模型输出 DeepSeek 原生报文：Off → `{"thinking":{"type":"disabled"}}`；Low/High/Max → `{"thinking":{"type":"enabled"},"reasoning_effort":"low|high|max"}`。
- **数据与隐私**：`agent-core-v2` 遥测默认开启时确实会周期上报事件到 `https://telemetry-logs.kimi.com/v1/event`（匿名设备 ID、事件属性/模型名，官方说明不含代码与对话正文；前端渲染层 `track` 因无 Electron 桥在 WebView 本就不发）。本版本在 `config.toml` 中默认补写 `telemetry = false`（用户手动开关后不再覆盖），默认零上报，并在「数据与隐私」栏加透明说明。
- **插件市场实测结论**：目录（13 个插件，托管于火山 TOS）不登录即可拉取（HTTP 200），带条目 `sha256` 安装可真实下载解压（实测 `superpowers` 安装后 15 个技能进入工作区技能列表并可被会话使用，卸载正常）。纯技能插件可直接用；依赖桌面 Chrome/浏览器扩展、`npx`/Python 或云端账号授权的插件其外部工具在手机端受限，已在插件面板加提示。
- **手机操控吉祥物悬浮窗（仿 KimiWork 桌宠）与操控优化**：
  - 新增 `PhoneControlOverlay.kt`：用手机内置无障碍服务 `TYPE_ACCESSIBILITY_OVERLAY` 窗口（浮在其他 App 上方、无需额外悬浮窗授权、不拦截窗外触摸），蓝色吉祥物圆球带柔光与左右眨眼倾斜动效，旁边显示「操控中 / 已暂停」徽章；位置可拖动。
  - 手机控制 MCP 工具执行时自动弹出悬浮球，闲置 15 秒自动隐藏（暂停时永不隐藏）。点吉祥物展开控制卡：
    - `暂停操控`：挂起后续所有手机控制工具调用，用户可以直接用手指在其他 App 上手动操作，直到点「继续操控」后原挂起指令恢复执行。
    - `继续操控`：唤醒暂停锁并恢复自动操控。
    - `终止操作`：立即唤醒并拒绝后续指令、调用本地 KAP `POST /api/v1/sessions/{id}:cancel` 中断当前会话 Agent 循环并退出手机操控态；若开启了「启用桌宠」则保留小精灵常驻屏幕（仅收起暂停/终止面板并清空生气状态），未开启桌宠时才隐藏悬浮球。
  - MCP 服务超时与 `mcp.json` 的 `toolTimeoutMs` 提升至 600000ms（支持最长 9 分钟暂停挂起，超时后优雅返回避免线程永久悬挂）。
  - 新增工具 `android_tap_text`（按文字/描述查找控件并点击可点击父节点，失败回退坐标，找不到时返回当前可点击项候选）、`android_wait`（等待页面加载稳定）；`android_input_text` 先自动聚焦、支持剪贴板兜底并返回正确 `isError`；`android_key` 新增 `clear_text`（清空输入框）与 `paste`（粘贴）。

### 手机本地部署模型接入（MobiInfer / Tarkh / llama.cpp / Ollama）

- 模型弹窗新增第 7 张厂商卡「手机本地模型」，三个并列入口：
  - **MobiInfer**：`http://127.0.0.1:8080/v1`（官方源码 `formatLoopbackEndpoint` 格式，`type: openai`；未开鉴权 Key 可留空，自动使用占位 Key `local`）。
  - **Tarkh**：`http://127.0.0.1:8080/v1`（官方固定监听 `127.0.0.1:8080`，Bearer 鉴权，需粘贴 Tarkh App「Models → 分享」里的 `tk-` Key；预置官方默认模型 ID `quanta-local`）。
  - **通用 OpenAI 兼容**：适配 llama.cpp `llama-server`、Termux Ollama（可改 `http://127.0.0.1:11434/v1`）、PocketPal 等。
- **一键扫描本机模型服务**：原生桥 `KimiAndroid.probeLocalServers()` 并行探测常见本机端口（8080/8081/8000/8001/11434/1234/8888/9000），纯 Java 回环 HTTP 无 CORS 限制；自动识别已运行服务并拉取 `/v1/models` 真实模型列表填入勾选；检测到 401 鉴权服务时也会提示补 Key。本地「在线拉取模型」优先走原生桥避免跨域/证书干扰，Key 留空自动用占位 Key。
- **上下文窗口可编辑**：本地卡片提供「上下文窗口」分段按钮组（`128k / 64k / 32k / 16k`），保存时写入所有勾选模型的 `maxContextSize` 并约束 `maxOutputSize`（避免 Agent 上下文超过本地服务窗口报 400）；自定义模型 ID 同样继承该上下文与「思考能力」勾选。

### 悬浮吉祥物外观重做与上下文选择器（并入 1.7）

- **吉祥物外观**：参照官方参考图像素比例重绘 `MascotView`——果冻蓝渐变（上 `#6A94F8` → 中 `#5285F5` → 底部更亮 `#76A5F8`）+ 左上柔光与底部回亮光晕 + 薄高光边；外围一圈粉彩彩虹半透明光圈（`SweepGradient` 柔光模糊、11s 缓慢旋转，画布留白充足不再裁出方框）；暖白胶囊眼间距 `0.60R`；随机自然眨眼与闲置轻张望。
- **视线跟随点击**：窗口加 `FLAG_WATCH_OUTSIDE_TOUCH`，屏幕任意位置（含其它 App）点击时眼睛平滑看向点击点，鼠标移入悬浮窗也会跟随视线。
- **双图标极简控制条**：去掉旁边的文字徽章，点吉祥物只弹出圆角小胶囊内两个纯图标按钮——暂停 `||`（蓝色）/ 继续 `▶`（蓝色）与停止方块（蓝灰色），全蓝/灰配色不用红色。
- **上下文窗口选项**：规则统一在 `app-core/lib/contextOptions.ts`。普通模型只可选 `1M / 512k / 256k`（默认 `1M`）；当且仅当为手机本地部署模型（严格指通过「手机本地模型」卡片创建的 `local-*` 供应商）时只可选 `128k / 64k / 32k / 16k`（默认 `128k`）。模型下拉新增「上下文」行与二级卡片选择器，实时通过 `POST /api/v1/config` 合并更新对应模型 `maxContextSize`（不覆盖同模型其它参数）；各厂商模型配置卡也提供统一上下文下拉框，保存时写入配置。

## v1.8 更新说明

- **悬浮吉祥物呼吸摆动与桌宠模式**：
  - `MascotView` 增加正弦呼吸式上下浮动动画（周期 3.4s、幅度约 ±3.4dp，2.6s 无交互时平滑渐入，拖动或点击跟随视线时柔和收敛），保留彩虹光圈旋转与自然眨眼。
  - 在 **设置 → 通用 → 外观**（外观行下方）新增 **「启用桌宠」Switch**；原生「手机与引擎设置」页同步提供同一开关，状态保存在 SharedPreferences（`kimi_pet_prefs/pet_enabled`），重启应用或从悬浮窗权限设置页返回会自动恢复显示。
  - 开启桌宠后长期常驻屏幕，闲置不再自动隐藏（控制条胶囊自动收起）。**未处于手机操控模式时**（无近期手机控制工具调用且未暂停）点击蓝球直接跳转回 KimiCoder（`FLAG_ACTIVITY_NEW_TASK | SINGLE_TOP`）；**手机操控中**点击蓝球则展开暂停/继续与停止两个图标按钮。
  - 无障碍服务未开启时，桌宠自动尝试使用系统悬浮窗权限（`TYPE_APPLICATION_OVERLAY`）并在需要时一键跳转授权页。
- **上下文窗口选择器去原生弹窗化**：去掉 WebView `<select>` 弹出的系统深色单选列表，改为复用 `mm-seg` / `mm-seg-btn` 的分段按钮组（与 `MobiInfer / Tarkh` 分段栏完全同款 KimiCode 风格，一键点选，选项规则仍严格为普通 3 档 `1M/512k/256k`、本地 4 档 `128k/64k/32k/16k`）。
- **原生引擎设置页重做（KimiCode 浅色风格）**：`NativeSettingsScreen` 改为月之亮面配色（背景 `#F7F8FA`、白卡片 `#EBEDF0` 细边框、Kimi 蓝 `#1A88FF` 主题与按钮，彻底去掉默认 Material 紫色），顶部返回与运行状态胶囊、版本与作者 QQ 一键复制、可折叠技术详情、蓝色 Switch 桌宠开关、权限项整洁行、蓝色实心重启引擎按钮。

## v1.9 更新说明

- **小蓝球外观与动画精修**（`PhoneControlOverlay.kt` 的 `MascotView` 全面重写为单一 vsync 物理帧循环）：
  - 眼睛去掉一切旋转倾角，始终为竖直圆角胶囊（宽 `0.235r`、高 `0.48r`）；按官方参考图做 3D 视线位移 + 眼距透视压缩：向上看眼中心到 `-0.40r`、向下看到 `+0.14r`、横向中点移动 `±0.28r`，横向看时双眼间距自然收窄。
  - 眼神平滑跟随改为临界阻尼弹簧（刚度 215、阻尼 23，半隐式欧拉每帧积分），外部点击/触摸不再重启 `ValueAnimator`，动作丝滑不木讷；眼球移动后身体重心柔和跟随（二次动作）。
  - 彩色光圈去高斯模糊，改为内、外两条独立谐波曲线构成的低饱和 pastel 环带（`SweepGradient` 低彩度配色 + alpha ~86），内外边界均带细描边（外边界为参考图同款暖灰细线），内外边界与色带以不同速度持续流动变形，边界清晰不糊。
  - 蓝色果冻球体持续做小幅非圆形轮廓形变与体积守恒挤压拉伸；闲置呼吸摆动幅度缩小 40%（`±3.4dp` → `±2.04dp`，周期仍 3.4s）；蓝球半径缩小 25%（视图系数 `0.315` → `0.23625`）；彻底移除右上角状态圆点（暂停状态用半闭眼下垂视线表达）。
  - 每 2.5~5.4s 随机自然眨眼（14% 概率双眨眼）；点击动作改为参考官方 Kimi 首页小蓝球的纯动作轻反馈（无波纹、无粒子、无弯月笑眼、无跳跃上翻）：单击仅做约 0.2s 自然眨眼 + 约 6% 轻微压扁果冻回弹；1.8s 内连续点击满 3 次（或生气状态下继续点）进入生气状态——眼神平滑变形为平睑微内斜、下半圆角的半眯眼，伴随轻微压扁与细微横向小抖，停止点击约 2.8s 后自动恢复圆胶囊眼。非手机操控态点按仍立即跳回 KimiCoder。

## v2.0 更新说明

- **光圈与蓝球零白缝贴合**：彩色 pastel 光环的内边界收入蓝球本体下方（固定 `0.55r`，被不透明蓝色球体完全覆盖），色环直接从蓝球外边缘向外延伸，任何摆动、形变、点击挤压拉伸帧都彻底消除蓝球与光环之间的白色空隙；光环外圈半径、低饱和配色、外边界细描边与持续流动形变保持不变。
- **「手机与引擎设置」并入官方设置弹窗（移除独立原生设置页）**：在 `SettingsDialog.vue` 标签栏新增 **「手机」/「手机与引擎」页签**（`id: phone`，仅原生桥存在时显示），内嵌新组件 `components/settings/PhoneEngineSettings.vue`（复用官方 `settings-common.css` 卡片与行样式，适配月之亮面/暗色 CSS 变量）：包含所有文件读写、屏幕操作与截屏无障碍、相册图片/视频读取、悬浮窗显示权限状态与管理按钮，启用桌宠开关（与通用→外观实时同步），引擎运行状态与端口、软件版本（读取桥 `getPhoneEngineStatus` 真实 `BuildConfig.VERSION_NAME`）、作者 QQ 一键复制、开源说明、可展开技术详情（服务地址/工作目录/配置目录）以及重启本地引擎按钮。侧边栏原滑块按钮、`MobileSettingsSheet.vue`「手机与引擎设置」（底部弹层内子页内嵌同一组件）及 `KimiAndroid.openNativeSettings()`/`openPhoneSettings()` 均改为进入内嵌设置，不再打开独立原生页；`MainActivity.kt` 已删除 `NativeSettingsScreen` 与 `showNativeSettings` 分支。顺带修复 `getAppInfo()` 缺少 `versionName` 导致「关于 → 版本号」一直回退显示 1.0 的问题。
- **桌宠拖拽果冻形变动画**：抓取跨过滑动阈值时轻微捏压（`dragStretch = -0.12`），拖动中根据手指实时速度沿运动方向做线性形变矩阵拉伸（体积守恒横向/纵向补偿），眼球沿拖拽方向注视且始终 0° 竖直（通过形变矩阵列范数缩放胶囊宽高而不旋转画布），身体中心带欠阻尼弹簧滞后跟随，松手后沿最后方向做欠阻尼弹性回弹晃动（刚度 265、阻尼 12.5），全程画布留白充足不裁切光环。
- **手机操控大幅提速（针对多轮往返与超大上下文根因优化）**：
  - **手势真实完成后再返回**：`tapAt / swipeFromTo / longPressAt` 改为 `GestureResultCallback` + `CountDownLatch` 等待 `onCompleted`（带超时保护），加 `gestureLock` 防止并发手势互相取消，动作后仅加 80~150ms 轻稳定等待，杜绝“手势未落屏就截屏误判未点中→盲目重试”浪费模型轮次。
  - **动作结果自带精简操作后观察**：点击、文字点击、长按、滑动、输入、按键、等待、启动 App 默认附带操作后可见控件精简列表（`observe=false` 可关），一次模型调用完成「执行+观察」；`android_launch_app` 自动等待 650ms 启动并直接返回新界面控件，省去单独 wait+ui_tree 两轮。
  - **新增 `android_batch` 批量执行工具**：一次 MCP 调用顺序执行最多 24 步动作（tap / tap_text / long_press / swipe / input_text / key / wait / launch_app），每步前检查悬浮球暂停/停止状态（用户暂停立即挂起批量），支持 `stop_on_error`（默认 true 防错界面盲操作），结束后只返回一次精简控件汇总（可选 `screenshot=true` 附图），把连续表单/搜索/连点的多轮中间推理压缩为 1 轮。
  - **截图降采样与去二次解码**：`takeScreenshotJpegBase64` 默认缩至宽 540（1080 宽屏为精确 2× 整数比例，坐标只需 ×2 还原），JPEG quality 70，体积与视觉 token 减少约 4 倍；去掉原先对 base64 再 decode + decodeByteArray 量宽高的重复编解码。
  - **控件树精简与遍历提速**：只遍历 `isVisibleToUser` 且与屏幕矩形相交的子树（跳过大面积屏幕外 RecyclerView 子项的 Binder `getChild` IPC），不再每次遍历全部窗口，限制访问节点上限与深度；输出由冗长 JSON（180 项）改为紧凑单行格式 `序号|文字|x,y|标记`（默认 50~90 条，标签去换行/分隔符并截断），单次树文本 token 减少约 70%~85%；`android_ui_tree` 支持 `query` 关键词过滤快速定位；`tapText` 把原先整树两遍扫描（找匹配+收集参考标签）合并为单遍可见扫描。
  - **修复节点泄漏**：`findFirstEditable` 与输入类方法补全所有获取的 `AccessibilityNodeInfo`（含 root、未选中 child、fallback focused）的 `recycle()`，避免长时间手机任务累积无障碍节点对象拖慢服务。MCP `initialize` 返回 `instructions` 高效操作守则，`buildToolList` 各工具描述同步引导少做无谓确认轮。
- **主页「月之暗面」代码像素彩蛋**：新组件 `components/chat/MoonCodeEasterEgg.vue` 挂载于 `ConversationPane.vue`。仅在主页（`turns` 为空、`.empty-logo` 与 `.empty-composer` 可见、无弹窗/菜单/抽屉遮挡）且用户在 `.chat-main` 内点击非交互空白处（按下到抬起位移 < 12px，滚动/拖拽不触发）时绽放：
  - 外观按参考图球体明暗模型：受光面由蓝色代码字符（`K/M/≡/E/=/＃/Ξ/X`）与方点组成，右外缘一圈蓝色像素点，明暗交界线呈弧形渐变，背光面为暗蓝细点；浅色主题用参考图实测蓝 `#0C92ED`，暗色主题自动切 `#38B6FF`（按 `.chat-main` 计算背景亮度判定）。字形预渲染为离屏 sprite，用 `drawImage` + `globalAlpha` 绘制，帧开销极低。
  - 动画：约 0.2s 波纹式像素绽放 → 持续显示至 2.0s（明暗波扫过交界线、少量字符低频闪烁变换、轻微浮动呼吸）→ 2.0~2.7s 像素错相溶解渐隐；`pointer-events: none`，`z-index: 4500` 低于对话框层。
  - **绝不遮挡标题/输入框**：实时采集 `.empty-logo`、`.empty-hint`、`.empty-composer`（外加余量 20px 左右）以及 `.ws-pill-row`、`.ws-mascot` 的屏幕矩形，候选圆心按离点击点距离排序做精确圆-矩形相交检测，只放在零重叠位置；若大半径放不下自动尝试较小半径，绝不压标题或输入框。最多同屏 3 个实例。
- **会话顶栏对齐与右图标位置**：`drawer-mode` 下左上抽屉按钮 `.drawer-menu-btn` 的 `top` 改为按 `--panel-head-h` 计算的居中值（48px 顶栏对应 `top:7px`，中心 24px 与标题严格同高），`.ch-ses` 改为 `display:block; line-height:1.2` 使文字垂直居中与省略号生效；`drawer-mode` 顶栏 `padding-right` 改为 `14px !important`（覆盖原 45px 右浮动按钮预留位），右上角滑块状会话信息图标向右移动约 31 CSS px。
- **点击动作柔化与粒子精简**：点击蓝球跳跃峰值由约 `-0.82r` 降至约 `-0.45r`（约 25px），蓄力压扁、空中拉伸与落地回弹幅度降低约 40%，惊喜大眼倍率收敛；彩色粒子由 6 颗减为 3 颗并缩小粒径、降低透明度与飞行半径，扩散波纹线宽与 alpha 同步调淡。

## v2.1 更新说明

- **「月之暗面」代码像素彩蛋改为固定位置与固定大小、放大并置于背景层**：圆心固定为 `(50% 屏宽, 47% 屏高)`（对应用户标注绿框区域中心），半径固定为 `min(43% 屏宽, 22.5% 屏高)`（412×842 CSS 视口下半径约 177 CSS px、直径约 354 CSS px，约为旧版 184px 直径的 1.9 倍，完整落在绿框范围内）。无论点击主页哪一处空白都在该固定位置重播同一颗月亮（单实例，不随点击点漂移、不叠加多个）。
- **真正的背景层叠放（不遮标题与输入框）**：画布 Teleport 到 `.panes.chat-scroll` 内部并设 `z-index: 1`，同时仅在主页非会话态给 `.content-wrap` 设 `position: relative; z-index: 2; background: transparent`。绘制顺序变为「页面背景 → 月亮背景画布 → 前景标题文字与白色输入框卡片」，因此月亮可以作为大背景放在绿框中央而标题与输入框依然清晰可读、完全不被遮挡，点击也全部穿透到前景。画布仍用显式像素尺寸与每帧 `getBoundingClientRect` 变换对齐，兼容 WebView 113 的 `vh` 异常。
- **纹理与渐隐更均匀**：字符与点采用低差异序列（Weyl 序列）空间均匀排布替代随机聚团；同亮度带内字形尺寸与圆点尺寸基本一致、透明度由平滑明暗函数主导（消除随机浓淡斑块）；明暗波纹振幅收敛；淡出阶段改为整体均匀渐隐（2.0s 持续 + 0.7s 均匀渐隐）。字形矩阵加密到 `44×44` 网格并配合更大的球体保持清晰。

## v2.2 更新说明

- **彩蛋入场改为粒子逐个渐显（无缩放）**：每颗粒子使用独立的随机延迟（0~0.8s 均匀散布）与 `0.18~0.32s` 平滑 `smoothstep` alpha 渐显；粒子尺寸与球体半径、圆心位置在动画全程完全固定，不再有任何缩放入场或呼吸缩放。
- **纯圆点阵（去字符乱码）**：移除全部字母/符号字形和方块，只保留抗锯齿圆点精灵，以圆点直径与透明度构成月球半色调点阵。
- **明暗颜色与过渡均匀化**：去掉旧版 `lit < 0.34` 硬阈值分界，改为宽过渡区间的连续明暗函数 `v = 0.2 + 0.8 * smoothstep(-0.18, 0.66, diff)` 同步连续驱动点径（`0.34~0.76 step`）与透明度（`0.52~0.92`），明暗两侧平滑连续渐变、不再分成浓淡两块。
- **尺寸再放大 15%**：固定半径在原 `min(43% 屏宽, 22.5% 屏高)` 基础上乘 `1.15`（圆心仍固定在 `50% 屏宽, 47% 屏高`），网格加密为 `48×48` 纯点阵。
- **播放期间防重复触发**：只要上一颗月亮仍在播放（含 2.0~2.7s 渐隐阶段，`moonRef.current != null`），任何空白点击均直接忽略、不重置 `born` 计时不重播；完全消散后再点击空白才正常触发新一轮。

## v2.3 更新说明

- **动画总时长延长到精确 3.6 秒**：时间线为圆点粒子错峰透明度渐显入场（随机延迟 `0~0.85s` + `0.25~0.45s` 渐显，约 1.3s 内全部入场，粒子尺寸在入场阶段不做任何放大，仅由当前湍流场决定）→ 主体湍流阶段 → 从 `2.65s` 进入随机消散渐隐，最后一颗粒子在 `3.6s` 准时归零消失（`TOTAL_SECONDS = 3.6`）。
- **大小湍流置换（改变点径从而改变浓淡区域，粒子位置不动）**：圆点严格固定在规则网格坐标（`px = cx + nx*r, py = cy + ny*r`，零位置漂移），多组不同空间/时间频率谐波叠加成标量湍流场 `tn`，与球面基础明暗按权重 `wT` 融合成密度 `m`，连续调制圆点直径（`0.24~0.88` 倍格距，大点区域浓、小点区域疏，且浓淡斑块随湍流场随时间流动变化）；`wT` 从 0 平滑渐入至主体约 0.56，消散阶段进一步增至约 0.72。透明度仅随密度做窄幅平滑变化（`0.62~0.96`），浓淡变化主要由点径驱动。
- **最外圈粒子变淡**：外圈半径 `0.74r~0.99r` 带内乘平滑透明度衰减（`edgeAlpha = 1 - 0.62 * smoothstep(0.74, 0.99, rn)`），最外缘透明度降至约 38%，外圈一圈粒子明显更淡、边缘柔和过渡。
- **结尾粒子随机逐个渐隐**：每颗粒子独立随机渐隐起点（`2.65s + [0, 0.55]s`）与随机渐隐时长（`0.25~0.4s`），先有的消失有的仍亮，逐个随机消散至 3.6s。
- **保持既有约束**：固定圆心与放大 15% 的尺寸、纯圆点无字符、平滑低反差过渡、背景层不遮标题与输入框、播放全程（3.6s）内点击忽略不重播，结束后可重新触发。

## v3.2 更新说明 · versionCode 54

- **版本号升级**：`versionName = "3.2"`，`versionCode = 54`；交付物为 `KimiCoder-3.2.apk`、`KimiCoder-3.2-source.zip` 与 `慕夏风格风景动画-全屏无标题版.svg`（3.1 旧交付文件保留不动）。
- **新增「自定义厂家 / API」自由接入（不局限于内置厂商）**：蓝色立方体「模型」弹窗（`MobileModelsView.vue`）顶部新增置顶卡片 **「自定义厂家 / API」**，支持：
  - 任意厂家/服务名称（如 OpenRouter、硅基流动、302.AI、自建网关或任意第三方 API 服务）与自定义供应商 ID（自动根据英文名称生成可用 slug，也可手改；ID 校验不含空格与 `/`，避免模型别名 `<id>/<model>` 解析歧义；同名已有供应商走 `updateProvider` 覆盖更新，新建自动生成不与现有冲突的后缀 ID）。
  - **三种接口协议可选**：`OpenAI 兼容`（`type: openai`，模型 `protocol: openai`）、`Anthropic`（`type: anthropic`，模型 `protocol: anthropic`）、`Kimi 原生`（`type: kimi`）。
  - **完全自由的 Base URL 与 API Key**：支持 `http://` 与 `https://` 任意地址；Key 支持显示/隐藏切换，另提供「免鉴权」勾选（本地/内网免 Key 服务可留空 Key，内部自动使用占位 Key）。
  - **上下文窗口选择、在线拉取模型与手动模型 ID**：内置 `mp.fetchProviderModels` 拉取 + 原生桥 `fetchModelsNative` 回退双通道（原生桥同时发送 `Authorization: Bearer` 与 `x-api-key` 头，兼容 OpenAI 与 Anthropic `/v1/models`）；拉取失败可直接在下方输入任意模型 ID（含接入点 `ep-...`）点「添加」，并可自由勾选「思考能力 / 图片理解 / 视频理解」写入模型 `capabilities`。
  - 保存后自动写入官方 `config.toml`、刷新 providers/models/config 状态并切换当前默认模型为首个勾选模型，同时兼容 onboarding 完成标记；弹窗底部「已添加」区对每张供应商卡新增与「删除」等高对齐的**「编辑」**按钮——可把任意已保存供应商（含预设与自定义）的名称、协议、Base URL、API Key（从 `getProvider` 读取）与已配置模型能力完整载入自定义表单修改后保存（编辑时 ID 锁定，附「新建空白」一键切回新建模式）。
  - 设置 → 模型供应商 → 添加供应商内官方原有的「手动添加 / 从 models.dev 添加 / api.json 源」入口同样保留可用。
- **彩蛋阵容定稿（6 套）与全屏 9 秒新风景**：
  - 已彻底删除富士山、海边落日、火山喷发三套主题（代码与入口移除）；银河星空保留但去掉弯月上的孔雀羽毛扇。
  - 概率：点阵月亮 **51%**，其余 5 套（星盘、极光、水母、银河、新风景）**各 9.8%**（合计 100%）；时长 `[5, 8.2, 7.4, 8, 8.4, 9]` 秒。
  - 对用户提供的 `慕夏风格风景动画.svg` 进行了正式修改：删除全部 `<text>` 文字与底部铭牌装饰、去除卡片外框与深色底、`viewBox` 改为 `0 0 1000 2040` 等比铺满全屏（日环圆心对准 `KIMI〈Coder〉` 字标高度、底部河流花丛画到屏幕底边、顶部同渐变天幕无缝延伸）；并将修改后的 SVG 按精确 SMIL 时间轴烘焙为 **9.00s**（`270` 帧 @ 30fps）全屏视频流，通过 `<video object-fit: cover>` 铺满 `100vw × 100vh` 全屏播放（全程缩放 `>=1` 不露边、三主题柔雾保字标对比、GPU 合成层动画）。
- **键盘避让双源加固（根治间歇性不避让）**：实测发现部分场景下 `AccessibilityWindowInfo.getBoundsInScreen` 对 IME 窗口返回全高父容器（高 `2272px`）而非真实键盘区（高 `883px`），导致固定高度上限过滤后拿不到键盘高度。现改为：`MainActivity` 在前台时通过非交互探针视图的 `WindowInsets` 回调直接读取 WMS 实时推送的 `isVisible(ime)` 与 `getInsets(ime).bottom` 精确值（主线程纯内存读写，零 `service.windows` IPC）；`MainActivity` 不在前台时回退后台 `pet-kb-sampler` 采样器缓存，兼顾其他 App 输入场景。

- **桌宠大小三档设置（设置 → 外观组「启用桌宠」正下方「桌宠大小」）**：提供 **大 / 标准 / 小** 三档，默认 **标准**（`pet_size_level` 存于 `kimi_pet_prefs` SharedPreferences，默认 `"standard"`）。「大」按标准整体半径（含本体与外圈光圈）的 **140%**（`scale = 1.4`）等比放大，「小」按 **70%**（`scale = 0.7`）等比缩小。原生 `mascot`、`mascotContainer` 与触摸热区 `headerTouch` 尺寸同步缩放，`geometryOffsets` 改为按真实动态高度计算偏移；切换档位时通过真实 `mascotView.getLocationOnScreen` 球心位置前后差值补偿窗口坐标，保证球在屏幕上的中心位置基本不动（实测 <2px）。新增桥接口 `KimiAndroid.getPetSizeLevel()` / `setPetSizeLevel(level)`，桌面设置实时调用并持久化，关闭再开启桌宠仍保持所选档位。
- **删除小精灵状态文字气泡与左上角黄色点**：
  - 状态文字气泡（`bubbleView`）在创建时即为 `View.GONE`，`refreshBubbleOnMain` 改为始终清零气泡状态并保持 `View.GONE`（零布局高度），任何触发路径（思考中、报错、完成、审批、卡住提醒等）都不会再显示文字泡；设置里同步移除「极简状态小气泡」开关行与 `pet_status_bubble` 状态键。
  - 左上角审批琥珀黄点（原 `dotAmberPaint` 绘制块与字段）彻底删除；右上角手机操控蓝点（`dotBluePaint`）保留，提醒表情/跳动动作本身仍保留。
- **修复屏幕操作时展开/收起小精灵选项面板位置瞬移**：原 `withBallPosPreservedOnMain` 用公式估算旧球心且在布局前按旧 `root.width/height` 做 `coerceIn` 边界钳制，加上未取消正在飞行的 `posAnimator`，导致面板开合后球体被写回偏移坐标。现改为：进入即取消 `posAnimator`（触摸 `ACTION_DOWN` 同步取消），以 `mascotView.getLocationOnScreen` 读取真实屏幕球心，面板显隐与顺序调整完成后同步 `measure+layout` 再读真实球心差值精确反补 `lp.x/lp.y`（不做 `coerceIn` 钳制），最后一次 `updateViewLayout` 生效。实测左右两种朝向 6 回合 12 次真实手指点按位移均为 `0.00px`。
- **慕夏全屏风景动画（kind 5）入场/出场丝滑再精修**：改为五次平滑曲线 `sstep5`（`6u^5-15u^4+10u^3`，C2 连续）；采用「主时钟 + 起播锚点时钟」双时钟与每次全新 `<video>` 实例（旧实例 `pause`、移除 `src` 后 `load()` 释放解码器），新视频从 0 原生起播省去跨关键帧回 seek 耗时，视频源用本地 HTTP 静态 URL 直链（不用 Blob URL，避免 WebView Blob 管道喂流不足导致软解降速）；主场景时钟点击当帧即起让薄雾与光环涟漪立即扩散，视频 `opacity`/`scale` 曲线按 `play()` resolve 时刻锚定的 `performance.now()` 起播时钟计算（未起播透明度为 0）；入场采用「主题薄雾铺底 + 拜占庭日轮两道错峰金色光环涟漪扩散 + 画面从 1.09 缓落至 1.0」，驻留期光环涟漪归零只留轻微镜头推进，出场采用「光环涟漪外扩溶解 + 画面轻微拉远至 ~1.052 + 视频与背景洗色层共用 `T-2.6s ~ T-0.02s` 同步溶解曲线到精确 0」，全程 `scale >= 1` 铺满全屏不露边，时长保持精确 `9.0s`。

### v3.2 最终包实测结果（emulator-5554 · Android 14 / API 34 · `versionCode 54` / `versionName 3.2` · 安装包 sha256 `20e18b5d3bcbf7d7bd0195e44bb438118203b3f0577672cfeb2c6deda095a827`）

以下 8 组测试全部在**上述同一个最终 3.2 安装包 sha**（APK 从构建安装后未再重打或更换，设备首尾 sha 校验一致，结果 JSON 均通过本轮起始时间戳 `1798121046` 新鲜度校验）实测生成：

- **桌宠大小三档（真实设置 UI 按钮点按实测）**：
  - 设置 →「通用 / General」外观组内「启用桌宠」正下方新增「桌宠大小」行，按钮顺序为 **大 / 标准 / 小**，默认 `standard`（`getPetSizeLevel()` 实测初值 `standard`），点击右侧分段按钮即时生效并持久写入 SharedPreferences。
  - 实测本体半径 `bodyR`：标准 `60.716px` → 大 `85.05px`（大/标准实测比值 **`1.4008`**，理论 1.40）→ 小 `42.525px`（小/标准比值 **`0.7004`**，理论 0.70），本体与彩色外圈同步等比缩放。
  - 调大小过程中球心位置最大偏移 **`1.41px`**（≤4.5px 阈值内）；「大」档位下关闭桌宠再重新开启后，档位仍保持为 `large`（持久化生效）。三按钮高度实测均为 26px 且顶边对齐，分段组右边缘与相邻开关右边缘相差 ≤2px。测后已恢复 `standard`。
- **删除状态文字气泡与左上角黄色点**：
  - 在审批/卡住提醒状态确实激活（`alertType=3`，非空转测试）时实测：小精灵上方气泡区域像素变化率 **`0.0%`**（无任何状态文字泡弹出），球体周边琥珀黄色像素 **0** 个，`bubbleFlag=0`（气泡视图固定 `View.GONE` 零占位）。右上角手机操控蓝点（`dotBluePaint`）保留。
  - 设置中「极简状态小气泡」开关行及其状态键已彻底移除；「审批 / 卡住提醒」副标题文案同步改为跳动/表情提醒，不再提及气泡。
- **屏幕操作面板展开/收起零瞬移**：
  - 通过 MCP 触发真实手机操控态（`phoneActiveUntil` 窗口），在屏幕右侧（面板在左）与左侧（面板在右）两种区域共进行 **6 个展开→收起回合、12 次真实手指 `input tap`**，每次面板都真实展开（`toggle!=-1`）并真实收起（`toggle=-1`）；展开最大位移 **`0.0px`**、收起最大位移 **`0.0px`**（阈值 ≤4px）。
  - 修复手段：`withBallPosPreservedOnMain` 进入即取消 `posAnimator` 位移插值器，以 `mascotView.getLocationOnScreen` 记录真实屏幕球心，执行显隐与重排子视图后用同步 `measure+layout` 再读真实球心差值反补 `lp.x/lp.y` 并一次性 `updateViewLayout`，移除原先基于旧 `root.width/height` 的 `coerceIn` 钳制，触摸 `ACTION_DOWN` 亦取消背景位移动画。
- **新风景（慕夏动画）入场/出场丝滑精修**：
  - 曲线全部改为五次平滑曲线 `sstep5`（五次 smootherstep，`6u^5-15u^4+10u^3`，起止点一阶、二阶导数均为 0，无加减速突变），背景洗色层与视频**共用同一出场窗口（`T-2.6s` 到 `T-0.02s`）**同步溶解，消除原先双包络相位错开的亮度叠加波动；出场总淡出时长拉长至 2.6s、入场拉长至 ~2.05s。
  - **双时钟即时反馈 + 起播时钟同步（全新 `<video>` 实例）**：主场景时钟在点击当帧即起（`<16ms` 响应），薄雾与光环涟漪立刻扩散；kind 5 每次播放创建**全新的 `<video>` 元素**（旧元素先 `pause`、移除 `src` 并 `load()` 释放解码器），新视频天然从媒体 `0s` 起播，省去跨关键帧 `seek(0)` 的解码耗时（实测模拟器软解回 seek 曾达 2.5s）与上一轮 `currentTime` 缓存污染；视频源直接喂本地 HTTP 静态资源 URL 而非 `Blob URL`（A/B/C 实测 Blob Mojo 管道在 ~7Mbps 码率下令软解喂流不足降至 `0.506x` 倍速，HTTP 直链同负载达 `0.97~1.0x`，seek 仅 `3~47ms`）。视频透明度与缩放曲线按 `video.play()` Promise 真正 resolve 那一刻锚定的单调 `performance.now()` 起播时钟计算——`play()` 未 resolve 前透明度严格为 0，起播后从 0 以五次平滑曲线淡入。实测点击后前 600ms 内即时视觉反馈峰值 **`0.122`**（光环/薄雾已可见），视频于 `1984.7ms` 开始流动（此刻视频透明度仅 `0`），至 `2903.2ms` 平滑淡入到 50% 不透明度，5s 观察窗内视频内部时钟正常推进到 `2.928s`。
  - **入场/出场非模板编排**：入场先主题色薄雾柔和铺开，再由拜占庭日轮位置扩散出**两道错峰金色光环涟漪**（`transform: scale` + 透明度钟形包络，纯 GPU 合成层属性），带动全屏风景从 `scale 1.09` 缓慢落定到 `1.0`；驻留期光环涟漪完全归零（实测驻留时两道环透明度 `[0, 0]`，画面干净），视频以极轻微 Ken Burns 推进保持生机；出场先金色涟漪向外扩散溶入，随后画面同步轻微拉远（`scale` 最高至 ~`1.052`）并在 `T-0.02s` 前精确归零透明度（杜绝 `stopScene` 瞬间闪断）。
  - 曲线量化断言全过：入场每 0.1s 最大透明度步长 **`0.1132`**、出场每 0.1s 最大透明度步长 **`0.0725`**，全程严格单调，所有采样缩放系数均 `>= 1`（**全程铺满全屏不露边**），出场终点视频与背景洗色层不透明度均为 `0`；时长仍精确 **`9.0s`**。
- **自定义厂家 API 真实链路 E2E（`CUSTOM_PROVIDER_E2E_OK`，在 3.2 最终包复跑通过）**：
  - **OpenAI 兼容**：名称输入自动生成合规 ID `e2e-custom-openai`；自定义 Base URL `http://127.0.0.1:18799/v1` + 自定义 Key 在线拉到 `cx-alpha-1/cx-beta-2/cx-gamma-3` 并勾选，手动输入 `cx-manual-extra` 也成功添加；保存后服务端供应商确认写入（`openai`，地址含 `18799`），草稿模型胶囊同步切到 `cx-manual-extra`。真实发消息回复出 `CUSTOM_OPENAI_OK`，Mock 服务端收到 `1` 次 `/chat/completions` 调用（`model=cx-manual-extra`、Key 鉴权通过）。
  - **编辑与新建空白**：点「编辑」完整回填名称/地址/Key 并锁定 ID（`idDisabled=True`），点「新建空白」ID 解锁并清空名称。
  - **Anthropic**：切换协议保存 `e2e-claude-gw`（`type=anthropic`），真实请求自定义地址的 **`/v1/messages`**（`model=claude-custom-model-1`、`authOk=true`）并回复 `CUSTOM_CLAUDE_OK`。手动/拉取模型 `displayName` 与 `model` 相同时 chip 只显示一行去重文本。
- **彩蛋概率与 6 套阵容**：5 万次抽样月亮 `51.630%`（理论 51%），其余 5 套分别为 `9.674% / 9.592% / 9.676% / 9.806% / 9.622%`（理论各 9.8%）；时长 `[5, 8.2, 7.4, 8, 8.4, 9]` 秒；源码断言确认落日、火山、富士与银河孔雀羽不存在。
- **全屏 9 秒与三主题/手机尺寸适配**：`<video>` 矩形铺满 `449.0799865722656×917.780029296875`（`object-fit: cover`），实时推进倍速 `0.958`；三主题 × kind 1~5 全部 `0 NaN`、背景单调渐隐最大单步降幅 `0.0590`、`T-0.01s` 为 `0`；kind 5 自然播完 SVG 子节点 `0`、视频 `display=none` 且暂停。4 档手机尺寸（`compact_360x740`（vw=360,vh=734）、`pixel_class_393x852`（vw=393,vh=782）、`default_412x842`（vw=412,vh=842）、`tall_412x915`（vw=432,vh=885））`<video>` 均铺满全屏。
- **无障碍安全专项 A~E（3.2 最终包复跑全 PASS）**：
  - InputFilter `['[MotionEventInjector]']`、`touchExplorationEnabled=false`；开启后立刻滑屏 `[7.68, 7.68, 7.58, 7.61]%`；纯触控风暴 `20` 次最低变化 `7.62%`，拟人点按 `3/3`、BACK `3/3`，Kimi 输入 ANR `0`（原始跳帧 `0`、解绑 `0`、悬浮窗重建 `0`）。
  - 外部 `uiautomator` 强占途中滑屏 `[7.67, 7.67, 7.89, 7.6]%`、输入 ANR `0`（原始跳帧 `0`）；SystemUI 齿轮点按 `0.51s` 拉起设置；批处理中途关无障碍立即停止，OFF tap `25ms` 拒绝；5 次快开关后滑屏 `7.37%` 正常。
- **键盘避让（双源，`KB_AVOID_TEST_OK`）**：球心 Y `1746` 弹键盘后避让至 `1303`（日志 `2.712s`），BACK 后 `2.006s` 归位到 `[918, 1746]`，主线程跳帧 `0`。
- **交付卡不跨轮冒出（E2E PASS）**：T1 旧 PNG 卡片 `1` 张（游离 `0`）；T2 旧卡 `1`、新卡 `1`；T3 本轮自动卡 `0` 个、`newCardStillInPrevTurn=True`、`cardBottomBeforeLastUserBubble=True`；收起复活 `0`；纯文本正向 `1` 张。

## v3.1 更新说明 · versionCode 53

- **版本号与交付物**：`versionName = "3.1"`，`versionCode = 53`；交付物为 `KimiCoder-3.1.apk`、`KimiCoder-3.1-source.zip` 以及单独导出的修改版全屏 SVG `慕夏风格风景动画-全屏无标题版.svg`。
- **严重安全修复：彻底根治开启无障碍后与用户抢触摸、屏幕无法点按的问题**
  - **根因一（无障碍输入管线截留用户手指触摸）**：旧版为让桌宠感知全局手指位置，配置了 `canRequestTouchExplorationMode="true"`，并在服务连接时调用 `setMotionEventSources(SOURCE_TOUCHSCREEN)`、`setServiceInfo` 附加 `FLAG_SEND_MOTION_EVENTS` 以及注册 `TouchInteractionController` 回调。按 AOSP 14 源码：`setMotionEventSources` 令无障碍服务声明 `mGenericMotionEventSources != 0`，从而在全局输入链安装 `AccessibilityInputFilter` 的泛运动事件拦截特性；当 `mAms.sendMotionEventToListeningServices` 返回 true（有服务在监听触摸事件）时，`AccessibilityInputFilter` 不再调用 `super.onMotionEvent` 把事件放行给应用；而 `TouchInteractionController` 处于 `STATE_TOUCH_INTERACTING` 时必须显式 `requestDelegating()` 才交还触摸，旧回调从未调用。同时触摸探索模式允许启用时，手指触摸会先被截留在无障碍探索管线。结果是普通应用窗口甚至系统关机/电源菜单窗口都收不到用户的点按，形成「屏幕完全点不动」。
  - **根因二（主线程同步 `service.windows` 触发 5 秒卡死自激循环）**：旧版每 800ms 在主线程遍历 `service.windows` 做键盘避让，`onAccessibilityEvent` 收到窗口变化事件后 160ms 又在主线程执行一次（再读 `service.windows`）；悬浮窗自身变动又触发窗口状态事件，形成正反馈。AOSP `AbstractAccessibilityServiceConnection.getWindows()` 在 `mWindows == null` 时会执行 `mLock.wait(...)`，单次上限 `WAIT_WINDOWS_TIMEOUT_MILLIS = 5000ms`。修复前实机 logcat 实证主线程 `Skipped 299~304 frames` 每隔精确 5.00 秒出现一次并持续不断，同时系统频繁报 `wait for adding window timeout`、`PET_SERVICE_STOP` 与 `uiautomator` 空根节点错误。主线程反复阻塞在 Binder 等待上，应用无法正常消费输入事件（触发 InputDispatcher 超时与系统级卡顿），用户连紧急操作都极难完成。
  - **根因三（服务解绑/重绑时悬浮窗类型反复拆建，输入通道反复销毁）**：旧 `onUnbind` 先调 `onServiceStopped()` 再把 `instance` 置空，`onServiceStopped` 异步 `post` 的挂载逻辑看到 `instance == null`，把 `TYPE_ACCESSIBILITY_OVERLAY`（2032）拆掉重建成普通 `TYPE_APPLICATION_OVERLAY`（2038，并触发系统「正在其他应用上层显示」通知），随后 `onServiceConnected` 又拆 2038 重建 2032。日志出现大量 `Input channel object ... was disposed without first being removed with the input manager` 与 `WindowManager: Cannot find window which accessibility connection is added to`，悬浮窗输入通道反复销毁重建加剧触控与窗口状态混乱。
  - **根因四（桌宠悬浮窗 `FLAG_WATCH_OUTSIDE_TOUCH` 把窗外点击放大成全屏模态 ANR 弹窗）**：小精灵悬浮窗此前为实现「Kimi 在后台时看着用户手指点哪里」加了 `FLAG_WATCH_OUTSIDE_TOUCH` 且未设 `FLAG_NOT_TOUCHABLE`。这意味着用户在屏幕上**任何位置（包括其它 App 和系统设置）**的每次点按都会向悬浮窗输入通道额外派发一份 `ACTION_OUTSIDE` 并挂上 InputDispatcher 的 5 秒 ANR 计时。实机 ANR trace 与 InputDispatcher 日志实证：当主线程因 WebView 硬件渲染 `WebViewFunctor::drawGl` 在 GPU 同步中等待超过 5 秒（测试环境模拟器 `qemu_pipe` `eglCreateSyncKHR` 单次等待达 7.2 秒），小精灵悬浮窗（如 `e61b63d`）被判 `is not responding`，系统在最顶层弹出模态的 **`Application Not Responding: com.kimi.code.android`（`type=2010 SYSTEM_ERROR`）系统错误对话框**——它盖住全屏，挡住用户对背后所有应用甚至系统面板的触摸，呈现「我明明点的是别的软件，却弹 KimiCoder 无响应、整台手机点不动」的现象。叠加根因二的主线程 5 秒 `service.windows` 阻塞，真机上同样极易触发该跨应用 ANR 弹窗连锁。
  - **安全修复清单（已全部落地）**：
    1. **彻底删除一切触摸拦截与全局触摸监听管线**：代码中完全删除 `TouchInteractionController`、`getTouchInteractionController`、`setMotionEventSources`、`FLAG_SEND_MOTION_EVENTS`、`setupTouchObservation`、触摸观察回调注册与 `setServiceInfo` 动态改配；`onMotionEvent` 不重写。`accessibility_service_config.xml` 明确 `canRequestTouchExplorationMode="false"`，不含 `flagRequestTouchExplorationMode` / `flagRequestFilterKeyEvents` / `flagSendMotionEvents` 等任何触摸/按键拦截标志；`accessibilityEventTypes` 仅为 `typeWindowStateChanged|typeViewClicked`（后者仅用于被动眼神跟随与闲置计时，不截留事件），`accessibilityFlags` 仅为 `flagDefault|flagRetrieveInteractiveWindows|flagReportViewIds`，`notificationTimeout="150"`。无障碍服务在结构上不再具备截留用户手指触摸或按键的能力，也绝不进入触摸探索模式。开启后系统 `A11yInputFilter` 特性链只剩主动手势注入所需的 `[MotionEventInjector]`，`touchExplorationEnabled=false`。
    2. **主线程零 `service.windows` IPC 且键盘避让精确归位**：主线程完全不再读取窗口列表。键盘避让由独立后台线程 `pet-kb-sampler`（`THREAD_PRIORITY_BACKGROUND`）1.2s 周期异步采样 + 窗口状态变化即时补采样（`startKbWorkerOnMain` 每次先 `removeCallbacks` 再重新投递，杜绝重启后周期任务丢失）；**防重入 `kbJobInFlight` 为投递前原子占位**，保证任意时刻最多 1 个在途/排队的后台采样任务。后台采样只针对 `TYPE_INPUT_METHOD` 窗口做两步核验：① `w.root` 非空且 `rootNode.isVisibleToUser == true`（核验完立即 `recycle`）——排除 `service.windows` 客户端缓存中键盘关闭后仍残留、且坐标被偏移到下屏之外的失效缓存项；② 读取窗口自身 `w.getBoundsInScreen(r).height()` 得到精确键盘高度（实测 883px，过滤 `140dp ~ 65%物理屏高` 区间，排除全高 2272px 的 IME 父容器）。结果写入 `@Volatile cachedImeVisible` 与 `@Volatile cachedImeHeightPx`，仅可见性或高度变化时 `mainHandler.post` 一次 `petManagerTickOnMain`。主线程 `detectKeyboardTopY` 为纯内存算术：`物理屏高 - cachedImeHeightPx`，其中物理屏高取 `android.content.res.Resources.getSystem().displayMetrics.heightPixels`（2400，而非应用上下文的可用区高 2209），键盘顶沿精确为 `2400 - 883 = 1517`。同时给悬浮窗 `LayoutParams` 显式设置 `SOFT_INPUT_ADJUST_NOTHING` 防止系统推拉窗口位置。
    3. **UI 节点树读写全部移出主线程**：`inputText` / `clearText` / `pasteText` / `tapText` / `dumpUiTreeCompact` 五处节点遍历与文本写入由主线程改为调用方后台线程串行锁 `nodeIoLock` 执行，并带 `instance !== this` 守卫；`runGestureBlocking` 在锁内与手势前后均检查 `instance !== this`（服务解绑立即判失败取消），`pressGlobal` 执行前检查服务实例存活。
    4. **悬浮窗令牌固定与无障碍连接解耦（根治开关无障碍/外部抢占导致小精灵消失或拆建抖动）**：已授予 `SYSTEM_ALERT_WINDOW`（悬浮窗权限）时**固定使用 `TYPE_APPLICATION_OVERLAY`（2038）**，窗口 token 归应用自身所有、与无障碍服务连接完全解耦——开启/关闭无障碍、外部 `uiautomator` 抢占或自动重连都不会触发窗口拆建，小精灵也不会消失；仅在未授予悬浮窗权限时才用 `TYPE_ACCESSIBILITY_OVERLAY`（2032），并校验 `overlayBoundService` 实例身份与 `overlayServiceGen` 代次号，防止旧服务迟到的 `onDestroy`/`onServiceStopped` 误删新服务窗口。统一 `teardownOverlayViewOnMain()` 先 `stopAnims()` 停动画再移除视图并清空 `rootView/mascotView/lp/wm/overlayBoundService/panelView` 等全部引用，不留孤儿动画或悬空状态；健康检查包含 `addView` 后 1.5s 宽限期与之后的 `isAttachedToWindow && windowToken != null`；`addView` 失败采用指数退避（上限 60s）防死循环重试。实测连续 5 次与 10 次快速开关无障碍后小精灵窗口持续在位、用户滑屏始终生效。
    6. **彻底移除悬浮窗 `FLAG_WATCH_OUTSIDE_TOUCH`（根除窗外点击触发本进程 ANR 弹窗的机制）**：悬浮窗 flags 只保留 `FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCH_MODAL | FLAG_LAYOUT_IN_SCREEN | FLAG_LAYOUT_NO_LIMITS`，代码中不再设置 `FLAG_WATCH_OUTSIDE_TOUCH`，窗外触摸**完全不进入小精灵悬浮窗的输入通道**（直接穿透到下方目标应用/系统窗口），InputDispatcher 也不会再因窗外点击为悬浮窗挂 ANR 计时。原有「后台眼神跟随用户点击」改由**被动 `typeViewClicked` 无障碍事件**实现（普通 View 点击通知，与触摸探索无关、绝不拦截一根手指事件）：`onAccessibilityEvent` 在主线程只做本地内存浅拷贝 `AccessibilityEvent.obtain` 并投递给独立后台线程 `pet-passive-gaze`（投递前原子防重入、最多 1 个在途，后台读取 `source.boundsInScreen` 后 `recycle`），算得控件中心后给主线程仅发 `(cx, cy)` 眼神偏移更新；5 分钟闲置计时由小精灵自身交互及 `MainActivity.dispatchTouchEvent`（`ACTION_DOWN` 时纯内存写时间戳）维护。安全测试强制断言悬浮窗 flags 不含 `WATCH_OUTSIDE_TOUCH`、`watchOutsideTouch=false` 且全程无 ANR 对话框。
    5. **屏幕控制功能完整保留且异常安全**：MCP 单步 `tap / tap_text / long_press / swipe / input_text / key` 均检查 `KimiAccessibilityService.instance === service`；`executeBatch` 每一步前检查服务实例存活，用户一旦关闭无障碍立即输出「中止：无障碍服务已断开，批量操作已立即停止」并 `break` 终止后续步骤；`withObservation` 与 `android_screenshot` 只使用仍存活的实例。`accessibility_desc` 文案同步明确说明本服务不拦截手指触摸或按键、可随时在系统设置关闭。

- **彩蛋阵容与概率调整（最终版）**：共 6 套长彩蛋（kind `0~5`），点阵月亮 **51%**，其余 5 套均分剩余 49%（**各 9.8%**，`Math.random() < 0.51` 返回 `0`，否则 `1 + Math.floor(Math.random() * 5)`），时长均在 4~9s 且新风景动画精确 **9.0s**：

  | kind | 动画名称 | 时长 | 概率 |
  |---|---|---|---|
  | 0 | 点阵月亮（保留原风格） | 5.0s | 51% |
  | 1 | 星盘星轨（原 kind 2） | 8.2s | 9.8% |
  | 2 | 极光月轮（原 kind 3） | 7.4s | 9.8% |
  | 3 | 海底水母（原 kind 4） | 8.0s | 9.8% |
  | 4 | 银河星空（原 kind 6，**已去掉弯月上的孔雀羽毛扇与金扣**，保留金弯月、轨道星环与彗星尾） | 8.4s | 9.8% |
  | 5 | 慕夏金色幻想曲全屏风景（新加入 `慕夏风格风景动画.svg`） | **9.0s** | 9.8% |

  - **已彻底删除的主题**：**富士山（原富士春樱）**、**海边落日**、**火山喷发**——`muchaScenesA.ts` 移除 `buildSunsetMucha`、`muchaScenesB.ts` 移除 `buildVolcanoMucha` 与 `buildFujiSakuraMucha`，`LongEasterScenes.vue` 不导入、不注册，源码与安装包中均无这三套场景代码；银河弯月上的孔雀羽束（`peacockFeather` 调用与 `bouquetG` 组）也已从源码删除。
  - **长动画互斥与点击处小点阵叠加规则保持不变**（播放中点击空白不再重播长动画，但点击处小范围渐隐点阵照常叠加）。
- **新风景动画对原 `慕夏风格风景动画.svg` 的修改与全屏 9s 实现**：
  - **对原 SVG 的真实修改**（产物保存在源码 `assets/muchaGoldenReveFull.svg`，原稿备份于 `assets/muchaGoldenReve.original.svg`）：
    1. **彻底删除底部文字标题与装饰铭牌**：移除原 SVG 中全部 `<text>` 节点（`HOMMAGE À ALPHONSE MUCHA` / `LE RÊVE DORÉ` / `慕夏新艺术 · 金色幻想曲`）及底部椭圆铭牌、分隔花纹与角饰等标题区装饰路径，同时去除卡片式外框与边框装饰，使修改版 SVG 内 `<text>` 数为 **0**、不含任何标题字符串；连元数据 `<title>` 也已移除。
    2. **改为手机全屏竖幅构图（覆盖全屏而非居中卡片）**：`viewBox` 改为 `0 0 1000 2040`（宽高比 2.04:1，贴合手机屏宽高比），根 `<svg>` 去掉 `style="background:#1e150f"` 深褐底色并设 `preserveAspectRatio="xMidYMid slice"`；风景内容取自原 `windowClip` 内部完整场景（去掉拱窗 `clip-path` 限制使画面满幅出血，由根 `viewBox` 统一裁切到全屏）。内景按**统一等比缩放**（不拉伸变形）`s = (2040 - 730) / (1300 - 418) = 1.485261` 映射：原日环圆心 `(500, 418)` 精确映射到画布 `(500, 730)`（屏幕高度约 35.8% 处，恰为手机 `KIMI〈Coder〉` 字标中心），原风景底沿 `y=1300` 精确落到画布底边 `y=2040`（画面直接画到屏幕底边）；顶部超出原天际线部分在组内补一块同 `skyGrad`（`userSpaceOnUse` 同一渐变）天幕矩形无缝延伸。原 274 个 SMIL 动画全部保留在该修改版 SVG 中。
  - **播放端流畅度方案（解决原生 SMIL 掉帧）**：实测原文件 4228 个节点、274 个并发 SMIL 在 Chromium/WebView 中全部走主线程矢量重光栅，桌面硬件 GPU 实时播放仅约 18~20fps，模拟器 WebView 实测 rAF 降至约 7.8/s。为同时满足「满屏高清」「动作流畅」「9 秒时长」，播放端把**修改后的全屏 SVG 的精确 SMIL 时间轴**按帧离线渲染并编码为**精确 `9.00s`（`270` 帧 @ 30fps）**的 MP4（`800×1632`，H.264 `Main@L4.0`，`yuv420p`，`+faststart`），打包在 `assets/muchaGoldenReve.mp4`。运行时通过 `fetch` 读入本地 `127.0.0.1` 资源并转为 `Blob URL` 交给 `<video muted playsinline>` 播放：视频播放与解码不占主线程 SVG 光栅，`transform` / `opacity` 入场出场包络全部在 GPU 合成层完成。
  - **全屏 cover 与三主题适配**：`<video class="mucha-poster-video">` 放在与 `.mucha-svg-layer` 相同的 `<Teleport>` 中、同一 `z-index: 1` 层且 DOM 位于 SVG 之后（背景洗色层之上、`.content-wrap` 字标与输入框 `z-index: 2` 之下），`left:0; top:0; width:vw; height:vh; object-fit:cover; pointer-events:none`。入场 `scale` 从 `1.07` 缓出到 `1.0`、退场缓推至 `1.03`，**全程 `scale ≥ 1.0`**（超出屏幕的余量远大于最大位移量），任意时刻铺满全屏不露边。字标带上方叠加一层三主题适配的柔雾渐变（月之亮面暖奶油色薄雾、月之暗面/月之幻面深青靛雾）保证 `KIMI〈Coder〉` 始终高对比清晰，出场时海报与背景洗色层一起平滑溶回主题底色（洗色层 `T-0.01s` 不透明度精确为 `0`）。

- **修复「上一轮的交付卡片在下一轮又冒出来」问题**（`packages/app-components/src/chat/ChatPane.vue`）：
  - **根因一（工具路径排除遍历了不存在的字段 `t.items`）**：官方 `ChatTurn` 的工具数据存放在 `tools` 与 `blocks` 字段中，原 `toolDeliveredPaths()` 却遍历 `t.items || []`（恒为空数组），导致 `collectToolPathsFromObj` 从未从会话轮次中收集到任何工具交付路径；`deliver_file` 的入参原始路径 `arg.path` 与返回 JSON 里的 `originalPath` / 嵌套在 MCP `content[].text` 中的 `delivered[].path` 均未被排除，模型最终回复一提原始路径就被文本自动交付当成「新文件」再交付一次（多出一份卡片并重复发系统通知）。
  - **根因二（卡片挂在全部轮次之外的公共底部）**：原 `<div class="auto-deliveries">` 放在所有消息轮次与 `.a-msg-ft` 回复页脚之后的公共区域，且新一轮对话开始时从不清空。因此上一轮产生的 PNG 卡片会直接贴在下一轮最新回复（时间戳与「文件已修改」摘要）的下方，视觉上就像新一轮又交付了一遍旧 PNG。
  - **根因三（去重键与「收起」不可靠、挂载时回放历史）**：去重键用 `path:size`（同名文件大小一变就再次弹卡）并存放于 `sessionStorage`（WebView 重载即失）；「收起」按钮只清内存数组，下次检查或重挂载仍可补弹；`onMounted` 还有 2.6 秒后对最近 5 分钟内消息的重扫补弹逻辑。
  - **修复内容**：① 改为从 `turn.tools` 与 `turn.blocks` 遍历工具，用深度 JSON 解析（兼容 MCP `content[].text` 信封）提取 `arg.path` / `paths`、`resultText` 中的 `delivered[].path` / `originalPath` 并统一规范化（剔除 JSON 转义残留的尾随反斜杠）；② 删除全局底部 `.auto-deliveries` 浮块，自动交付卡片改为 **渲染在产生它的那一轮 `.a-msg[data-turn-id]` 内部**（回复页脚上方，永远跟随原轮次、位于后续轮次用户气泡之上），历史记录中找不到对应轮次的卡片直接不显示、绝不挂到别的轮次或底部；③ 会话级按 **规范化路径** 去重（记录于 `localStorage` 的 `kimi-web.auto-deliver-v2:<sessionId>`），同一路径一旦在本会话交付或识别过，后续轮次正文再次提及（即使文件大小变化）不再弹自动卡、不再重复发系统通知；④ 「收起」将路径写入持久化 `dismissed` 集合，切换会话再回来或刷新后均不再复活；⑤ 取消 `onMounted` 对历史消息的回溯补弹，只在真实运行的轮次由活跃变为结束时触发一次检查，同时迁移 v3.0 旧 `sessionStorage` 已交付记录防止升级后补弹一次。

### v3.1 最终包彩蛋与全屏风景实测（emulator-5554 · Android 14 / API 34 · 安装包 sha256 `3795cbc2f72f4fbbabd572c5c0e72086390c4976d625c3a3a9e693e405232890`）

- **5 万次概率抽样**：概率抽样实测月亮 `51.108%`、其余 5 套 `51.108% / 9.714% / 9.668% / 10.148% / 9.706% / 9.656%`（理论值月亮 51%、其余各 9.8%，均全部通过 50k 抽样误差断言，且 `k` 全部落在 `0..5` 内）。
- **时长列表**：`[5, 8.2, 7.4, 8, 8.4, 9]` 秒；kind 5 的 `lastDurationSec` 精确为 `9`，MP4 编码探测 `Duration: 00:00:09.00`、`800x1632`、`30 fps`、`<video>.duration` 实测 `9.0s`。
- **全屏覆盖实测**：`<video>` 实时播放时 `getBoundingClientRect()` 为 `(0,0)` 到 `(412,842)`（与 `innerWidth/innerHeight` 完全一致），`object-fit: cover`、`display: block`；冻结在出场 `t=8.2s` 时 `scale>1` 外扩使矩形更大（如 `left=-4.43, top=-6.52, right=416.43, bottom=853.59`），任何阶段都不露边。修改版 SVG 中 `<text>` 节点数为 `0`，实拍三主题与四档尺寸画面底部均为纯河流与花丛、无底部文字标题。
- **实时播放倍速（模拟器软解）**：实测 2.5s 窗口内播放推进倍速 **`0.984`**（准实时，模拟器软件解码器通过丢非关键帧保持时钟同步；真机 MediaCodec 硬解无此 CPU 开销）。
- **三主题平滑度与背景渐隐**：月之亮面 / 月之暗面 / 月之幻面 × 5 个 SVG 场景（kind 1~5）全部 **0 个 `NaN/undefined/Infinity`**，出场窗口 49 点采样背景不透明度单调不增（违例 `0` 次），最大单步降幅 `<0.08`（实测 `0.059` 量级），`T-0.01s` 背景不透明度全部为 `0`。
- **水母末段海水充盈（kind 3）**：底部 `68%~95%` 区域变化像素占比 `t=6.2s 99.85%`、`t=7.2s 99.74%`、`t=7.65s 33.83%`。
- **自然播完清场与切换互斥**：全部 6 套场景实时播放至自然结束后均自动清空 `.mucha-svg-layer`、移除 `data-kimi-long-svg` 标记并将 `<video>` 暂停且 `display:none`；kind 5 切到其他场景或调用停止时立即暂停隐藏视频，不残留音画或后台解码；长动画互斥（播放中点击不重播）与点击处小点阵叠加（点一次加一组小点阵）实测通过。
- **手机尺寸全屏适配（4 档手机尺寸全过）**：`compact_360x740`（vw=360,vh=734）、`pixel_class_393x852`（vw=393,vh=782）、`default_412x842`（vw=412,vh=842）、`tall_412x915`（vw=432,vh=885）下 `<video>` 矩形均精确铺满 `(0,0)-(vw,vh)`，`object-fit:cover`，Logo 与输入框均在屏内正常显示。

> 注：v3.1 后续在最终 3.2 之前的中间验证构建上已完成安全 A~E、双源键盘避让、交付卡 E2E 全部通过（`SAFETY_A11Y_ALL_PASS`、`KB_AVOID_TEST_OK`、`DELIVERY_CARD_31_TEST_OK`）；最终 3.2 同一安装包上的完整复跑实测指标见上方 v3.2 实测章节。

## v3.0 更新说明 · versionCode 52

- **版本号升级**：`versionName = "3.0"`，`versionCode = 52`；交付物为 `KimiCoder-3.0.apk` 与 `KimiCoder-3.0-source.zip`。
- **彩蛋概率调整**：点阵月亮（kind 0）**65%**，其余 7 套 SVG 慕夏艺术动画（kind 1~7）每套 **5%**（`65% + 7×5% = 100%`），在 `easterLongBus.ts` 的 `pickUniformLongKind` 中以 `Math.random() < 0.65` 精确实现；8 套时长 `[5, 7.6, 8.2, 7.4, 8.0, 7.8, 8.4, 7.2]` 秒全部在 4~9 秒内，长动画互斥与点击处小范围点阵叠加规则保持不变。
- **桌宠眼睛放大 10%**（`PhoneControlOverlay.kt`）：眼睛宽基准 `r*0.235 → r*0.2585`（最小宽度下限同步 `0.08r → 0.088r`），眼睛高与表情基准高 `r*0.48 → r*0.528`，眼距与圆角比例保持不变，微笑/生气表情基准同步适配。
- **三套主题统一适配与自适应对比色带**（`light` 月之亮面 / `dark` 月之暗面 / `phantom` 月之幻面）：
  - `MuchaSceneCtx` 新增 `themeMode`；7 套场景底色全部改用 `addAdaptiveBgGrad`（按 `vm.logoTop` 自动计算字标对比色带位置，偏移严格递增防重叠），浅色主题 logo 区铺暖象牙色带衬托深色 `KIMI`，暗色与幻面主题 logo 区铺深邃夜色带衬托白色 `KIMI`，天空上下部分呈现各场景专属色彩（火山熔岩紫橙、富士浮世绘桃霞、星盘薰衣草蓝紫等）。
  - 中央包络控制器 `LongEasterScenes.vue` `applyEnvelopes` 在每次场景 `update` 之后统一覆写 `.mucha-bg-wash` 背景透明度（`bgWashOpacity`：入场 `easeInOutCubic` 升至峰值 0.94~0.96，出场在 `T-2.45s` 至 `T-0.06s` 之间单调连续渐隐到 **0**）与根组安全收尾（`rootGuardOpacity`：最后 0.45s 平滑归零）。**彻底消除旧版在「月之暗面 / 月之幻面」下亮色背景突然切回主题黑底的跳变**，出场时前景编舞在渐透明的真实主题背景上自然谢幕。
  - 幻面主题下播放 SVG 彩蛋时 WebGL 极光 shader 仍按 `kimiLongSvg` 标记暂停绘制并保留当前极光帧，背景洗色透明后透出静止极光画布，自然结束后标记清除无缝恢复流动，零闪烁。
- **火山喷发去塑料感（5 号重写）**：
  - 火焰改为三层共 37 条**无描边纯渐变火舌**（外橙金光焰、中金火芯、白热内芯），放入 `mix-blend-mode: screen` 发光组，纵向渐变在火舌尖端 `stop-opacity` 严格衰减至 0；火舌宽度按流体形态收窄成尖细火梢，横向正弦摆动向上传播模拟真实火舌抖动，高度按输入框底动态限幅，绝不遮挡输入框。
  - 熔岩流改为外圈热能红晕 + 岩浆主体 + 炽亮内核 + 流动虚线高光四层结构；火山口改为径向熔岩池；取消火山光晕椭圆渐变外圈硬边（径向渐变半径收至 0.5 且 alpha 在边界归零）；烟柱随风向右弯曲并在熄火时收回火山口；火焰、烟柱、云冠、光环全部平滑退场（海报边框改为整组渐隐，不再用 `stroke-dashoffset` 擦除留下单边竖线）。
  - 退场编舞「熄火星尘泉」：熔岩由亮金橙经深红冷却为玄武岩暗紫，火山体在 `5.6~6.85s` 平滑沉入大地，44 颗金色四芒星火星（独立挂在 `root` 正常混合层，不随火山变淡）沿三条旋绕上升流升上暮色天空并逐渐消散。
- **彗星拖尾精细化（6 号）**：
  - 新建 `CometTailRig` 多层拖尾组件：尾纱 A、尾纱 B、窄离子尾核、6 根金线细丝与 7 根亮细丝（分别合并为单条 `<path>` 贝塞尔曲线）、9 颗沿尾散布闪烁的四芒星尘（合并单 `<path>`）、头部柔光晕、白金色彗核 `coma` 与孔雀眼纹章。
  - 拖尾渐变使用 `gradientUnits="userSpaceOnUse"` 并逐帧对齐「彗头 → 尾梢」向量，无论彗星向左飞、向右飞或垂直向上飞，明暗方向永远沿尾轴正确流动；浅色主题下增强尾纱饱和度并使用金棕/暖琥珀细丝保证浅底可读性。
  - 3 颗流星按完整生命窗口平滑飞越屏幕边缘（去掉旧的 `t<5.9` 半空硬切），多项式无截断外推尾迹消除卡顿重复点，尾梢随彗头同步收束；终章由星盘旋臂收拢成星珠并交叠亮度过渡为巨彗，彗尾随彗头完整飞出屏幕顶端（尾梢亦离屏），星核常亮辉光归入 `coreG` 同步缩放淡出（消除尾声残留蓝灰光斑）。
- **富士尖顶、枝梢收口与全新出场「春风花溪」（7 号重写再打磨）**：
  - 山顶改为**尖顶火山**（`halfTop = 0`，左右坡在 `(fx, peakY)` 精确交于尖点），凹坡指数 `S_POW = 1.42` 与加宽山麓（`vw*0.64`）还原富士经典凹曲裙线；雪冠 `sMax=0.31` 平缓圆雪指（低次正弦叠加、端点精确落在坡线上、平滑 `catmullPath` 闭合），右侧阴影山脊从峰尖起笔，金色等高线严格在雪线以下坡面内。
  - 根治樱花枝干露出粗木棍截面：去掉静态粗描边枝干，改为逐帧按当前生长长度 `uMax` 采样的**锥形 `ribbonPath` 木皮**（根部宽、向枝梢自然收尖），主枝末端与细枝末端均绘制**尖细收口三瓣花苞 `tipBud` / `twigBud`**，细枝长度由 `clamp01((uMax - uAttach)/0.22)` 驱动，随主枝生长伸出、随主枝回缩缩回挂点内，任何时刻枝头都顶在花苞里。
  - 全新退场「春风花溪·暮山隐霞」（替换原龙卷/风牢，去掉了粉丝带跑道虚线）：花先行绽放离枝（首 28 片花瓣直接从对应花朵中心绽放飞出并与原花缩放无缝交接），随后 **76 片花瓣组成三条浓密春风花溪**（环境花瓣汇入、花蕊绽放花瓣汇入、花溪梯队巡航三组协同）沿左上/上扬/山脚三条舒展曲线向左→右上方春风吹送，于 `~6.85s` 前全部在屏幕右缘外退场；暮色薄雾（羽化顶渐变）自山谷升起淹没富士，富士本体透明度同步在雾中平滑归零（修复旧版雾散后山体重现的 bug），雾与月轮最终化作柔光融入主题背景。
- **其余 4 套场景丝滑入出场与多轮打磨**：
  - 1 号落日：落日精确沉入动态海平面下并渐隐融入余晖（不再沉到半空成为悬浮圆盘），海潮在落日后 `easeInOutCubic` 平稳退潮离屏，飞燕向左上归飞淡出，罂粟花瓣统一右风送出画、花茎平滑收回土中，海报框与角隅卷草整组渐隐。
  - 2 号星盘：修复旧版 12 扇面退场全部旋向正上方挤成一团的问题，改为各自保持方位角、沿径向朝星盘中心对称内收并缩小渐隐（对称花瓣闭合），内部青金石盘同步收缩；星盘凝缩成星珠并在上方净空天区发射流星，流星尾迹不在输入框下被裁切，尾端金色射线爆发采用 `sin(πu)` 包络（消除原 `bU>0 ? 1 : 0` 单帧亮度跳变）并在画内绽放。
  - 3 号极光：去掉暗色/幻面下刺眼的整片不透明薄荷绿矩形雾布，改为**羽化顶部半透明山谷雾**并原地溶入空气（修复雾坐标重复偏移）；山体在下沉同时平滑透明度归零（不再在屏幕底边留下一排灰色山尖锯齿）；极光幕布改为整体协调上升收束飞出天顶（不再拉出孤立左侧细飘带），并释放 36 颗上升金色星尘轨迹；冰晶改为无模运算跳变的连续漂移；花朵花瓣随茎收回同步闭合缩放；入场遮罩在擦除完成后移除，避免东北风出场被斜向裁剪线切割。
  - 4 号水母：水母飞向海月时**随行程同步缩成珍珠**（原逻辑飞近月亮后才缩，导致在 logo 下出现大伞盖残影），汇入时海月辉光增强呼应；海流改为整体**垂直退潮下沉**（去掉横向卷吸造成的底部斜角残片），海带与贝壳在末段前平滑收卷完毕，底部海流与气泡充盈至最后两秒再平滑谢幕；月轮最终一并渐隐。
  - 艺术库升级：`muchaCloudBand` 云带改为两端自然收尖、32 点圆润扇贝积云与弧形云腹（去除旧版两端钝尖「鱼形香肠」感）；新增 `haloJewelCenter` 珠宝花心（径向金渐变底、8 瓣双色金花瓣与粉色宝石珠心），点缀于火山光环、极光月轮、海月、富士月轮的圆形纹章中心，静态绘制零逐帧开销。

### v3.0 三轮正式「构建→安装→三主题实机截图目检→精修」迭代记录与最终实测（emulator-5554，`versionCode 52`）

- **第 1 轮（构建 sha 前缀 00a58f）**：落地 3.0/52、65%/5% 概率、火山发光火舌、彗星多层拖尾、富士尖顶与锥形枝梢、桌宠眼睛 +10%。三主题实机截图发现并确诊：冻帧测试钩子停掉 rAF 导致 WebView 合成器不提交新画面（截图慢一拍，通过泵 4 帧 `requestAnimationFrame` 解决测量问题）；7 号富士只靠薄雾遮挡未淡出导致雾散后重现；3 号极光升起不透明薄荷绿矩形且底边残留山体锯齿；1 号落日沉到半空；2 号扇面全部挤向顶部；海报框 `stroke-dashoffset` 擦除留下单边竖线；6 号星核外圈辉光未随退场消失；雪指过尖如冰柱；云形两端像鱼形。
- **第 2 轮（构建 sha 前缀 ea9584）**：全面修复上述问题（中央自适应底色包络 + 三主题 `themeMode` 配色、对称扇面内收、羽化雾、火山冷却下沉、锥形尖顶与圆润雪冠、锥形木皮花苞枝梢），三主题截图确认所有「雾散重现、薄荷硬块、光斑残留、半线残留、悬浮落日」问题清零，JS 每帧纯更新耗时降至约 `0.4~2.4ms`。进一步目检发现：7 号花瓣提前飞出导致 `t=6.0` 花流偏空、点状风带像跑道虚线；4 号水母在 logo 下方出现大伞盖残影、海流横卷留斜片；5 号火星挂在火山组内被父组透明度压暗。
- **第 3 轮（最终交付构建 sha 前缀 173582）**：落实 7 号三群协同 76 花瓣浓麻花溪与平行金色风纹细线、4 号水母随行程同步缩珠入海月与垂直退潮、5 号 44 星尘独立发光上升泉与火山沉入大地；逐套在月之亮面/月之暗面/月之幻面下复检入场、盛放、出场中段与尾声四阶段截图，确认无残影、无跳变、三主题字标清晰。
- **5 万次概率抽样实测**：月亮（kind 0）`64.678%`，其余 7 套分别为 `5.05% / 5.18% / 5.06% / 5.16% / 5.02% / 4.88% / 4.97%`（理论 `65%` 与各 `5%`）。
- **时长实测**：`[5, 7.6, 8.2, 7.4, 8, 7.8, 8.4, 7.2]` 秒，全部位于 4~9s。
- **背景平滑连续透明实测**：三主题 7 套场景在出场窗口内每套采样 49 点，背景不透明度单调不增（违例 0 次），相邻步最大单步降幅 `≤ 0.0590`（无突变），在 `t = T-0.01` 时背景不透明度全部 `≤ 0.0000`（完全透明）。
- **几何与性能确定性指标**：三主题 × 7 套场景 × 10 个时间点全部 SVG 几何属性（`d/transform/cx/cy/r/rx/ry/x/y/width/height/x1/y1/x2/y2/stroke-dashoffset`）扫描 **0 个 `NaN/undefined/Infinity`**；纯 JS `update` 平均单帧耗时（ms）：月之亮面 `0.42 / 0.89 / 0.83 / 1.39 / 0.86 / 2.29 / 1.73`，月之暗面 `0.49 / 0.40 / 0.69 / 1.67 / 1.05 / 1.60 / 2.45`，月之幻面 `0.84 / 0.83 / 2.28 / 1.60 / 0.97 / 3.32 / 1.21`（远低于 8ms 预算；模拟器 rAF 帧率受宿主 CPU 占用影响波动，故以纯 JS 单帧耗时与 NaN 扫描为准）。8 套场景全部实时播放至自然结束并自动清空 SVG 子树与 `kimiLongSvg` 标记，全程 **0** 次 `MuchaLongEaster` 帧错误。
- **水母末 2 秒底部海水充盈**：与干净主页底图对比，底部 `68%~95%` 高度区域像素变化占比 `t=6.2s` 为 `99.85%`、`t=7.2s` 为 `99.74%`、`t=7.65s` 为 `33.83%`。
- **点击互斥与叠加实测**：真实空白首击触发 kind `0`（时长 `5s`），长动画触发计数 `1`、点击处小点阵 `1`；长动画播放中再次点击空白后长动画计数仍为 `1`（互斥生效），小点阵计数变为 `2`（叠加生效）。
- **后台切回白屏回归（非破坏性）**：「月之暗面」下切到系统设置再切回 KimiCoder 连续 6 轮，DOM 结构健康、画面中心区域平均亮度为 `[96.2, 96.2, 96.2, 96.2, 96.3, 96.3]`（暗色背景亮度范围，无任何白屏，阈值 <110），白屏多层修复代码保持原样未退化。
- **手机尺寸适配复测（仅手机）**：4 档分辨率/DPI 组合全部通过 logo 与输入框完整入屏、火焰顶部不低于输入框底部检查：紧凑小屏手机（实测 CSS `360×734`，火焰顶 `y=443` ≥ 输入框底 `426.6`）、标准手机（实测 CSS `393×782`，火焰顶 `y=472` ≥ 输入框底 `453.1`）、基准大屏手机（实测 CSS `412×842`，火焰顶 `y=512` ≥ 输入框底 `484.6`）、宽屏大屏手机（实测 CSS `432×885`，火焰顶 `y=540` ≥ 输入框底 `506.2`）。

## v2.6 更新说明 · versionCode 49 修订

- **四套长彩蛋改为月亮式「大点+小点」半调浮雕质感（解决点太小看不出形状）**：
  - 根因：v48 点径固定约 3 CSS px 且不随明暗变化、又全屏均匀铺满，有效点面积覆盖率仅约 3%，缺少月亮那种「亮处大点成团、暗处小点细碎」的体积感。
  - 改为按每个点的明暗强度 I∈[0,1] 驱动点径 sz = step × (lo + (hi-lo)×I) × sizeK（主体亮部大点可达 1.05~1.22×step 约 10~13 CSS px，暗部与边缘小点仅 0.22~0.3×step 约 2.2~3px，直径差 4~5 倍），且颜色色标位置 ct 与 I 同步向亮色靠拢（对应月亮 sz=stepPx×(0.26+0.68m) 的原理）；圆点精灵填充比例调到与月亮一致的约 91.7%，亮部大点相互拼成有体积感的块面。
  - 网格间距收密至约 vw/41（约 10 CSS px），背景点阵大幅抽稀变暗缩小（天空抽稀 38%、深海水只留约 25% 低亮点、星云只留约 21% 微弱底点、极光间隙按 I 阈值动态开出流动缝隙），让主体轮廓一眼可辨：落日为完整大点金盘、云朵中心大点蓬松边缘碎点、海面波光用大金点闪烁；行星改为与月亮同原理的球面光照明暗驱动点径、星轨改为 6 圈等角排布的清晰轨道点环；极光主帘中心大亮绿点成束、边缘小点散逸；水母三只分别置于左下深海、右下深海与上方水域（避开输入框与标题遮挡），伞盖做成高圆拱蘑菇顶（粉紫发光芯+纯青外轮廓环带、顶窄底宽自然弧线）、触手加密为 20/18/16 节渐细点串并带亮末梢。

## v2.6 更新说明 · versionCode 51（后台切回白屏根治 + 手机尺寸适配 + 慕夏系列终稿精修）

- **后台切回白屏多层根治（`MainActivity.kt` 重写 WebView 生命周期与健康看门狗）**：
  - 移除原 `kickWebViewRedraw` 中给 `document.body` 写入 `transform` 并依赖双层 `requestAnimationFrame` 恢复的 hack（页面在切回早期仍处于 `hidden`/rAF 节流时恢复回调不执行，`body` 残留 `transform` 破坏 `#app` fixed 包含块导致整屏渲染白屏），改为纯 `onResume/resumeTimers/invalidate` + `resize` 事件派发，并不再反复强制 `LAYER_TYPE_HARDWARE`。
  - 实现 `WebViewClient.onRenderProcessGone` 返回 `true`（保住应用主进程不被默认杀死），并通过 `webViewGeneration` + Compose `key` 干净摘除并销毁已失效 WebView 实例、创建全新实例重新加载当前端口 URL；后台或前台渲染进程被杀都能自动恢复。
  - 移除 `WebViewContainer` 内 `loadedKey` 乐观锁存与 `AndroidView.update` 副作用加载，改由 Activity 级 `ensureWebLoaded(port, force)` 管理：以 WebView 真实 `url` 是否匹配当前服务端口、`mainFrameLoadFailed` 状态与加载时间窗口判断，杜绝「端口同号/加载失败却永远不重试」造成的永久白屏。
  - 双 `onReceivedError`（新旧签名）捕获主框架加载失败（如本地端口不可达 `ERR_CONNECTION_REFUSED`），自动触发延迟恢复重载。
  - 切回前台健康看门狗（`onResume` 900ms、获焦 1400ms、`onPageFinished` 2000ms 调度，单一 runnable 去抖）：后台线程先探测本地 Node `/api/v1/config` 可达性（1.2s 超时），不可达/进程退出（含 `ServerStatus.ERROR`）自动防抖重启本地引擎（20s 防抖），服务恢复 RUNNING 后自动在新端口加载页面；服务正常时用带 1.6s 超时保护的 JS 探针检查 `#app` 子节点数、`body` 文本长度与 URL 端口，探针超时（渲染器卡死）或 DOM 为空立即强制重载，重载 2 次仍异常则直接重建全新 WebView 实例。
  - 原生启动 Splash 防卡死：`composeFirstFrameDrawn` 在进入 `RUNNING`（WebView）分支时也置 `true` 并附加 `onCreate` 4s 绝对兜底超时，修复服务已 RUNNING 时 Activity 重建导致原生白底 Splash 永久覆盖界面的隐患；`onPause` 配对 `WebView.onPause()`，`onResume` 配对恢复；WebView 初始背景色跟随当前主题色避免白闪。

- **手机尺寸自适应（仅手机，不考虑平板）**：
  - 原生页面支持 `configChanges`（含 `screenSize/screenLayout/smallestScreenSize` 等）下的自适应重排。
  - 7 套 SVG 慕夏场景接入统一 `getViewportMaps(ctx)` 视口映射（读取实时 `.composer-card` 底边 `compBottom`、`.empty-logo` 顶边 `logoTop` 与 `innerHeight/innerWidth`）：下半屏主体纵向坐标用 `ly()` 映射到 `[compBottom+2, vh+22]` 区间（火山/富士山体底边恒延伸至屏幕外，任何修长手机无底部空带；小屏紧凑手机压缩间距不压输入框），上半屏主体用 `skyY()` 按 `logoTop` 比例映射；火山火莲花冠最大长度按 `craterY - compBottom - 14` 动态封顶（任何机型火焰都不会被输入框遮挡）；银河直径按字标上方可用天空高度动态求取；海底气泡循环回绕区间跟随水平线映射。
  - 在 5 种手机尺寸档位（360dp 小屏、393dp 标准屏、412dp 基准屏、360dp 修长窄屏、432dp 大屏）实测字标/输入框入屏、无横向溢出、按钮互不重叠与彩蛋画面构图。

- **慕夏艺术彩蛋系列终稿精修（第 4 轮）与性能优化**：
  - 修复 `catmullPath` 紧凑格式与 `stripM` 正则粘连问题（全面改为数值 token 安全正则 `/^M\s*-?[\d.]+\s*-?[\d.]+/` 与 `M x y C` 空格分隔），火山 5 切面、富士平顶轮廓与平滑圆雪指、积云底部全部正确闭合。
  - 水母伞盖 13 根肋线改为从内弧分散根部分布、淡金色发光肋线，伞盖宝石色渐变与高光弧；扇贝扇面开合优化；5 号云冠采用火山锈红→暖金渐变填充，上升烟柱宽度向上扩散且无硬描边；6 号旋臂加入星云团簇宽度起伏、终章巨彗采用多项式无截断延伸羽尾（消除回形钩）+ 金色羽轴 + 内嵌对称羽枝，弧线保证彗头与羽尾在画内完整绽放；7 号雪冠改平滑圆雪指、枝梢小樱花、退场 3 条半透明风带纱巾环绕漏斗；1 号海平线下移至输入框下方净空区（`y=540`）让落日连光冕完整沉入海平面而不穿过输入框，花瓣改为统一向右风流吹送出画。
  - **性能批量化**：花朵花蕊 43 个节点批量化合并为 1 条射线 `<path>` + 1 个圆头虚线 `<circle>` 珠点环、花瓣 3 条脉线合并为 1 个 `<path>`；云朵点数与涡卷精简；水母肋线/边缘珍珠静态化（挂入随伞呼吸的 `bellG` 零逐帧写入）、触手细线与珍珠链合并 `<path>`；逐帧动态曲线支持整数坐标 `fast` 模式与更少采样点；`sa()` WeakMap 缓存跳过未变化属性写入。
  - **月之幻面背景 shader 节能暂停（`PhantomAuroraBackground.vue`）**：1~7 号 SVG 场景自带全屏不透明海报底色，播放期间通过 `document.documentElement.dataset.kimiLongSvg = '1'` 让幻面 WebGL fragment shader（与 2D fallback）暂停 `drawArrays`/重绘，自然结束或手动停止后自动清除标记恢复，零画面损失地避免两个全屏特效叠跑抢 GPU；点阵月亮（kind 0）保留幻面动态背景不变。
  - 概率严格为**点阵月亮 79%，其余 7 套 SVG 慕夏动画各 3%**（注：该比例已于 v3.0 / versionCode 52 起调整为点阵月亮 65%、其余 7 套各 5%），时长列表 `[5, 7.6, 8.2, 7.4, 8.0, 7.8, 8.4, 7.2]` 秒均在 4~9s，长动画互斥、点击处小点阵短特效叠加规则不变。

### v51 实机验收实测记录（模拟器 emulator-5554，versionCode 51）

- **概率权重**：5 万次抽样实测月亮 `78.98%`（`0.7898`），其余 7 套实测分别为 `2.996% / 3.066% / 2.926% / 3.152% / 2.958% / 2.950% / 2.972%`（理论各 3%），合计 100%。
- **时长**：8 套实测触发时长 `[5, 7.6, 8.2, 7.4, 8.0, 7.8, 8.4, 7.2]` 秒，全部位于 4~9 秒。
- **JS 更新耗时与 NaN 扫描**：7 套 SVG 场景平均单帧 `update(t)` 纯 JS 耗时实测分别为 `1.38 / 0.56 / 1.87 / 1.41 / 0.51 / 1.60 / 0.81 ms`（月之幻面主题下为 `0.93 / 0.54 / 1.85 / 3.02 / 0.56 / 2.03 / 0.57 ms`）；每套在 7 个时间点扫描全部 SVG 几何属性（`d/transform/cx/cy/r/rx/ry` 等）共 49 组采样，零 `NaN/undefined/Infinity`。8 套连续实时播放至自然结束后全部自动清空 SVG 子树并清除 `kimiLongSvg` 暂停标记，全程 0 帧运行错误。（注：模拟器内 rAF 帧率受宿主机 CPU 占用波动影响较大，故以纯 JS 单帧耗时与 NaN 扫描作为确定性性能判据。）
- **水母末 2 秒底部海水**：在末两秒内的 `t=6.2s`、`7.2s`、`7.65s` 对屏幕底部 27% 区域与无彩蛋底图做像素差比对，变化像素占比实测达 `99.85% / 99.84% / 100%`，彻底消除底部无海水粒子问题。
- **点击互斥与叠加**：真实空白点击第 1 次命中月亮（`activeKind=0, dur=5s`，长动画计数 `1`、小点阵计数 `1`）；长动画播放中第 2 次点击长动画计数仍为 `1`（互斥），小点阵计数变为 `2`（可叠加）。
- **后台切回白屏压测**（页面健康判据含 `#app` 挂载、可见文本、当前服务端口页面内 `fetch('/api/v1/config')` 返回 HTTP 200、截图像素非白）：
  - 常规切去设置/桌面再切回 12 轮（后台停留 1~12s 混合，含最近任务手势返回）：`12/12` 通过，恢复耗时 `0.9~1.5s`，零白屏。
  - 后台强杀 WebView 渲染进程后切回：`1.05s` 恢复（`onRenderProcessGone` → 重建 WebView → `loadUrl`）。
  - 前台强杀 WebView 渲染进程：`0.95s` 自动恢复。
  - 后台强杀本地 Node 引擎进程后切回：触发自动重启服务（`Triggering local server auto restart`），WebView 从旧端口切换到重启后的新端口并请求配置返回 200，端到端真实恢复耗时 `6.4s`，恢复后持续稳定。
  - 主框架被导航到死端口 `http://127.0.0.1:1`（触发加载错误）后切回：`3.23s` 自动重载回有效服务端口并恢复可用 DOM，且 `body` 无残留 `transform`。
- **手机尺寸适配实测（仅手机）**：5 档全部通过 logo 完整入屏、logo 在输入框上方、输入框完整入屏、`scrollWidth == innerWidth` 无横向溢出、同排按钮无重叠且在输入框内、SVG 尺寸精确等于视口、底部区域非空检查：
  - 小屏紧凑手机 `1080×2340 @ 480dpi`（CSS `360×715`）、三星标准 `1080×2340 @ 440dpi`（CSS `393×782`）、Pixel 基准 `1080×2400 @ 420dpi`（CSS `412×842`）、修长窄屏 `1080×2640 @ 480dpi`（CSS `360×814`）、大屏 Max 手机 `1296×2880 @ 480dpi`（CSS `432×885`）。
- **多轮慕夏艺术优化摘要（共完成 4 轮正式构建+实机截图审视迭代）**：
  - 第 1 轮：确立内联 SVG 慕夏视觉语言与 7 套独立入/退场编舞，发现局部坐标系混用、静态 `translate` 被覆盖、极光平行带过直、火山口火冠被输入框遮挡、水母 DOM 写入过多（16 FPS）等问题。
  - 第 2 轮：统一各星盘子组局部坐标系与 `transform` 包含关系修复星核/行星/花朵错位；山体改 `clipPath` + 无描边切面 + 独立山脊线去竖线；火山口下移至输入框下方净空区；水母肋线与珍珠链合并 `<path>`、肋/边珠静态化使水母帧率翻倍。
  - 第 3 轮：雪冠改为仅覆峰顶三角露出蓝绿岩面；引入扇贝纹章、积云涡卷、星云团簇起伏、平滑雪舌；沉日改 `easeInOutCubic` 连贯入海、极光改前导端优先抽离的 NE 风流。
  - 第 4 轮：修复曲线拼接 `M/C` 粘连正则（火山/富士/云底闭合全部恢复正常）；水母肋线改内弧分散根淡金肋与高光；巨彗羽尾改多项式连续延伸消除回形钩并加金色羽轴与内嵌对称羽枝（羽枝半宽校准在羽尾内部）；花瓣统一向右风流吹送、退场 3 条半透明风带纱巾绕漏斗；花蕊/脉线批量化合并；月之幻面 WebGL shader 在 SVG 彩蛋期间暂停渲染。

## v2.6 更新说明 · versionCode 50（SVG 慕夏艺术彩蛋系列）

- **概率权重调整**：点阵月亮（kind 0）触发概率提升为 **79%**（注：该比例已于 v3.0 / versionCode 52 起调整为点阵月亮 65%、其余 7 套各 5%），其余 7 套艺术动画（kind 1~7）每套各 **3%**（合计 `79% + 7×3% = 100%`），在 `easterLongBus.ts` 的 `pickUniformLongKind` 中以 `random() < 0.79` 与其余区间均分精确实现。
- **7 套非月亮彩蛋由点阵改为 SVG Alphonse Mucha（慕夏）艺术风格二维动画**：全部基于内联 SVG 矢量元素（`path`、`linearGradient`/`radialGradient` 珐琅渐变、金线勾边、`clipPath` 花窗/斜幕裁切、`stroke-dashoffset` 描金勾线、`pathLength="100"` 免测量描边）绘制，放置于背景之上、logo 与输入框之下的独立固定层 `.mucha-svg-layer`（数值 `px` 尺寸自适应视口），并按明暗主题自动适配背景明度以确保主页字标对比度。
- **入场与出场各自定制编舞（不套统一渐显渐隐模板）**：
  - 1 落日海岸与罂粟（7.6s）：入场潮水漫涨 + 日轮升起勾金环 + 罂粟花茎生长花瓣舒展；出场落日沉入海平面 + 罂粟花瓣逐枚剥落随风旋飞 + 海浪左右分幕退去。
  - 2 星环行星与黄道星盘（8.2s）：入场 12 黄道扇叶如折扇自顶部旋展成圆环 + 金环描线 + 行星螺旋旋出且环面 3D 倾角展开；出场行星环收拢、黄道扇叶合扇、流星划过并绽放放射金线收束。
  - 3 极光雪岭与百合（7.4s）：入场极光帷幕斜向扫开 + 雪峰层叠顶出 + 百合绽放/六角冰晶生长；出场极光化作流丝吹向天顶东北、雪花卷入上升气流、山岭百合沉入翻涌雾纱后雾带滚离。
  - 4 荧光水母与深海月华（8.0s）：入场水母伞褶如伞撑开 + 丝带触手与珍珠链垂丝生长 + 海水涌起；出场水母收缩成珠升向海月、触手化珍珠气泡流，**末两秒底部始终保持海水涌流丝带与循环回绕上升气泡充盈**，最后以底部涌浪卷出与气泡柱上升完成谢幕（修复原版末 2 秒底部无海水粒子问题）。
  - 5 火山熔金（7.8s）：入场地面金红地裂先勾线蔓延 + 火山凹面浮雕顶起微震 + 火山口张开火莲绽放；出场熔岩通道冷却结壳、火舌收尖化作青烟火星上升、地裂金缝闭合。
  - 6 旋涡银河与孔雀彗（8.4s）：入场珐琅星丝带沿对数螺旋自星核向外旋织生长 + 星核涟漪扩散 + 椭圆轨道星芒旋入；出场银河弹簧式旋紧收缩凝成金珠星芒，金珠化作孔雀羽尾巨彗拖曳流光羽尾冲天而出。
  - 7 富士山与樱吹雪（7.2s）：入场两侧樱枝如折扇自画外展开（真缺口五瓣花+金丝花蕊）+ 花窗圆环开启粉金月轮 + 富士与云松如屏风展开；出场全场缺口樱瓣卷入上升螺旋龙卷风柱（带金色风丝流线）+ 枝条合扇散瓣 + 月轮花窗闭合 + 富士沿中轴对折收拢。

## v2.6 更新说明 · versionCode 49 增补（共 8 套长彩蛋）

- **追加 3 套全新月亮同款「规则点阵 + 大点+小点半调」长彩蛋（池子扩至 8 套，概率均等各 12.5%）**：
  - 统一质感：与月亮一致采用规则网格布点（亮度主要驱动点径与色阶而非大幅位移），点径公式 `sz = step*(0.26 + 0.66*I)`（最大点亮度满时直径仍小于点距，颗颗分明不糊成线），叠加湍流波在点径/明暗上流动 + 逐点错峰渐显渐隐。
  - 5 号「火山熔岩喷发」（7.5s）：下半屏凹面玄武岩火山锥（左亮右暗山体半调 + 受熔岩河烘烤的红热岩晕）坐落于火山灰原之上；火山口金白沸腾熔岩湖，5 条平滑蜿蜒熔岩河带向下游流动的亮金脉冲；上方翻涌烟柱（底部炽热橙红渐变至顶部暗紫烟灰，团块向上滚动、随风摆动）；全程均匀节奏喷发 110 颗真实重力抛物线岩浆弹与 180 颗火星。
  - 6 号「旋涡银河系与彗星」（8.0s）：标题上方天空一整幅倾斜椭圆三旋臂星系（局部点阵 + 高斯旋臂轮廓 + 尘埃暗带雕刻 + 沿臂星团结块明暗，暖金白核球 + 青→蓝→紫品红旋臂，由内向外依次绽放），星系在盘面内沿椭圆轨道真实自转且画面倾角固定；外围星点闪烁；3 颗彗星在 `0.4s / 2.9s / 5.2s` 分批划过顶部天空与下方开阔空域，白青大点彗头带 26 颗渐缩点链彗尾。
  - 7 号「富士山与樱吹雪」（7.0s）：右上粉白立体半调圆月与月晕（避开桌宠蓝球），左上贝塞尔樱花枝带两条小枝与花苞，枝上 7 朵 5 瓣樱花从左向右依次绽放——每朵由 5 颗独立大圆花瓣点呈五角排列（花瓣间留清晰星形负空间）+ 1 颗金黄小心点，随风轻摆；下方经典凹面曲线富士山（锯齿雪线雪冠左白右蓝粉、侵蚀沟壑山体半调、山麓粉雾），霞空粉紫渐变点，全屏约 250 颗樱吹雪花瓣随风吹拂翻滚脉动。
  - 八套时长列表 `[5, 8.5, 7.5, 7.0, 6.5, 7.5, 8.0, 7.0]` 秒全部位于 4~9s；调度总线 `pickUniformLongKind` 为 `floor(random()*8)`，每套触发概率均等 `1/8 = 12.5%`，长动画互斥、小点阵短特效仍可叠加的规则不变。

## v2.6 更新说明 · versionCode 48 修订

- **小点阵扩散范围收窄且呈规整圆形**：主页空白点击小特效目标半径由 `32~78` CSS px 缩至 `32~42` CSS px；粒子沿圆周等角分布（角抖动仅 ±0.022 rad），每个粒子的扩散速率系数 `spd` 独立随机于 **`0.95~1.05`（设定值的 95%~105%）**，初始半径与目标半径同乘 `spd`（`r0=3.5*spd`、`r1=baseR*spd`），因此任意时刻每个粒子的扩散速度均为设定值的 95%~105%，末态圆环半径差仅 ±5%，形成整齐圆形而非烟花式乱炸；持续时间仍为 1s、可叠加、不干扰长彩蛋。
- **小精灵 3 套随机入场动画（不再突然出现）**：新增 `startEntranceAnimation` / `advanceEntrance`，采用阻尼/缓动曲线并通过外层 `saveLayer` alpha + 围绕视图中心的 `scale/translate/rotate` 变换实现（不影响窗口 `lp` 坐标与 `geometryOffsets`，结束后所有变换精确归零），三套随机且避免连续重复：
  - 0 号：上浮淡入（下方 34dp 三次缓出上浮 + 前半程渐显 + 轻微压扁回弹）；
  - 1 号：弹性放大弹出（阻尼弹簧 `1-exp(-6.2u)cos(13.2u)` 从 16% 缩放弹到 100% 并微过冲 + 前 26% 快速淡入）；
  - 2 号：侧旋弧线滑入（左上 `-38dp/-20dp` 偏移与 `-26°` 倾角旋转滑入归零 + 渐显 + 轻微拉伸回圆）。
  在 `showOverlayOnMain` 实际新挂载窗口时自动播放；测试辅助桥 `KimiAndroid.petEntranceDemo()` 可重播，日志与 `OVLY_RECTS` 输出 `enterA/enterK` 便于核验透明度渐入与时长。
- **按参考图精细修正小精灵球色与光环**：
  - 采样参考图左球主体 RGB 约 `(54,150,253)`（高饱和纯正天蓝，红绿比 ~0.36），而原色板 `(83,134,247)/(94,138,247)` 红通道过高导致偏紫偏灰、底部 `(112,161,249)` 偏奶白。将球体 `sphereShader` 改为 `(48,150,254) / (44,145,253) / (68,160,253)`，`stagePalettes` 蓝色基板同步更新；高光 `sheenShader` 改淡青 `(205,240,255)` 且 alpha 26→12、底部反光 `bottomShader` 改蓝青 `(118,208,255)` 且 alpha 72→44、白描边 `bodyRimPaint` 改为柔蓝 `(128,210,255)` 且 alpha 78→34；新增 `glowShader` 柔青蓝径向光晕贴球外缘晕染，贴近参考图左球的淡青光感；删除暖灰外圈硬描边 `outerLinePath` 绘制。
  - 透明光环改为仅「蓝 → 绿 → 黄」三色循环渐变（`SweepGradient` 色标 `(38,148,255) → (42,214,130) → (255,214,56) → (38,148,255)`，位置 `0/0.33/0.66/1`）；按会话既有约定「透明度 = 透过率」（上一轮透明度增加时 alpha 94→80），本次透明度设为 **85%**（即不透明度 15%，`haloPaint.alpha` 基准由 `80±7` 改为 `38±3`）；旋转速度由 `25°/s` 提升到 `56°/s`（约 6.4 秒一圈）并带矩阵旋转，渐变颜色围绕小精灵持续流动而非固定方位固定色。
- **选择工作区面板不再自动弹键盘**：`ConversationPane.vue` 的 `watch(wsPickOpen)` 原先在打开时直接 `wsSearchRef.value?.focus()` 弹起键盘；现安卓原生壳下跳过该自动 focus（其他平台行为不变），只有用户主动点击面板内「搜索项目」输入框时才原生聚焦并弹出键盘；关闭面板时若搜索框持有焦点会自动 blur 收起键盘。
- **新增 4 套点阵湍流长彩蛋动画并与月亮共 5 套 20% 等概率触发**：新增 `easterLongBus.ts` 总线（统一互斥锁 `busyUntilMs`，播放期间点击不再叠加长动画但小点阵仍可叠加；纯随机 `floor(random()*5)` 使 `0~4` 每套概率严格均等 20%）与 `LongEasterScenes.vue`（独立点阵画布、预渲染圆点色板精灵、4 波随机方向湍流置换位移场 + 空间错峰 `smoothstep` 渐显与渐隐），每套总时长均在 4s~9s：
  - 1 号「海边落日」（8.5s）：全幅构图，地平线按 `.composer-card` 顶边动态计算位于输入框上方；上方为靛紫到珊瑚橙晚霞、椭圆日盘与缓移云霞，下方为波浪海面（含随水波闪烁的金色落日倒影光路）与下方海岸沙洲（带潮起潮落白色浪花线），湍流置换令云霞与海雾流动。
  - 2 号「星环行星与星轨」（7.5s）：全屏星云湍流色雾 + 闪烁星群 + 斜向椭圆光环气态行星（兰伯特定光照+气带条纹，光环分后半圈/前半圈前后遮挡分层绘制，光带沿环流转）+ 环绕星轨圆点沿同心轨道缓慢公转。
  - 3 号「极光雪岭」（7.0s）：全屏上部多层青绿蓝紫极光幕（光帘包络+垂直光线条纹随时间流动变色，湍流摆动）与星空，中下部远近双层雪山山脊（雪顶亮冰色+山体深蓝分层），底部冰原雪地倒映流动极光色光。
  - 4 号「深海荧光水母」（6.5s）：全屏深海湍流暗流点阵与上升气泡流，3 只不同大小荧光水母（径向粉紫到青蓝发光伞盖带呼吸节律缩放与扇形摆边，每只 6~9 条点链触手按行波正弦扭动，尖端湍流幅度更大）游动。
  - 加上原 0 号月亮（5.0s），五套时长分别为 `[5.0, 8.5, 7.5, 7.0, 6.5]` 秒，触发时每套概率均为 `1/5 = 20%`。

## v2.6 更新说明 · versionCode 47 修订

- **修复桌宠未主动关闭却自行消失的问题（多层保活自愈）**：
  - 根因：无障碍服务重绑/短暂解绑（`onUnbind`/`onServiceStopped`）时原代码主动 `stopPetManagerLoop()` 并 `hideOverlayOnMain()`；且系统移除 `TYPE_ACCESSIBILITY_OVERLAY` 窗口时 `viewAdded` 仍可能残留 `true`，`petManagerTickOnMain` 首行 `if (!viewAdded) return` 直接返回导致永远无法重新挂载；`updateViewLayout`/`addView` 异常后也没有自动重试机制。
  - 修复：`petManagerTickOnMain` 顶部加入常驻看门狗（只要 `petEnabledFlag` 且 `SharedPreferences.pet_enabled` 仍为 true，检测到 `rootView.parent == null`/`!isAttachedToWindow`/`viewAdded=false` 立即限流调用 `showOverlayOnMain` 重挂载并重启 `startAnims`）；给 `rootView` 加 `OnAttachStateChangeListener`，非预期 detach 时立即同步 `viewAdded=false` 并触发一次检测；`onServiceStopped` 在用户仍开启桌宠时不再隐藏悬浮窗、不停管理循环，改为保持循环运行并重新 `showOverlayOnMain`（注：v2.7 时期曾在无障碍断开瞬间自动回退 `TYPE_APPLICATION_OVERLAY`；v3.1 安全重构后已取消该回退拆建行为，断开期间不拆建悬浮窗、不清除用户未主动关闭的桌宠标记，详见 v3.1 更新说明）；`showOverlayOnMain` 改用 `removeViewImmediate` 安全移除、`parent == null` 才 `addView`、`viewAdded` 按真实 `parent` 状态回写、悬浮窗权限缺失时安全延后；新增非贴边非键盘状态下的屏幕内边界看门狗（球体意外越出可视范围自动平滑拉回屏内）。只有用户主动关闭桌宠开关（`pet_enabled=false`）才会隐藏并停止循环。
- **主页空白点击新增 1 秒小点阵扩散渐隐特效（可叠加、不干扰月亮特效）**：`MoonCodeEasterEgg.vue` 新增独立的 `miniBursts` 数组、独立 `<canvas class="mini-burst-canvas">`（`pointer-events: none`）与独立 rAF 循环。在判定为有效主页空白点击（沿用月亮特效原 `isHomeBlankTarget`、移动距离 ≤12px、时长 ≤900ms、无弹窗条件）时**每次点击都**生成一个独立的 18~34 个蓝系渐变圆点实例（内外两圈点阵环，最大扩散半径约 32~78 CSS px 小范围），1.000 秒内按 easeOut 扩散并逐渐透明渐隐至 0 后自动销毁并停止空闲循环；多次快速点击各自独立并存（可叠加）。月亮特效 `spawnMoon` 条件与原逻辑不变（未在播时仍照常生成月亮，播放中月亮继续完整播放不被打断或重置），小点阵始终叠加播放且完全不影响月亮动画。

## v2.6 更新说明 · versionCode 46 修订

- **思考强度后缀恢复蓝色字体**：在保留 v45 胶囊背景透明无高亮、`Never Ask` 与模型名正文色的基础上，单独把 `.model-pill .think-suffix`（`· High` 等思考强度后缀）恢复为主题蓝色 `var(--color-accent) !important`（在 `style.css` 与 `phantom-theme.css` 末尾追加高优先级规则覆盖正文色规则），其余胶囊样式不变。
- **幻面权限/模型选项卡片提高不透明度**：实测幻面下 `.perm-dropdown` 与 `.model-dropdown` 背景均为 `rgba(14,20,34,0.62)`（透出约 38% 背景）。在 `phantom-theme.css` 末尾以更高优先级规则（`html[data-color-scheme="phantom"] .ui-menu.perm-dropdown` / `.mqm.model-dropdown` 等）将背景统一提升为 `rgba(14, 20, 34, 0.92)`（92% 不透明、仅透约 8% 背景），保留 `blur(32px) saturate(185%)` 毛玻璃模糊与原边框/圆角/阴影不变。

## v2.6 更新说明 · versionCode 45 修订

- **权限胶囊与模型胶囊去高亮、颜色与输入框一致**：`.composer-card` 内 `.perm-pill` 与 `.model-pill`（含 `.perm-manual/.perm-yolo/.perm-auto` 各权限态）背景改为 `transparent`（直接透出输入框自身的毛玻璃底色，避免两层半透明底色叠加更深），去除胶囊边框（`border-color: transparent`）、`box-shadow`、`backdrop-filter` 以及 `::after` hover 高亮遮罩（`display:none`），`:hover/.open/:active` 也保持透明无高亮；文字与盾牌图标颜色统一为输入框正文色（`Never Ask` 不再红色高亮、`· High` 不再蓝色高亮，下拉小箭头用柔和弱色），在 `style.css`（通用 `var(--color-text)`）与 `phantom-theme.css`（`rgba(242,247,255,0.92)`，与幻面 `.composer-card .ProseMirror` 文字色完全一致）双层覆盖。保留 `36px` 等高对齐与点击弹菜单功能不变。

## v2.6 更新说明 · versionCode 44 修订

- **修复模型选择框一点「搜索模型」就退出**：实测事件链为点击搜索框 → 输入框正常 `focusin` → 软键盘弹出触发 `visualViewport`/`window` `resize`（`vvH 842→530`）→ `Composer.vue` 的 `onViewportResize` 执行 `if (!isMobile.value) closeDropdown()`（本 App 渲染官方桌面分支，`isMobile` 为 `false`）把菜单连同搜索输入框卸载 → 输入框失焦、键盘又自动缩回。修复：安卓原生壳（`window.KimiAndroid` 存在）下视口尺寸变化不再关闭模型菜单，改为调用 `updateModelMenuPosition()` 并刷新 `webModelMenuMaxHeight` 及下拉根节点的 `max-height`（inline `!important`），让菜单自适应悬在键盘上方、底部搜索框保持可见可输入；非安卓环境保持原逻辑不变。
- **「月之幻面」绿色光效占比调小、以蓝色为主**：`cGreen(0.26,0.82,0.50)`、`cTeal(0.24,0.76,0.58)` 用于局部极光点缀，绿色混入权重由原先的连续 `0.5±0.62` 正弦改为稀疏门控 `smoothstep(0.62, 0.96, gWave0)` 与 `smoothstep(0.68, 0.98, gWave1)`，最大混入系数由 `0.82/0.78` 降为 `0.65/0.55`（平均绿混入权重降至约 6~9%，大部分光带为蓝/天青/靛蓝，局部偶现绿色极光带）。
- **小精灵气泡贴近本体**：原 `mascotView`（`98dp` 高）内球体圆心居中，球面上方自带约 68px 透明留白，加上气泡槽底间距使气泡底边离球面约 78px；现给气泡 `translationY = 20dp` 向下视觉平移（布局槽高度 `28dp + 4dp` 不变、`geometryOffsets` 与球心屏幕位置完全不变、触控矩阵自动包含平移保证气泡仍可点击），气泡底边到球面净间距缩至约 26px（约 10dp），且不与左上琥珀点重叠。
- **「月之幻面」背景亮度再降低 20%**：着色器光效系数 `light = col * softI * 0.77` 改为 `0.616`（`0.77 × 0.8`，精确降低 20%），背景基底 `#050508` 与流速 `u_time * 2.1` 不变；2D 兜底光斑 alpha 同步乘 `0.8`（`0.24→0.192`、`0.22→0.176`、`0.20→0.16`）。真机 GPU 48 小时抽样蓝主导版 meanB 稳定于 25~58、无漂移。
- **输入框边缘发光亮度降低 50%**：`phantom-theme.css` 中 `.composer-card` 常态外发光 `rgba(99,102,241,0.10)` 降为 `0.05`；`:focus-within` 聚焦蓝边框 `rgba(110,175,255,0.46)` 降为 `0.23`、3px 外环 `rgba(56,189,248,0.10)` 降为 `0.05`、外光晕 `rgba(99,132,255,0.26)` 降为 `0.13`（发光项 alpha 全部精确减半，纯黑投影与毛玻璃模糊保持不变）。

## v2.6 更新说明 · versionCode 43 修订

- **生气多阶段变色与动作（含实测验证）**：小精灵连续快速点击（2 秒窗口内第 3 次起生气，第 6 次起暴怒）后按 `蓝 → 紫 → 紫红 → 红` 变化，停止连续点击满 **3.0 秒**后按逆序 `红 → 紫红 → 紫 → 蓝` 恢复。整体采用归一化 Logistic S 曲线相位，全身色带同时起步、头部队列速度系数更高（`speedScale = 1.22 - 0.22*py`），并保留普通状态的高光 `sheenShader`、底部反光 `bottomShader` 与描边明暗光影（非平涂纯色）。
- **修复桌宠四大后台/阶段功能不触发或残留的问题**：
  - 根因一：`ensurePetManagerLoop` 原写法先置 `petManagerRunning = true` 再判 `currentAppContext ?: return`，首次 context 为空时直接把循环永久锁死；现改为幂等自愈重启（清空旧回调再投递），且 `petManagerRunnable` 用 `try/catch/finally` 保证单次异常不会杀死循环。
  - 根因二：`accessibility_service_config.xml` 事件类型未包含 `typeWindowsChanged`，键盘收起时收不到窗口变化回调；历史版本曾使用 `typeWindowsChanged` + 800ms 主线程周期巡检；该主线程同步读窗口方案后经证实会引发 5 秒 ANR 级卡顿，已在 v3.1 彻底改为独立后台 HandlerThread 低负载异步采样 + 投递前原子防重入，主线程只读 `@Volatile` 内存缓存（详见 v3.1 更新说明）。
  - 根因三：气泡显隐用 `View.GONE` 改高度且每次 `root.removeAllViews()` 重挂载子视图，导致 `MascotView` 帧动画反复重启、球心瞬时偏移。改为固定 `28dp + 4dp` 槽位高度、`View.INVISIBLE` 占位隐藏，`refreshBubbleOnMain` 只改文字与可见性、不再重排子视图；`addOverlayChildrenInOrder` 在顺序未变时直接返回不 `removeAllViews`；「完成啦」气泡在庆祝结束（1.65s）后正常收起，不再残留数秒。悬浮窗 flags 增加 `FLAG_LAYOUT_NO_LIMITS` 并去掉每 800ms 对贴边位置的重复强拉，确保 5 分钟闲置贴边只露半张脸、点露出半脸或任务完成/来审批可弹出。
  - 新增纯读取测试辅助桥 `KimiAndroid.petLogRects()`（仅触发 `logButtonRects`，不重置动画或位置）。
  - 坐标计算改为纯几何模型：`geometryOffsets()` 按固定气泡槽（`28dp + 4dp`）与吉祥物尺寸由 `WindowManager.LayoutParams`（`lp.x/lp.y`）推算球心屏幕坐标和相对偏移，`currentBallCenterOnMain`、`moveBallCenterToOnMain`、`withBallPosPreservedOnMain`、`logButtonRects` 统一使用，不再依赖异步 `updateViewLayout` 下滞后的 `getLocationOnScreen` 回读，也去掉手动 `root.layout`；`enterPeekOnMain` 移除直接写 `View.GONE` 的代码，气泡显隐统一走 `INVISIBLE` 占位，根治贴边 Y 偏移 83px 与键盘位置漂移。
  - 后台触点观测改为纯被动模式（`KimiAccessibilityService`）：移除强制 `FLAG_REQUEST_TOUCH_EXPLORATION_MODE` 与 `requestDelegating()` 触点移交，改用 `FLAG_SEND_MOTION_EVENTS` + `SOURCE_TOUCHSCREEN`，不再打开系统全局触摸探索（`TouchExplorer`）或劫持用户/注入触控，同时仍能通过 `TouchInteractionController` 回调在 App 后台收到真实触点屏幕坐标（`PET_EXT_TAP` 实测误差 1px）并驱动小精灵视线跟随。
- **设置页 5 个桌宠开关统一移到右侧**：`SettingsDialog.vue` 末尾新增高优先级样式覆盖移动端 `.row` 的 `flex-direction: column`，5 个 `.pet-toggle-row` 统一 `flex-direction: row; align-items: center; justify-content: space-between`，文字左对齐占主宽、`.ui-switch` 靠右对齐。
- **主页权限胶囊与模型胶囊等高**：`style.css` 全局统一移动端 `.perm-pill` 与 `.model-pill` 高度为 `36px`、垂直内边距清零（原权限胶囊在触屏媒体查询下被拉到 `--touch-target-min` 44px，模型胶囊为 36px），浅色与月之幻面主题均一致等高且垂直居中。
- **「月之幻面」背景加入绿色极光感并提速 40%**：`PhantomAuroraBackground.vue` 在原有 `cBlue / cAzure / cIndigo` 基础上加入翡翠绿 `cGreen(0.24, 0.80, 0.52)` 与青绿 `cTeal(0.20, 0.76, 0.64)`（亮度量级与原蓝相近），按各光带独立空间权重归一化加权混色，形成绿青与蓝靛交织的极光幕；流速系数由 `u_time * 1.5` 提升到 `u_time * 2.1`（在当前流速上再提高 40%）；亮度压缩公式与 `1.10` 饱和度保持不变（真机 GPU 48 小时 `u_time` 抽样 meanB 稳定于 29~69，无累积变亮）。2D 兜底背景同步改为绿青/蓝色系。

## v2.6 更新说明（新增「月之幻面」主题 + 主页金属 Coder）

- **外观新增第 4 款主题「月之幻面」**（英文 `Moon phantom`，`ColorScheme = 'phantom'`，`localStorage['kimi-web.color-scheme'] = 'phantom'`，`html[data-color-scheme="phantom"]`）：
  - `useAppearance.ts` 扩展枚举与持久化、`meta[name="theme-color"]` 置 `#050508`；`useIsDark.ts` 将 `phantom` 视为暗色；`app-ui/style.css` 独立 `html[data-color-scheme="dark"] {` 选择器同步包含 `phantom`；`SettingsDialog.vue` 外观分段控件新增「月之幻面」选项（`.theme-scheme-seg` 紧凑排版适配手机一行 4 项），`MobileSettingsSheet.vue` 同步支持；`browser-control.ts`/`browser-overlay.ts` 跨标签存储同步支持 `phantom`。
  - **WebGL 域扭曲湍流光效背景**（`PhantomAuroraBackground.vue`，仅 `phantom` 挂载并 Teleport 到 `body`，`z-index: -1` 位于 `body` 画布背景之上、所有应用内容之下，绝不遮挡 App 界面）：
    - 纯黑 `#050508` 深空底色，使用 GLSL 双层域扭曲分形噪声（`domain warping` + 时变连续平移漂移 + 大尺度迁移场 `migration`），使柔雾光流位置持续流动变化、光团跨屏迁移而不是停留在原地往复小幅摆动。
    - **低亮度、低饱和度柔和调色**：冷青灰、柔和长春花蓝紫、低饱和雾紫玫瑰与极轻暖灰，显式色度压缩（与亮度灰度按 `0.70` 混合），柔光强度包络压低峰值亮度并配合暗角与抖动抗色带，避免霓虹过亮过艳；画布按 50% 分辨率渲染（四倍省片元着色开销）并由 CSS `blur(14px)` 额外柔化，整体模糊无锯齿硬线，约 30fps 节流绘制兼顾流畅与省电；支持 `webglcontextlost` 恢复与不可用时 Canvas 2D 低饱和流光兜底，退出主题或组件卸载时主动 `loseContext()` 释放 GPU 资源。
  - **全量低透明度毛玻璃与高光描边**（`phantom-theme.css` 于 `main.ts` 在 `style.css` 之后导入）：输入卡片 `.composer-card`（`rgba(15,20,34,0.40)` + `blur(30px) saturate(175%)` + 聚焦青蓝辉光）、分段选项卡 `.ui-seg`/`.ui-seg__item.is-on`（磨砂轨道 + 发光激活胶囊）、文件选项卡 `.ptb-tab`、后台胶囊 `.ui-pill`、模型/权限胶囊 `.model-pill`/`.perm-pill`、所有输入控件（`input`/`textarea`/`select`/`.mm-input` 毛玻璃填充与聚焦光边）、用户气泡 `.u-bub`、模型菜单 `.mqm`、下拉菜单 `.ui-menu`、弹窗 `.ui-dialog`/`.settings-dialog`、侧栏 `.side` 与遮罩、预览面板、后台工作面板 `.dock-work-panel`、顶栏 `.chat-header`；首页字标白色微光；发送按钮青蓝→靛紫→洋红极光渐变；按钮/胶囊统一弹簧曲线 `cubic-bezier(0.34, 1.56, 0.64, 1)` 与按下回弹 `scale(0.95)`。
  - **系统栏纯黑无缝**：`MainActivity` 系统栏轮询读取页面精确背景 RGB，同步设置 `window.statusBarColor`、`navigationBarColor`、`webView` 背景与 Compose 外层背景（月之幻面为 `#050508` 纯黑）。
- **主页 `Coder` 蓝色液态流光效果**（`KimiCodeWordmark.vue` 新增 `metal` 属性，仅主页传入启用，其余字标保持原样）：
  - 两侧品牌蓝尖括号不变，仅 `Coder` 文本渲染为三层**纯蓝色系**液态渐变叠加：底层深宝蓝/钴蓝/天蓝/冰蓝多色标反射渐变（`spreadMethod="reflect"`，慢速正弦起伏，周期约 35–80 秒）；中层柔和冰蓝窄高光带（`spreadMethod="repeat"` 无缝平移，约 28 秒掠过一轮，无彩虹杂色、非白银金属）；顶层冰蓝高光点（触摸/鼠标接近时慢速跟随，空闲慢速漂移，整体流速放慢约 4–5 倍）。rAF 约 35fps 节流，`IntersectionObserver` 离屏暂停。
  - 「月之幻面」WebGL 域扭曲流光同步调为**蓝青月光/靛蓝紫低饱和配色 + 清晰可见的柔和亮度**（色彩浓度与柔和亮度均衡，低饱和不灰蒙、不霓虹刺眼），持续跨屏流动。
- **顶栏详情图标位置微调**：抽屉模式 `.chat-header` 右内边距由 `4px` 调至 `12px`，详情滑块图标不再紧贴屏幕最右边缘、稍向左移。
- **2.6 细节微调**：缩小 `Coder` 五个字母之间的明暗/材质差（收窄蓝色色标对比、加宽渐变跨度覆盖全部 5 字、柔化放大高光点半径），流动速度提高 50%（频率与扫掠速度均乘 1.5）；「月之幻面」背景光在降 10% 基础上再降 15%（shader 光强系数 `0.9 → 0.765`，黑底 `#050508` 不变）；外观「月之幻面」项前新增注册的极光图标 `aurora`（`AuroraIcon.vue` + `ICONS` 注册）。
- **桌宠光环微增透明度**：蓝球外圈彩色光环 `haloPaint.alpha` 基准由 `94±8` 调为 `80±7`（更透约 15%），外圈细描边 alpha 由 `46` 调为 `40`，蓝球本体保持不变。
- **桌宠生气眼神与纯动作点击反馈**：详见上文点击描述更新；眼型使用单条 Path 插值（圆角半径、高度、斜角随 `angryMix` 平滑形变，无叠影），角度与尺寸按官方视频逐帧量取（顶边内斜约 6% 眼高、半高约为正常眼高 0.58 倍、底角半径 0.45 眼宽）。
- **小精灵操作手机时右上角蓝色小圆点**：`PhoneControlOverlay` 维护 `activeToolCount`（`AndroidMcpServer` 修正 `android_batch` 内部重复 `markToolStart` 导致计数泄漏的问题，外层 `executeTool` 统一 try/finally 配对），结合 `phoneActiveUntil` 与 `paused` 判定 `isOperatingPhoneNow()`；为 true 时在蓝球右上角画白边亮蓝圆点（圆心 `(0.80r, -0.80r)`、半径 `0.20r`、白色外圈 `1.1dp`），状态切换打 `PET_DOT` 日志。
- **开启桌宠时终止手机操作不退出小精灵**：`terminateControl` 读取 `isPetEnabled`，为 true 时不再 `hideOverlayOnMain`，而是清零 `phoneActiveUntil`/`activeToolCount`、取消会话终止状态后保持蓝球原位显示并收起面板，同时用 `lastToolStartAt > terminateStamp` 因果判断保护：终止前启动的长工具即使在终止数秒后才收尾，也不会重新延长 `phoneActiveUntil` 或点亮蓝点/手机模式。
- **点阵月亮彩蛋湍流随机方向与蓝系渐变**（`MoonCodeEasterEgg.vue`）：
  - **湍流方向每次随机**：每次触发生成独立随机主流向角 `flowAngle` 与围绕其随机分布的 4 组谐波波矢方向、频率缩放、初相位与慢角频率扰动；湍流采样坐标随时间沿 `(flowX, flowY)` 方向平流漂移（速度 `0.34~0.58r/s`），因此浓淡/大小湍流斑块的流动方向与花纹朝向每次都不同（圆点网格坐标仍固定不漂移，保留原尺寸与防重叠约束）。
  - **浅蓝↔深蓝渐变配色**：单色 sprite 改为 64 级连续蓝色板预渲染离屏 sprite（零逐帧渐变分配，开销不变）。颜色同时由湍流密度 `m` 与每次随机的空间渐变方向 `gLin` 混合映射：色板沿纯蓝→天蓝色相分布（R/B 比随明度上升、G/B 不过高以免滑向青色）：浅色底色板从深宝蓝 `#092A98` 经 `#0E4ECE`/`#1876E8`/`#289AF2` 过渡到更深一度的浅蓝 `#3EB2F8`（按用户最新要求浅端由 `#86D2FF` 加深至 `#3EB2F8`）；深色底从 `#0C32AA` 过渡到浅蓝 `#5CC6FF`。对密度 `m` 与颜色映射 `colorT` 施加 `smoothstep` 对比拉伸，使深蓝（`colorT<0.22`）与浅蓝（`colorT>0.75`）区域各稳定占约 25~30% 且中间平滑过渡，点径差同步拉开。湍流权重 `wT` 提至 `0.72~0.84` 主导点径与色彩分布，使每次随机流向在花纹朝向与蓝系色块分布上都肉眼可辨。点径仍由密度驱动。
- **桌宠彩色光圈外半径按 `A + 0.6(B-A)` 缩小**：本体半径 `A = r`，原光圈外半径 `B = 1.135r`，新外半径取 `1.081r`（`r + 0.6*(1.135r - r)`），外轮廓三组谐波形变幅度同步乘 0.6（`0.011/0.007/0.004 → 0.0066/0.0042/0.0024`）；内边界仍为 `0.55r`（收在不透明球体下方，保持无白缝），外边界细描边随外圈同步内收。
- **「月之幻面」背景亮度稳定化与修复随停留时间变亮**（`PhantomAuroraBackground.vue`）：
  - 根因：旧 shader 的 `sin(dot)*43758` 哈希输入坐标随 `u_time` 线性无限增长，长时间停留后浮点精度下降导致噪声均值漂移；同时 `smoothstep(0.26, 0.84, f*0.58+migration*0.62)` 阈值过低，域扭曲场在部分时段相关性叠加使全屏 85~95% 区域同时落入高亮区间（真机实测 `u_time=20~30s` 时 mean RGB 达 `(43,75,107)`、94% 像素 B>60，对应图一图二泛蓝；而 `t=0/90s` 仅 `(17,24,38)`/`(11,14,23)`）。此外 `watch(immediate)` 与 `onMounted` 双重触发 `startEngine()`，第二次启动对同一 canvas 调用 `loseContext()` 销毁刚建好的 WebGL 上下文，存在上下文丢失/恢复异常隐患。
  - 修复：① 哈希换成无 `sin` 的 Hoskins `fract` 哈希，并对 `noise` 晶格整数索引做 `mod(i, 256.0)` 周期包裹（可见屏幕跨度远小于周期、无可见平铺重复，哈希输入永久限定在有界高精度区间，任何停留时长下分布严格平稳不漂移）；② 光效改为两条反相主光带（保证始终在画面内上下分离、反相错峰移动）+ 一条缓慢扫掠的辅助光带，叠加湍流域扭曲与幕帘竖向流光纹理、「窄核+宽晕」双层高斯截面；③ 对**标量光强**做 `sumI/(1+0.95*sumI)` 压缩（不对 RGB 分通道压缩以免去饱和变灰），光色保持 `R:G:B≈0.40:0.62:1.0` 纯蓝比例，峰值被数学上限约束（`maxB` 实测稳定 `87~115`，全时段 `meanB` 稳定在 `38~62`，贴合图三 `meanRGB(24,35,55)` 水准、不达到图一图二的 133 均值）；④ 单入口 `nextTick` 启动消除双启动，移除 `loseContext()` 改为显式释放 GL 资源，`contextrestored` 时安全重建，页面隐藏时暂停 shader 时间累积（切后台再回来不跳变）。2D 兜底每帧 `source-over` 重铺纯黑底（无叠加积累）保持不变。
- **极光图标重绘**：移除旧细线叠小竖线的 `AuroraIcon.vue`，按官方 `kimi` 图标集规范（实心 `currentColor`、与 `light-mode`/`dark-mode`/`follow-system` 同套视觉粗细）新建 `packages/app-ui/src/icons/kimi/aurora.svg`——两条渐变粗细的极光丝带主弧配一颗四角星芒，`icons.ts` 改为 `~icons/kimi/aurora` 与 `?raw` 标准导入。
- **侧边栏抽屉真实弹簧动效与流畅度优化**（`App.vue`）：
  - 由固定 `0.28s` CSS ease-out 改为基于 `requestAnimationFrame` 的物理弹簧积分器（半隐式欧拉 240Hz 子步积分，刚度 `k=430`、阻尼 `c=26`，阻尼比约 `0.63`，过冲约 8%）：打开时滑过终点轻微回弹再落位，收起时弹性收拢回缩；支持中途反向打断且保留当前位置与速度（无跳变）；直接写 DOM `translate3d` 与遮罩 `opacity` 不触发 Vue 整树重渲染，遮罩在收起弹簧完全落定后才卸载。起始/结束位置精确对齐 CSS `-106%` 与 `0`，落定时清内联样式零跳变；`prefers-reduced-motion` 下直接到位。
  - 流畅度优化（实测模拟器帧间隔 p90 从 211ms 降下来）：运动全程临时关闭侧栏 `backdrop-filter`（幻面主题运动时临时用 `rgba(11,16,28,0.94)` 高不透明底色，落定后 `removeProperty` 恢复原毛玻璃与透明色，运动中肉眼对模糊半径不敏感）；动画期间缓存 DOM 引用与 `closedPx` 宽度，每帧只写 `style.transform`/`opacity` 不读布局、零强制同步重排；`dt` 上限放宽至 `120ms` 配合 240Hz 子步积分，保证偶发慢帧下弹簧墙钟时长仍稳定在约 0.45s。
- **「月之幻面」设置弹窗降低透底与背景流速/亮度/饱和度调整**：
  - 设置弹窗全屏底背景由 `rgba(14,20,34,0.68)` 提高到 `rgba(13,18,30,0.92)`（`blur(28px)`），`.setting-card` 由半透明变量改为 `rgba(22,29,46,0.85)`，解决首页 `KIMI Coder`、模型胶囊等文字透过弹窗与「启用桌宠/语言」文字重叠的问题；保留极淡磨砂光感。普通确认弹窗 `.ui-dialog` 底透明度由 `0.68` 小幅提至 `0.76`。
  - 「月之幻面」shader 时间系数 `t = u_time * 1.5`（全部漂移与摆荡流速精确提高 50%），光强系数 `0.70 → 0.77`（光效亮度精确 +10%，黑底不变），色彩经亮度守恒饱和度因子 `1.10`（饱和度 +10%）。
- **抽屉左边缘零露缝修复 + 点阵月亮 5s / 70% 不透明度**：
  - 抽屉弹簧位移 `tx` 恒限制 `≤ 0`（打开过冲不再向右拉离屏幕左边缘，左边缘始终贴合屏幕 x=0 不露缝）；原正向过冲量转化为以左边缘为支点（`transform-origin: 0 50%`）的轻微弹性横向伸展 `scaleX`（峰值约 1.026）阻尼回弹，落定后恢复内联样式为 `0` 零跳变。
  - `MoonCodeEasterEgg.vue` 动画总时长由 3.6s 延长至精确 `5.0s`（`TOTAL_SECONDS = 5`、`FADE_START_SECONDS = 3.9`，逐点随机消散 `outDelay 0~0.6s` + `outDur 0.3~0.5s` 使末点在 5.0s 准时归零；播放 5s 内防重播锁定保持有效）。主体圆点不透明度统一固定为 `0.70`（即用户要求的 30% 透明 / 70% 不透明），仅外圈柔和过渡与首尾淡入淡出乘平滑系数。
- **应用内点击桌宠不再触发界面重刷 + 光圈按 `A+1.2(B-A)` 调大 + 月亮浅端色加深 + 模型/弹卡弹簧动效**：
  - **应用内点桌宠不刷新**：`MainActivity` companion 维护 `@Volatile isInForeground`（`onResume` 置 true、`onPause` 置 false）。非手机操控态点击桌宠时若 `isInForeground=true` 仅播放小精灵动作（眨眼/轻微压扁或生气表情），不再 `startActivity` 重启 MainActivity，也不再触发 `onNewIntent`/`onResume`/`kickWebViewRedraw`，消除在 App 内点桌宠卡顿；在其它 App/桌面时点击仍正常拉起 KimiCoder。日志 `PET_TAP_FOREGROUND_ONLY` / `PET_TAP_SKIP_RELAUNCH` / `PET_TAP_RELAUNCH`。
  - **光圈半径按 `A+1.2(B-A)`**：以刚交付版的 `B = 1.081r`（本体 `A = r`）为基准，`B' = r + 1.2*(1.081r - r) = 1.0972r`，外轮廓谐波振幅同步乘 1.2（`0.00792/0.00504/0.00288`），内边界仍 `0.55r` 无白缝。
  - **点阵月亮色域调整**：从原「浅蓝 `#86D2FF` → 深蓝 `#092A98`」改为「比刚才浅蓝更深一点的蓝 `#3EB2F8` → 深蓝 `#092A98`」（`LIGHT_STOPS` 改为 `62,178,248` → `9,42,152` 五档纯蓝系过渡；深色底 `LIGHT/DARK_STOPS` 同步略降浅端）。保持 5.0s 时长与 70% 主体不透明度。
  - **模型选项卡与二级页切换弹性动画**（`springCardTransition.ts` 新增共享弹簧驱动）：
    - `Composer.vue` 中 4 个 `ui-menu-pop` 弹卡（模型选择卡 `.model-dropdown`、权限卡 `.perm-dropdown`、上下文用量卡 `.ctx-card`、`+` 添加菜单 `.add-menu`）改为 `<Transition :css="false" @enter @leave>` 驱动真实物理弹簧（rAF + 240Hz 子步积分，内联 `!important` 写入 `transform`/`opacity`/`transition:none` 以覆盖移动端样式表的 `transform: none !important`）：打开 `scale 0.88 → 1` 带过冲回弹与位移回弹、透明度快入，关闭弹性收缩淡出，采用欠阻尼弹簧闭式解析解按真实墙钟时间求值（不受慢帧时间膨胀影响）。**幅度收窄版**（避免文字位移夸张）：打开缩放 `0.95→1`（仅 5%）与位移 `7px`（阻尼 `26`、时长 `0.52s`），关闭缩放 `6%` 与位移 `5px`（时长 `0.36s`）；二级页切换前进/返回位移收窄至 `11px / 10px`（阻尼 `27`、时长 `0.48s`，过冲小于 0.6px 几乎不来回甩文字），高度 FLIP 回弹夹紧在 `±4px` 内，落定/取消清理内联样式。
    - `ModelSelectMenu.vue` 移动端内嵌二级页切换（模型列表主卡 ↔ 上下文 `context` 卡 / 推理强度 `effort` 卡 / 供应商 `provider` 卡等）：新增 `cardPageKey` 监听（单批次合并防一帧多次重启动画），前进方向新面板从右侧 `+64px` 带弹簧过冲滑入，返回主卡方向主卡各内容块从左侧 `-56px` 同步弹簧滑入（共享同一积分曲线同步运动），同时外层卡片高度按 FLIP 弹簧插值过渡并临时 `overflow:hidden` 圆角裁切，落定后清除内联高度与裁切恢复 `height:auto`。`onUnmounted` 取消进行中的弹簧。
- **桌宠待机 / 点击 / 任务完成反馈动作扩展**（`PhoneControlOverlay.kt` `MascotView`，全部小幅度、无粒子波纹、保持蓝球胶囊眼画风）：
  - **待机小动作**（未暂停、未拖动、非生气、无交互 3.4s 后每 6~10s 随机挑一个与上次不同的 4 种 routine，眼神先行身体跟随、正弦 bell/sstep 平滑过渡）：① 好奇左右张望（视线左→中眨眼→右→中，身体随视线轻倾约 ±2.8° 微晃）；② 犯困小点头（眼睑平滑下垂半眯 ~50%，身体轻沉 ~1.6dp，再轻轻睁眼回神）；③ 轻伸懒腰（身体纵向柔和伸展约 5% 伴随眯眼与轻微抬头，放松回弹眨眼）；④ 歪头思考（头随眼往左/右轻歪约 ±5° 并微上视，中段双眨眼后归正）。所有叠加量均以指数平滑趋近目标，与用户操作/拖动/生气平滑衔接不打架。
  - **更多非生气点击动作**（保留 1.8s 内 ≥3 连点生气逻辑不变）：非生气点击在 4 种小动作中轮换且不与上一次重复——① 快速轻眨眼+轻压回弹（压扁收敛至 4.5%）；② 歪头看向一侧（头轻歪 ~6°、视线跟随轻偏 + 0.26s 补一次眨眼）；③ 微惊喜睁眼（眼睛轻睁大约 13% 伴随 ~4% 轻伸展与 ~1.5dp 小提身，随后眨眼放松）；④ 轻点两下小点头（轻微上下点头与柔压，末段眨眼）。
  - **任务完成动作反馈（前台/后台均生效）**：`App.vue` 全局监听所有会话的 `mainTurnActive` 或 `promptStore.inFlightBySession` 组成的忙碌集合，某会话从忙碌转为空闲且忙碌持续 ≥1.5s 时（2.2s 节流防抖）调用新增原生桥 `KimiAndroid.petTaskDone()` → `AndroidBridge.petTaskDone`（UI 线程）→ `PhoneControlOverlay.notifyTaskComplete`。未开启桌宠时忽略不打扰；已开启桌宠时无论 KimiCoder 在前台还是后台都保证小精灵悬浮显示并播放完成反馈：约 0.1s 轻微蓄力 → 两次小幅度轻跃（单次最高点约 2dp）+ 落地极轻柔压 + 短暂暖白弯月笑眼 `⌒ ⌒`（平滑淡入淡出，与胶囊眼互融）+ 现有光环轻微提亮（alpha `+14` 缓变，不新增任何粒子特效）→ 约 1.65s 平滑恢复常态。logcat 输出 `PET_TASK_DONE fg=...`、`PET_DONE_REACT start/end` 供验证。
- **桌宠分级生气变红（头先红后身红、3s 渐恢复）+ 速度驱动物理拖拽 + 后台全屏点击位置监测**：
  - **分级生气与多阶段 S 形曲线变色（蓝→紫→紫红→红，消气逆序，带光影）**：2.0s 内连点满 **3 次**先生气（原有微内斜半眯怒眼、蓝球不变）；继续连点满 **6 次**进入暴怒变色：取消旧版“从上到下扫过的均匀红色遮罩”，改为 **13 条纵向色带的球体明暗渐变色标**——全身所有色带在起始瞬间同时开始变化，但顶部到头部的速度系数为 `1.22` 线性过渡到底部 `1.0`（头部明显变得更快）；每色带进度经归一化 logistic **S 形曲线**（`k=8.5`，慢起→快变→缓落）映射，颜色在四组带明暗层次的球体配色间插值（蓝 `[#5E8AF7/#5386F7/#70A1F9]` → 紫 `[#7E5CF0/#7456EE/#9A7EF8]` → 紫红 `[#C646A4/#BC409C/#DE66BE]` → 红 `[#D43430/#E23C36/#F25E52]`），并继续叠加原有的 `sheenShader` 左上高光、`bottomShader` 底部反光与细边描边，任何阶段都保留普通蓝球那种球面光影明暗而非单色平涂。停止点击满 **3.0s** 后启动逆序 S 曲线恢复（红→紫红→紫→蓝，时长约 `1.15s`，怒眼同步缓开）。日志 `colorPhase` 写入 `OVLY_RECTS`，阶段事件 `PET_RED active/recover start`。
  - **拖拽物理形变重写**（`MascotView`）：速度测量改用 `System.nanoTime()` 精确差分（替代 `eventTime` 毫秒取整的 `coerceIn(4,80)` 毛刺源），以 45ms 时间常数指数低通滤波；手指停住超过 22ms 即按速率衰减速度（修复旧版静止按住仍有 5.5% 常值拉伸的不物理现象）。拉伸量由速度饱和函数 `0.26*(1-exp(-speedDp/520))` 驱动（**速度越快形变越大、静止趋近圆球**），拉伸方向取平滑速度单位向量，面积守恒 `kP=1/sqrt(kA)`；拖拽形变弹簧统一 `k=420,c=24`（松手欠阻尼弹性回摆），球心滞后量改为 `∝ 滤波速度*0.02s`（夹紧 `±14dp`）配合 `k=260,c=18` 欠阻尼跟随弹簧，松手回弹归位。`PET_DRAG end` 日志新增 `peakStretch` 与 `peakSpeedDp`。
  - **后台/跨 App 监测点击位置（官方 `TouchInteractionController` + 即时委托透传，API 34+）**：未使用 `setMotionEventSources`（AOSP 源码明确该路径的 `MotionEvent` 不会送回系统，即会拦截触屏），改用 `AccessibilityService.getTouchInteractionController` 官方自定义手势检测通道：XML 声明 `android:canRequestTouchExplorationMode="true"`，`onServiceConnected` 程序化开启 `FLAG_REQUEST_TOUCH_EXPLORATION_MODE`（并清除 `FLAG_SEND_MOTION_EVENTS`、`setMotionEventSources(0)` 避免通用拦截），注册 `TouchInteractionController.Callback`（`null` executor 在主线程回调）。每次触控交互开始（`ACTION_DOWN`）服务收到精确原始坐标 → 立即调 `PhoneControlOverlay.onScreenMotionObserved`（`lookAtScreenPoint` 让小精灵看向点击处）并在同一回调中同步 `requestDelegating()` 将本次交互委托回输入管线——AOSP `TouchExplorer.requestDelegating` 会 `sendDownForAllNotInjectedPointers` 给底层视图补发完整 `ACTION_DOWN`，后续 `MOVE/UP` 经 `handleMotionEventStateDelegating` 原样投递，因此底层 App 正常接收点击与滑动（KimiCoder 在后台/前台均生效；点桌宠自身触摸也照常透传）。延迟 700ms 重绑一次回调以保证异步 `resetServiceDetectsGestures` 后 `serviceDetectsGestures` 保持开启。`onStateChanged(STATE_CLEAR)` 释放外部视线保持便于小精灵约 0.4s 后自然回神。服务解绑/销毁时 `unregisterCallback` 移除回调；AOSP `updateTouchExplorationLocked` 在无服务请求触摸探索时自动将 `touch_exploration_enabled` 还原为 0（已实测解绑后变为 0）。日志 `PET_EXT_TAP x=.. y=.. fg=false`。注意 `adb shell input tap` 经 `injectInputEvent` 在 `InputFilter` 下游注入、不经过 `TouchExplorer`，实测改用 root `sendevent` 写 `/dev/input/event2` 内核多点触控事件（走 InputReader→InputFilter 与真手一致路径）验证：后台坐标 `x=220 y=1099 fg=false` / `x=859 y=520` 精确收到、眼神偏移跟随，点桌面 Gmail 图标照常启动 Gmail，连续滑动透传正常。
- **桌宠四大陪伴与效率功能**（`versionCode 42`）：
  - **后台审批 / 卡住提醒员**：`App.vue` 每 1.5s 检查 `approvalsStore`（`approvalsBySession`/`questionsBySession`）与全局会话忙碌/无进展状态：审批或提问持续 ≥3s 即触发 `approval`/`question` 提醒（过滤秒过的自动审批）；会话持续忙碌 ≥95s 且 `updatedAt` ≥90s 无更新则判为 `stuck` 疑似卡住。原生收到后蓝球左上角亮起呼吸**琥珀色圆点**（避开右上角已有的手机操作蓝点）、做小幅双轻跳求关注（之后每 25s 重复一次小提醒跳，每次最高点 ~1.7dp）并弹出可点击 sticky 小气泡（`等你审批`/`等你回答`/`有点卡住了`）；点击蓝球或点气泡会拉起 KimiCoder 并通过 `kimi-open-pet-session` 事件调 `client.openSessionLink(sessionId, 'deep_link')` 直接跳到该待处理会话（自动收起打开的设置弹窗）。待处理状态解除后琥珀点与气泡自动消失；有审批/卡住提醒时抑制自动贴边偷看。
  - **智能避让键盘与 5 分钟贴边偷看**：`KimiAccessibilityService` 在窗口变化事件时通知 + 原生 800ms 管理循环读取 `TYPE_INPUT_METHOD` 无障碍窗口 `boundsInScreen` 得到键盘顶沿高度；若蓝球底部遮挡键盘，自动平滑上移（~260ms）到键盘上方安全位置（首次避让记录原 Y，键盘收起后自动平滑飞回原位置）。连续 **5 分钟（300s）无任何交互**（点击/拖动/外部屏幕点击均刷新计时）且未暂停、非手机操控、无提醒时，小精灵悄悄滑向较近一侧屏幕边缘（650ms 平滑滑入，中心位于屏外 `0.04r` 处，露出约一半脸与一个完整眼睛）并**眼睛望向屏幕内侧“偷看”**（`peekNow` 时 `targetGx` 朝内偏移）；此时气泡收起、不显示多余杂物。任务完成、收到审批提醒、键盘弹出、进入手机操控或**用户点一下露出的半张脸/气泡**都会以 ~380ms 弹性滑回原位弹出。
  - **不同任务阶段的情绪表情**：`App.vue` 通过桥 `petMood(stage)` 推送任务状态，原生结合手机工具执行状态与审批提醒综合计算当前阶段：思考中（缓慢 ±3.2° 歪头、15% 轻眯专注眼、视线缓慢在上方游移）、执行工具/手机操作中（眼神微睁专注 + 视线实时跟随工具点击/滑动的屏幕坐标——在 `AndroidMcpServer` 的 `tap`/`long_press`/`swipe`/`input_text` 注入触点回调，小精灵看着“自己的手”在操作手机）、报错（`activeTurnError` 新错误触发 2.4s 微垂眼睑下垂眼 + 向下视线 + 轻微横向泄气小晃，伴随短暂“出点错啦”气泡后自动恢复）、等待审批提醒（专注微睁 + 视线轻扫 + 轻倾头寻找主人）。各阶段平滑指数混合不打架，思考/工具阶段抑制随机待机小动作以免表情冲突。
  - **极简状态小气泡**：`mascotColumn`（竖向 `LinearLayout`）承载 `TextView` 圆角白底小气泡（`maxLines=1`、圆角 13dp、浅蓝描边与阴影、11.5sp）位于蓝球正上方；窗口扩缩通过 `withBallPosPreservedOnMain` 同步测量布局并精确反推 `lp.x/lp.y` 与 `panel.translationY` 补偿，**保证蓝球屏幕中心像素级不动、侧边暂停/终止面板始终对齐球心**。气泡内容优先级：审批/卡住 sticky 提醒 > 完成时短暂“完成啦” > 短暂状态/工具气泡（思考时“思考中…”，手机工具操作时“点一下/长按/滑动/输入文字”），闲置超时自动收起且隐藏时为 `GONE`（不制造不可见吃触控区域）；气泡本身可点击执行对应动作。
  - **设置开关**：外观「启用桌宠」下方新增 4 个独立开关（审批/卡住提醒、键盘避让与贴边偷看、任务阶段情绪表情、极简状态小气泡），经 `AndroidBridge.getPetFeature/setPetFeature` 持久化到 `kimi_pet_prefs`，默认全部开启，切换立即生效（关闭提醒立即清提醒态、关闭气泡立即收起、关闭避让立即退出贴边/键盘避让）。
- **版本号**：`2.6`（`versionCode 42`）。

## v2.5 更新说明

- **干完活主动交付文件（不再等用户追问「做好了吗」）**：
  - 内置 MCP 服务（`AndroidMcpServer.kt`）新增 `deliver_file` 工具（免无障碍权限、不受桌宠操控暂停阻塞）：校验文件存在后复制一份到公共目录 `/storage/emulated/0/Download/KimiCoder交付/`，通过 `DeliveryNotifier` 在高优先级通知渠道 `kimi_file_delivery` 发送带文件名的系统通知（点击通知直接打开应用并预览该文件，`.apk` 等不可预览格式直接调起系统打开/安装），并向 WebView 派发交付事件。
  - 新增聊天内专属交付卡片：工具卡 `DeliverFileTool.vue` 注册进 `toolRegistry.ts`（匹配任何以 `deliver_file` 命名的工具调用），内嵌通用卡片组件 `DeliveredFileCard.vue`，展示文件名、大小、「已交付」状态与「打开预览 / 其他应用打开」按钮（APK 支持系统安装器打开，已补 `REQUEST_INSTALL_PACKAGES` 权限与 APK MIME）。`MainActivity` 在启动后延迟申请 Android 13+ `POST_NOTIFICATIONS` 运行时通知权限。
  - 自动兜底交付（应对模型只写了纯文本路径没调工具的情况，与截图场景一致）：`ChatPane.vue` 监听回合结束（`turnActive` 由 true 变 false）及进入已完成会话时，扫描最后一轮助手回复中的绝对/`file://`/反引号/链接里的常见交付文件路径（`apk/mp4/pdf/docx/zip/png/jpg/mp3` 等），过滤 `.git/node_modules` 等非交付路径后通过原生 `previewFileInfo` 校验文件真实存在且大小 > 0，对未交付过的新文件自动在消息流底部生成「已为你交付文件」卡片组并补发一条合并的系统通知（按 `sessionId + path + size` 去重，刷新/切换不重复轰炸）。
  - 系统提示词注入：启动本地引擎时在 `<kimiHome>/AGENTS.md` 写入带标记的托管规则块（保留用户其他自定义内容），要求模型凡产出交付物必须在结束前调用 `deliver_file` 交付、附 `file://` 可点击链接而非不可点击的反引号路径，并要求后台构建/渲染/评审任务未真正完成并核验产物前不得声称完成或静默停工（针对截图中残留的「后台 Bash」）。
- **会话置顶图标常显 + 置顶前询问确认**：
  - 根因：`SessionRow.vue` 的 `.pin-btn` 位于 `.act .ha` 悬浮按钮容器内，默认 `opacity: 0; visibility: hidden`，仅 `.se:hover` 才显示。触屏无鼠标悬停，导致置顶图标看不见却仍占位可点，引发误触。修复：安卓抽屉模式（`.app.drawer-mode`）下 `.ha` 常显（`opacity:1; visibility:visible`），隐藏其占位冲突的时间戳/徽标并给 `.act` 预留 58px 宽度，已置顶会话的图标用主题强调色高亮。
  - 确认弹窗：`usePinnedOrdering.ts` 中所有新置顶入口（行内置顶按钮、右键/长按菜单项、顶栏置顶按钮、拖拽置顶）统一在 `pinSession` 前调用官方 `useConfirmDialog().confirm` 弹出「置顶该对话？」确认框（含会话标题、「确认置顶 / 取消」，带双击防重入锁）；用户点「取消」不改变置顶状态，**取消置顶仍立即执行不弹窗**。已置顶项的排序移动不重复弹窗。
- **上下文长度按会话隔离（修复改一个窗口其他窗口跟着变）**：
  - 根因：`ModelSelectMenu.vue` 的 `chooseContextOption` 直接修改全局 `/api/v1/config` 里共享模型的 `maxContextSize`，所有绑定该模型别名的会话一起变化。
  - 修复：选择上下文大小时不再改基础模型条目，而是写入一个带内部标记的变体模型条目 `<baseAlias>__kc_ctx_<size>`（保留原 `provider`、`model`/`name`、API 地址、Key、能力与推理档位配置，仅覆盖 `maxContextSize` 与必要时的 `maxOutputSize`），并通过 `mpForContext.setModel(variantAlias)` 仅绑定到当前会话（新会话草稿页则只更新草稿模型），不碰全局默认模型。菜单的最近使用、供应商列表、搜索结果与键盘导航行全部过滤 `__kc_ctx_` 内部变体，不显示重复模型项；菜单「上下文」行与选中勾通过 `currentModel.maxContextSize` 正确读取当前会话变体的上下文大小。
- **版本号**：升级至 `2.5`（`versionCode 25`）。

## v2.4 更新说明

- **模型选择卡片宽度缩为原来的 75%**：移动端（≤820px）`ModelSelectMenu.vue` 菜单宽度由 `min(310px, 84vw)` 改为 `min(232px, 63vw)`（`310×0.75=232.5`，`84%×0.75=63%`），`max-width` 同步缩至 `63vw`；内嵌二级 flyout 自适应为 100% 卡片宽度。
- **修复「显示在其他应用的上层」列表找不到 KimiCoder**：根因为 `AndroidManifest.xml` 未声明 `SYSTEM_ALERT_WINDOW` 权限，系统设置只收录声明该权限的应用（应用标签本身已为 `KimiCoder`）。已在 Manifest 补上该权限，并在「手机与引擎」设置里的「悬浮窗显示权限」可直接跳转授权。已在 AOSP 模拟器实测：默认 `default`（未授权）状态下系统「显示在其他应用的上层」列表正常列出 `KimiCoder`（Not allowed），点入详情页打开 `Allow display over other apps` 开关后 appops 变为 `allow`（注意若用 adb 手动 `appops set allow` 强写 appops 记录会影响 AOSP 列表展示，非真实用户路径）。
- **用户消息气泡字体调小**：全局 `style.css` 中 `.u-bub, .u-bub .u-text` 字号改为 `calc(var(--content-font-size) - 2px)`，`App.vue` 非 scoped 样式再加 `.app .u-bub, .app .u-bub .u-text, .app .u-bub .u-text .composer-text` 的 `!important` 覆盖与 `padding: 8px 12px`（修正首版只改 `.u-bub` 外层导致内层 `.u-text` 仍被全局规则覆盖成 16px 的问题；助手回复 `.a-msg .msg` 字号保持原大小不变）。
- **优化切回应用白屏好几秒、点一下屏幕才显示的问题**：定位为 Chromium WebView 后台返回后硬件层首帧不主动重绘（DOM 已就绪但缺合成帧提交，触摸触发 invalidate 才画出来）以及 `WebViewContainer` 透明度动画在后台中断的隐患。修复：
  - `MainActivity` 新增统一的 `kickWebViewRedraw()`（150ms 去重），在 `onResume`、`onWindowFocusChanged(true)`、`onNewIntent` 时执行：调用 `webView.onResume()` + `resumeTimers()`、确保可见与 alpha=1、刷新硬件层 `setLayerType(LAYER_TYPE_HARDWARE)`、`invalidate`/`postInvalidateOnAnimation`，并注入双 `requestAnimationFrame` + 临时零位移 transform 的 JS 触发一次完整合成帧提交。
  - 移除 `WebViewContainer` 的 420ms alpha 淡入动画，固定 `alpha = 1f`，杜绝后台返回时动画中断导致容器透明。
- **修复点击「后台 Agent」不显示状态卡片与「置顶对话不显示」两个 bug**：经 live DOM 实测本 WebView 中裸 `vh` 单位计算为 `0px`，而 `.dock-work-panel` 的 `max-height: min(300px, 50vh)` 算出 `0px`、置顶列表 `.pinned-rows` 的 `max-height: 40vh` 也是 `0px`，内容被 `overflow: hidden/auto` 裁成 0 高度（头部正常显示、内容空白）。修复为像素变量：
  - `ChatDock.vue` `.dock-work-panel` 改为 `max-height: min(320px, calc(var(--app-height, 800px) * 0.45)); z-index: 2;`（状态卡片正常展开，含后台 Agent 标题、计数与子 Agent 卡片网格）。
  - `PinnedSessionList.vue` `.pinned-rows` 改为 `max-height: calc(var(--app-height, 800px) * 0.4)`，并在安卓端初始挂载时默认展开（纠正同步偏好里残留的 `sidebar.pinned_collapsed=true` 导致的右箭头折叠态；用户后续手动折叠仍正常记忆）。
  - 全仓扫描并替换所有未带 `var(--app-height)` 兜底的裸 `vh`/`dvh` 高度相关声明为 `var(--app-height, 800px)` 像素等价计算式（覆盖计划审批卡正文、工作区选择列表、Toast、菜单、加载层、API 弹窗边距等 30 余处），彻底消除该类 0 高度隐患。
- **详情按钮再往右靠齐**：`App.vue` 抽屉模式 `.chat-header` 右内边距由 `14px` 缩至 `4px`，并强制隐藏右侧 `.ch-toggles` 空容器，使会话详情（滑块）按钮紧贴右上角、垂直居中对齐顶栏。
- **修复「月之暗面」深色主题下顶部状态栏和底部导航栏仍为白色**：根因是主题 XML 写死白底、浅色状态栏图标，且外层 Compose 根容器背景固定白色并给 WebView 加了状态栏/导航栏内边距。现在 `MainActivity` 动态轮询 Web 端 `data-color-scheme` / `localStorage` 主题并在恢复时立即同步：深色模式下将状态栏、导航栏颜色设为 `#121212`、关闭 `isStatusBarContrastEnforced` / `isNavigationBarContrastEnforced`（消除 Android 10+ 默认白色对比遮罩）、关闭浅色图标外观、同步将 Compose 根背景与 WebView 背景设为 `#121212`；切回「月之亮面」浅色时恢复白底深色图标。
- **支持在应用内直接查看 PDF / Word / MP4 / PNG（含工作区外的手机存储文件）**：
  - 新增原生 `LocalFileServer.kt`（`127.0.0.1` 随机端口本地回环 HTTP 服务，随机 token 鉴权）：`/media` 提供 64KB 缓冲流式输出并完整支持 `Range: bytes=...` 206 断点区间响应（MP4 播放与进度拖动必备）；`/pdf-page` 使用系统 `android.graphics.pdf.PdfRenderer` 在后台线程把 PDF 逐页渲染为 JPEG 图片；`/pdf-info` 返回页数；`/docx-html` 用 `ZipFile` + `XmlPullParser` 解析 `word/document.xml` 生成带标题层级、粗斜体、换行与表格样式的 HTML。
  - `AndroidBridge` 新增 `previewFileInfo(path)` 与 `openExternalFile(path)`（配合新增 `FileProvider`），`useFilePreview.ts` 在安卓原生桥可用且文件属于 PDF/DOCX/Word/视频/图片时优先走原生预览描述，避免全量读入内存，也不再被 `outsideWorkspace` 拦截。
  - `FilePreview.vue`：安卓端 PDF 改用逐页 `<img>` 渲染（初始 5 页，可点击「加载更多」）替代 WebView 不支持的 `<iframe>` PDF；新增 `video` 类型通过 `<video controls playsinline>` 直接播放本地流；`.docx` 通过沙箱 iframe `srcdoc` 渲染 HTML；`.doc` 等旧格式与兜底分支均提供「用其他应用打开」按钮，不再空白。Markdown 预览流程保持不变。所有 `nativeMediaUrl` 等原生预览状态 `ref` 统一声明在 `<script setup>` 顶部、`contentKind`/`imageSrc` 之前，彻底避免图片分支在 setup 早期求值 `imageSrc` 时触发 `Cannot access 'xxx' before initialization`（TDZ）导致组件渲染失败变成空白页的问题（该问题已在模拟器上通过真实 `file://` 链接点击复现并抓栈确认后修复）。
- **侧栏底部精简**：删除底部「手机与引擎设置」滑块图标和「模型 / API」立方体图标，仅保留设置齿轮，并将设置齿轮按钮放大到 `36×36px`（图标 `22px`）、「KimiCoder」字样放大到 `16px / 600` 字重。
- **手机操作悬浮球「暂停 / 终止」按钮移到蓝球正左/正右紧挨同高度**：悬浮根布局改为水平 `CENTER_VERTICAL`，`MascotView` 圆心 `cy` 统一为 `h * 0.5f`（严格垂直居中）；面板在蓝球左侧（屏幕左侧空间不足时自动放到右侧），高度与蓝球中心严格对齐、间距仅 `2dp`；显隐面板通过调整窗口 `x` 偏移保持蓝球屏幕位置完全不跳动。
- **构建加速**：`vite.web.config.ts` 关闭 `reportCompressedSize`，避免每次构建对全量产物做 gzip 体积统计耗时数分钟。
