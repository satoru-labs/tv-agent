# 架构与执行边界

[返回首页](../README.md) · [隐私与数据流](../PRIVACY.md) · [验证指南](testing.md)

## AI 调用

应用使用两类推理。语音识别器由[构建配置](speech.md)指定，文字大模型在电视或配对手机的设置中指定。更换其中一项不会改变另一项。即便使用基于语言模型的 Qwen3-ASR，也只在本地生成转写文本。

| 场景 | 语音识别 | 文字大模型 |
| --- | --- | --- |
| 麦克风音量诊断 | 只测音量 | 无 |
| 系统听写 | 本地转写并回填给请求应用 | 无。接收文字的应用可能自行联网 |
| 查询本机 IP、按唯一完整名称打开应用 | 本地转写 | 本地匹配成功时无需请求 |
| 应用别名、选择目标或识别多步意图 | 本地转写一次 | 需要时请求候选名称或在本机筛选的应用中选择目标、判断任务类型 |
| 应用内查找、点击、输入、翻页、判断完成 | 沿用任务文字 | 按需发送可见控件摘要与动作历史。模型提出不可用动作时，可能再请求一次受限选择 |
| 设置页和手机配对 | 无 | 获取模型列表只查询目录。主动测试连接会发起一次简短对话请求，可能计费 |

一次口令可能触发零次、一次或多次文字推理。自有规则可以直接处理一些搜索、片名匹配和播放验证步骤。点击、输入、按键及动作复核在电视上执行。[Planner](../app/src/main/java/labs/satoru/tvagent/Planner.kt) 生成文字请求，[Assistant](../app/src/main/java/labs/satoru/tvagent/Assistant.kt) 只访问当前启用的 HTTPS Chat Completions 服务，[ConnectionCheck](../app/src/main/java/labs/satoru/tvagent/ConnectionCheck.kt) 处理目录查询和连接测试。没有将音频、截图或视频发给识别服务的调用。界面信息来自 Android 无障碍控件树，详见[数据处理说明](../PRIVACY.md)。

## 任务路径

**应用适配原则**　正式代码和资源不预置目标应用的名称、包名、组件、深链、控件 ID、点击坐标或专属操作脚本。应用入口由 Android 在本次会话中解析，动作由用户指令和当前界面支持的能力决定。资源 ID 只在本机用于敏感区域过滤和操作前复核。新增能力需用不同应用身份和不同控件布局验证。同一张卡片内的标题可位于其他标签之前、之间或之后。

```mermaid
flowchart LR
  V[遥控器] --> T[电视收音]
  T --> A[电视本地 ASR]
  A -->|系统听写| D[文字交还请求应用]
  A -->|本机 IP 查询| I[电视网络接口与本地显示]
  A -->|应用指令| P[电视上的规划器]
  C[本机可启动应用] --> P
  P <-->|脱敏文字和 JSON| M[所选文字大模型接口]
  P --> G[电视校验目标和动作]
  G --> U[启动应用或执行单步操作]
  U --> O[观察同一应用可见控件]
  O --> P
  G --> E[确认结果或停止]
```

1. [Catalog](../app/src/main/java/labs/satoru/tvagent/Catalog.kt) 每次查询 Leanback、普通 Launcher 和系统设置入口，启动前再次核对。不列无入口的后台包，不要求查询所有包。新增自写应用只需提供一个可启动入口。
2. [Planner](../app/src/main/java/labs/satoru/tvagent/Planner.kt) 在电视生成提示和候选，按名称本地筛选。单纯说「打开」加完整应用名且只有一个匹配时，电视直接启动，不请求模型。不能从字面匹配时，可根据转写请求候选别名，再和本机清单匹配。通过 [AppChoices](../app/src/main/java/labs/satoru/tvagent/AppChoices.kt) 让用户消除歧义。模型只选临时编号，不能提供包名、脚本或链接。目标已明确后仅在这一个应用内操作。
3. [WindowSurface](../app/src/main/java/labs/satoru/tvagent/WindowSurface.kt) 读取同一前台包的 Android 无障碍树，最多遍历 420 个节点、提供 56 个控件，每轮只允许当前控件支持的点击、聚焦、滚动、文本替换或输入法提交。输入必须来自口述原文。在只有多项可点击选项的页面，通用模型给出的点击必须对应口述中唯一的名称。明确播放任务由电视单独核对完整片名、搜索入口和输入状态。离开目标应用、出现密码框或持续无法读取控件时停止。
4. [TaskLoop](../app/src/main/java/labs/satoru/tvagent/TaskLoop.kt) 在执行前重新核对快照，操作后再次观察。仅启动任务确认前台包。普通多步任务还要求模型指出可见的结果证据，由电视复查证据与初始界面的差异。若无效动作是上页的点击、聚焦或翻页，会让模型从当前允许的动作中重选一次。主循环最多 10 轮、7 个界面动作。处理弹窗、等待加载及播放核验单独计数，均受 45 秒总时限约束。

