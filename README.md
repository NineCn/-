<div align="center">

# KimiCoder for Android

### 把 Kimi Code 装进口袋，让灵感随时落地

基于 [Kimi Code](https://github.com/MoonshotAI/kimi-code) 官方开源代码打造的 Android 本地 AI 编程助手

**当前版本：v3.2**　·　**平台：Android**　·　**作者：Nine · 中国南京理工大学**

[下载最新 APK](https://github.com/NineCn/KimiCoder-Android/releases/download/v3.2/KimiCoder-3.2.apk)　·　[查看 Release](https://github.com/NineCn/KimiCoder-Android/releases/tag/v3.2)　·　[联系作者](#作者与联系)

</div>

---

## 项目简介

**KimiCoder** 是一个面向 Android 手机的第三方社区改编项目。它基于月之暗面公开开源的 **Kimi Code** 代码，将官方 Agent 引擎与桌面端主界面组件适配到手机本地运行，让原本依赖桌面环境的 AI 编程体验，延伸到了随身携带的 Android 设备上。

项目并非简单的远程控制或网页封装：应用内置了经过 Android 适配的 Node.js 运行环境，在手机应用私有目录中启动官方 `agent-core-v2` 与 `kap-server` 引擎，再由 Android WebView 承载官方桌面界面，并通过原生桥接把文件系统、多媒体、无障碍屏幕操作等手机能力交给 Agent 使用。

你只需要在手机上填入自己的模型 API Key，就可以在通勤途中、课堂上、旅途中或任何灵感闪现的时刻，随时打开 KimiCoder，与 AI 一起阅读、编写和调试代码，处理文档，甚至让助手直接帮你操作手机。

> 让代码跟上想法，让工具真正属于你的口袋。

---

## 核心特色

### 01 · 官方 Agent 引擎，手机本地运行

- 基于官方开源仓库 `MoonshotAI/kimi-code`，保留官方 `agent-core-v2` Agent 引擎和 `kap-server` 服务。
- 引擎被打包为单文件 `server.mjs`，由内置的 Android 适配版 Node.js 在应用私有目录启动，仅监听本机回环地址。
- 内置 `bash`、`rg`、`fd`、`git` 等常用工具链，支持 `arm64-v8a` 与 `x86_64` 架构。
- 不是远程桌面，也不是把请求转发到开发者服务器：Agent 在你的手机上运行，数据直接与你选择的模型服务商交互。

### 02 · 熟悉的 Kimi Code，为手机重新打磨

- 在 Android WebView 中还原官方桌面端的主界面、会话列表、模型选择、工具调用卡片、代码块、Diff 与审批交互。
- 针对手机窄屏重新设计侧边栏抽屉、模型菜单、设置页面和输入区域，让核心操作适合触摸与单手使用。
- 适配 Android 返回键、软键盘避让与不同屏幕尺寸，拥有「月之亮面」「月之暗面」「月之幻面」三套主题。
- 保留并重绘了小鲸鱼吉祥物：桌面悬浮的蓝色果冻球可以拖动、眨眼、变换表情，还提供大 / 标准 / 小三档尺寸。

### 03 · 自带钥匙，自由选择模型

KimiCoder 采用 **BYOK（Bring Your Own Key，自带 API Key）** 模式，不要求登录 Kimi 账号，把模型选择权交给使用者：

- **内置多家常用服务预设：** Kimi、DeepSeek、MiniMax、通义千问、智谱 GLM、Seed（火山方舟）等，可在线拉取模型列表，也可手动填写模型 ID。
- **自定义厂商与 API：** 支持任意名称与服务地址，兼容 OpenAI、Anthropic 与 Kimi 原生协议；可自由填写 Base URL、API Key、上下文窗口，并按需标记思考能力、图片理解、视频理解等模型能力。
- **手机本地模型：** 可连接 MobiInfer、Tarkh、llama.cpp、Ollama 等本地推理服务，在离线或内网环境中探索完全本地化的 AI 编程体验（实际速度与效果取决于手机性能和服务配置）。
- 支持对已添加的供应商进行编辑、删除和模型切换，所有配置保存在手机应用私有目录。

### 04 · 不止会聊，还能在手机上动手

- **文件读写：** 在系统授权后，官方文件工具可以直接读写 `/storage/emulated/0/Documents`、`DCIM`、`Download` 等公共目录；工作区内置 `sdcard` 入口，方便直接定位手机文件。
- **多模态理解：** 支持通过系统文件选择器添加图片、视频或其他文件。当所选模型具备视觉能力时，可以把图片、视频内容交给模型理解。
- **屏幕理解与操作：** 开启无障碍服务后，内置的本地 MCP 工具让模型能够截屏、读取界面控件、点击、滑动、输入文字、按键以及启动应用；悬浮吉祥物会显示操控状态，并可随时暂停、继续或终止。
- **贴心可控：** 屏幕操作是按需开启的可选能力，不启用也不影响聊天与代码工作；受系统保护的敏感页面（如带 `FLAG_SECURE` 的金融页面）无法被截屏或读取。

### 05 · 有温度的细节与彩蛋

- 点击主页留白，可以随机触发点阵月亮、星盘星轨、极光月轮、海底水母、银河星空，以及 **9 秒全屏「慕夏金色幻想曲」艺术风景**。
- 桌面吉祥物拥有柔和的光环、果冻形变动画和多种表情，在思考、完成、审批提醒与手机操控时带来有生命感的陪伴。
- 在功能之上，保留一点属于个人的审美和浪漫：工具不仅可以高效，也可以让人愿意每天打开。

---

## v3.2 更新亮点

- **全面开放自定义厂家 / API：** 支持 OpenAI、Anthropic、Kimi 原生三种协议，可接 OpenRouter、硅基流动、自建网关或任何兼容服务；支持自定义地址、密钥、模型 ID，并可二次编辑已保存的供应商。
- **桌宠大小三档可调：** 新增「大 / 标准 / 小」三档尺寸，切换后位置保持稳定，重启仍保留设置。
- **慕夏全屏风景动画精修：** 以平滑的入场、光环涟漪与 9 秒全屏画面，带来更加丝滑的艺术彩蛋体验。
- **操控与输入体验继续加固：** 优化软键盘避让、无障碍操控稳定性与悬浮面板位置表现，让手机上的交互更跟手、更可靠。

---

## 下载与安装

### 最新版本

| 项目 | 信息 |
| --- | --- |
| 版本号 | v3.2（versionCode 54） |
| 安装包 | [KimiCoder-3.2.apk](https://github.com/NineCn/KimiCoder-Android/releases/download/v3.2/KimiCoder-3.2.apk) |
| 文件大小 | 135,052,957 字节（约 128.8 MiB） |
| 发布日期 | 2026-12-24 |
| SHA-256 | `20e18b5d3bcbf7d7bd0195e44bb438118203b3f0577672cfeb2c6deda095a827` |
| 源码归档 | [KimiCoder-3.2-source.zip](https://github.com/NineCn/KimiCoder-Android/releases/download/v3.2/KimiCoder-3.2-source.zip)（128,034,988 字节） |

### 安装步骤

1. 打开 [Releases 页面](https://github.com/NineCn/KimiCoder-Android/releases/tag/v3.2)，下载最新版 `KimiCoder-3.2.apk`。
2. 在手机文件管理器中点击安装包，按系统提示允许本次来源安装未知应用。
3. 首次打开后，按照引导添加模型供应商，填写自己的 API Key 并选择模型。
4. 如需让 Agent 访问公共文件、相册或操作屏幕，可在设置中按需授予文件、媒体、悬浮窗和无障碍权限；不启用屏幕操作也可正常使用核心对话与编程功能。

> 提示：模型 API 调用产生的费用由对应服务商收取，请留意自己的套餐与用量。部分模型和功能需要相应的服务端权限或模型能力支持。

---

## 技术架构

| 层次 | 实现方式 |
| --- | --- |
| 界面层 | 官方桌面端 Web 主界面组件 + Android WebView，通过响应式样式与原生交互补丁适配手机 |
| Agent 层 | 官方 `agent-core-v2` 与 `kap-server` 打包为单文件服务，在手机本地启动并提供 HTTP 接口 |
| 运行时 | 内置 Android 适配版 Node.js、Termux `bash`、`rg`、`fd`、`git` 及 ELF 依赖，支持 `arm64-v8a` / `x86_64` |
| 设备能力 | Kotlin 原生桥接、系统文件选择器、无障碍服务、悬浮窗、本地 HTTP MCP 工具与统一配置管理 |
| 配置与数据 | 配置存放于应用私有目录，`config.toml` 管理供应商与模型，`mcp.json` 注册手机设备能力 |

---

## 工程源码与目录结构

本仓库公开 **KimiCoder 3.2 的完整工程源码**，可直接在线浏览、下载与参与改进：

| 目录 / 文件 | 内容 |
| --- | --- |
| [`KimiCodeAndroid/`](./KimiCodeAndroid/) | Android 客户端工程：Kotlin 原生桥、主界面、无障碍服务、悬浮窗、本地文件服务、MCP、Gradle 配置、资源、离线打包的 `server.mjs` 与 Android 原生运行库；详见 [Android 工程说明](./KimiCodeAndroid/README.md) |
| [`kimi-code-official/`](./kimi-code-official/) | 手机端界面改造与本地引擎打包所依赖的 Kimi Code 源码，包含适配改动、资源、测试与文档；上游 MIT 许可保留于 [LICENSE](./kimi-code-official/LICENSE) |
| [`README.md`](./README.md) | 项目介绍、版本信息、下载安装与使用说明 |

完整源码归档 [KimiCoder-3.2-source.zip](https://github.com/NineCn/KimiCoder-Android/releases/download/v3.2/KimiCoder-3.2-source.zip) 同时附在 [v3.2 Release](https://github.com/NineCn/KimiCoder-Android/releases/tag/v3.2) 中，方便离线保存与校验。仓库中的 `KimiCodeAndroid/` 与 `kimi-code-official/` 即该归档解压后的工程目录。

---

## 权限、隐私与使用提醒

- **API Key 由你自己保管：** 密钥保存在手机应用私有目录，请求直接发送至你配置的模型服务地址，不经过本项目作者的服务器。请勿将含有 API Key 的配置文件、日志或截图分享给他人。
- **默认关闭遥测上报：** 应用默认在配置中写入 `telemetry = false`，不会主动将使用遥测发送到官方统计端点。
- **高权限功能按需开启：** 全盘文件访问、无障碍屏幕控制、悬浮窗均属于 Android 高权限能力，只应在你信任的设备与对话场景中使用。屏幕控制可随时在系统设置中关闭，也可通过悬浮吉祥物暂停或终止。
- **注意保护个人隐私：** 使用屏幕操作或文件读取时，请避免让模型接触密码、验证码、聊天记录、支付信息等敏感内容；受系统 `FLAG_SECURE` 保护的页面无法被截取。
- **AI 生成内容需复核：** AI 可能会生成不准确或不可运行的代码，执行修改、删除、支付或其他重要操作前，请自行确认并做好备份。

---

## 开源致谢与声明

- 感谢 [MoonshotAI / Kimi Code](https://github.com/MoonshotAI/kimi-code) 官方团队公开源代码，以及所有上游开源贡献者、Termux、Node.js、Android 与相关社区工具的开发者。
- **KimiCoder 是非官方第三方社区改编项目**，与月之暗面（Moonshot AI / Kimi）不存在隶属、合作、赞助或背书关系。
- 「Kimi」「Kimi Code」等名称、商标及相关权利归其各自权利人所有；上游代码与第三方组件遵循其各自的许可协议。
- 本项目为个人独立修改与适配成果，仅供学习、交流与个人使用。因使用本软件产生的任何直接或间接损失，作者不承担法律责任；请自行评估风险并遵守所在地法律法规及模型服务商的使用条款。

---

## 作者与联系

<div align="center">

### Nine

**中国 · 南京理工大学**  
Nanjing University of Science and Technology, China

GitHub：[@NineCn](https://github.com/NineCn)  
QQ：**2053157713**

欢迎交流想法、反馈问题或提出建议。

</div>

---

<div align="center">

**KimiCoder for Android** · 用代码延伸双手，用智能点亮灵感

如果这个项目对你有帮助，欢迎给项目一个 Star 或把想法告诉作者。

</div>