屏幕内容可能误导模型。敏感词和脱敏规则无法覆盖所有表达，请勿口述敏感内容或在隐私页面中试验。结果核验只反映屏幕可见信息。自绘画布、无语义图片按钮、私有键盘、快速变化的列表及跨应用跳转可能无法自动完成。自写应用可为真实按钮提供简短的 `contentDescription`，为输入框提供可访问的标准编辑动作。应用没有对应能力时请手动继续。

## 进程与数据

- [LocalSpeech](../app/src/main/java/labs/satoru/tvagent/LocalSpeech.kt) 使用 [SpeechModel](../app/src/main/java/labs/satoru/tvagent/SpeechModel.kt) 选择 sherpa-onnx 适配器，在电视 CPU 上处理 16 kHz 单声道音频。按原始时长判断录音是否可用，首尾补零时长由配置指定。预加载不访问麦克风。约 3 分钟无使用后释放模型，下一次可能需要几秒冷启动。
- PCM 只在内存中处理，结束后擦除应用持有的采样缓冲。电视不会上传录音、截图、完整应用清单、包名、节点路径、坐标或输入框中已有的文字。复杂任务只向选定的提供商发送脱敏任务文字、候选应用名、目标控件摘要及动作状态。脱敏不能保证识别所有个人信息。
- [Assistant](../app/src/main/java/labs/satoru/tvagent/Assistant.kt) 使用你启用的接口和模型，不自动切换服务，不跟随 HTTP 重定向。自定义服务会收到鉴权密钥和任务所需的脱敏文本，使用前请核对主机、计费与数据处理方式。旧版智谱和 DeepSeek 配置可继续使用。语音和模型请求无需 ADB 隧道。
- 本地启动应用只负责打开目标，应用自身可能需要网络。含后续操作的任务仍需联网。执行时长按遥控器返回键可取消。

## 入口和生命周期

| 入口 | 数据和行为 |
| --- | --- |
| [VoiceKeyService](../app/src/main/java/labs/satoru/tvagent/VoiceKeyService.kt) | 无障碍服务只接管匹配 [RemoteProfile](../app/src/main/java/labs/satoru/tvagent/RemoteProfile.kt) 的语音键。一次按压锁定输入设备与键码。任务开始后按目标包订阅窗口更新，结束时撤销订阅。 |
| [Capture](../app/src/main/java/labs/satoru/tvagent/Capture.kt) | 单一录音会话。等待远程混音、丢弃路由切换前的样本。路由丢失时停止，最长 10 秒。 |
| [ProbeActivity](../app/src/main/java/labs/satoru/tvagent/ProbeActivity.kt) | 主屏、长按入口和语音浮层共用录音生命周期。停止、取消、应用选择和预览发生在真正执行任务之前。 |
| [TaskRunner](../app/src/main/java/labs/satoru/tvagent/TaskRunner.kt) | 管理任务、时限和状态条。轻按返回后更新页面版本，旧回复不再生效。 |
| [DictationService](../app/src/main/java/labs/satoru/tvagent/DictationService.kt) | 与助手共用本地识别器。结果交还请求应用，听写本身不会启动规划或无障碍操作。 |
| [SettingsActivity](../app/src/main/java/labs/satoru/tvagent/SettingsActivity.kt) | [Pairing](../app/src/main/java/labs/satoru/tvagent/Pairing.kt) 管理限时会话。[ModelKey](../app/src/main/java/labs/satoru/tvagent/ModelKey.kt) 按精确接口隔离密钥。 |

## 构建边界

`app/src/main` 用于日常 APK。`app/src/lab` 只在独立包 `labs.satoru.tvagent.lab` 启用。`app/src/androidTest` 是单独的测试 APK，`fixture` 是供自动化操作的独立示例应用。设备测试只在隔离模拟器运行。`scripts/release.py` 会检查 Release 包是否意外带入测试代码或本地音频。

## 手机配置时序

```mermaid
sequenceDiagram
    actor U as 用户
    participant P as 手机
    participant T as 电视
    participant M as 模型提供商
    U->>T: 生成限时二维码
    P->>T: 扫码后加载局域网页面
    P->>T: 加密提交目录查询或连接测试
    T->>M: 使用所选 HTTPS 接口
    M-->>T: 目录或测试结果
    T-->>P: 加密返回
    opt 查看已保存的密钥
        P->>T: 发送显示请求
        U->>T: 核对确认码并单独批准
        T-->>P: 批准后才返回加密密钥
    end
    P->>T: 加密推送配置草稿
    T-->>U: 显示确认码、接口和模型
    U->>T: 确认保存或取消
    Note over T: 确认后才写入并启用
```
