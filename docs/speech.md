# 选择离线语音识别模型

语音识别（ASR）把声音转成文字。**每个 APK 只包含一套 ASR 文件**，助手和系统听写共用。仓库没有默认权重，也不会在启动电视时下载模型。设置页面中的模型用于文字任务规划，不会改变本地语音识别。各步联网行为见[调用说明](architecture.md#ai-调用)。

## 一次性选择

在仓库根目录选择一条命令。可以直接换成仓库外的绝对路径。以下命令选择中文离线识别。

```sh
export TV_ASR_PROFILE=speech/examples/zipformer-ctc-small-zh.json
```

也可以选择 Qwen3-ASR。

```sh
export TV_ASR_PROFILE=speech/examples/qwen3-asr-0.6b.json
```

或选择另一套权重。

```sh
export TV_ASR_PROFILE=speech/examples/dolphin-small.json
```

在同一终端运行 `./scripts/verify.sh` 或 `./gradlew :app:assembleDebug`。Gradle 自动下载、校验和打包。也可以只给一次命令指定配置。

```sh
TV_ASR_PROFILE=/path/to/my-asr.json ./scripts/check.sh
```

## 固定本机选择

Android Studio 或终端可使用同一份本地配置。将所选 JSON 放到 Git 忽略的 `.local/asr.json`。首次复制示例如下。

```sh
mkdir -p .local
cp -i speech/examples/zipformer-ctc-small-zh.json .local/asr.json
unset TV_ASR_PROFILE
```

显式环境变量优先，路径相对于仓库根目录。若没有配置、配置无效或文件损坏，构建会停止。不会回退到上次构建或自动选用示例。切换时只需更换配置再构建，生成的 APK 使用相同包名和输出路径。运行[签名和验收](release.md)时须保持相同配置。

## 可选示例

| 配置 | 资源 | 加载行为 |
| --- | --- | --- |
| [Zipformer CTC Small 中文版](../speech/examples/zipformer-ctc-small-zh.json) | 非流式 CTC INT8，权重和词表约 60 MiB | 服务启动后预热，首尾各补 320 毫秒静音 |
| [Dolphin Small](../speech/examples/dolphin-small.json) | CTC INT8，权重和词表约 250 MB | 服务启动后预热，首尾各补 320 毫秒静音 |
| [Qwen3-ASR 0.6B](../speech/examples/qwen3-asr-0.6b.json) | 社区转换的 INT8 ONNX 与分词器约 987 MB | 语音请求时加载，首尾各补 160 毫秒静音 |

三种配置都使用电视 CPU，输入为 16 kHz 单声道。补零在收音结束后完成。Qwen 示例适合先在内存充足的 ARM64 设备测试。APK 大小与运行内存不同，实测数据和未覆盖范围见[验收记录](verification.md)。选择 Qwen ASR 无需调用通义云端接口，也不会自动配置文字大模型。

中文 Zipformer 适合中文应用名和片名，可能漏掉英文缩写。首次使用可说「查询电视的局域网地址」。需要英文应用名时请另选模型。

在 Sony KD-55X80L 上，首次加载中文 Zipformer 约需 20 秒。示例把 `preload` 设为 `true`，语音键服务连接后在后台开始加载，不需要打开麦克风。三个示例都在空闲约 180 秒后释放识别器。之后首次使用仍要重新加载，预热只改变开始加载的时机。若优先降低服务启动时的内存占用，可在外部配置把 `preload` 设为 `false`，收到语音请求时再加载。

## 下载与离线构建

- 构建需要 Python 3.9+ 和 curl。可以先用 `./scripts/fetch-models.sh` 单独准备语音依赖，或用 `./scripts/fetch-models.sh --offline` 检查现有缓存。Gradle 依赖、Android SDK 及 npm 缓存需另行准备。
- 推理库按 [AAR 校验清单](../gradle/speech.sha256)保存到 `.local/deps/`。语音文件按 SHA-256 保存到 `.local/asr-cache/`，切换模型后可复用。Gradle 的 `--offline` 同时禁止语音下载。离线迁移时保留同一配置和上述两个目录。
- 每次构建校验全部文件并重建 `app/build/generated/asr/speech/`。不要手改生成目录。替换或删除损坏的缓存文件后，重新联网下载。保留摘要校验。
- 使用 ZIP 工具读取 APK 的 `assets/speech/profile.json`、`README.md` 和 `LICENSE`，可确认模型名称、适配器、模型卡和许可。构建配置文件不会原样放入 APK。

## 自备配置

复制与导出架构匹配的示例，修改以下字段。仅使用有权分发的可信来源。示例的上游和许可见[第三方声明](../THIRD_PARTY_NOTICES.md#本地识别模型)。

| 字段 | 含义 |
| --- | --- |
| `name` | 公开显示的模型名称，建议包含版本和量化方式 |
| `adapter` | `zipformer-ctc`、`dolphin-ctc` 或 `qwen3-asr`，决定 sherpa-onnx 需要的输入布局 |
| `source` | 以斜线结尾的 HTTPS 基址，建议固定到上游提交 |
| `files` | 键是包内相对路径，值中的 `path` 是上游相对路径或完整 HTTPS URL，`sha256` 是原文件的小写 SHA-256。可用 `shasum -a 256 文件名` 核对 |
| `license` | 当前检查要求 `Apache-2.0`，同时固定原始许可全文和带有 `license: apache-2.0` 的上游模型卡 |
| `paddingMs` | 首尾各补的毫秒数，整数 0 至 1000 |
| `preload` | 是否在无障碍服务启动时加载。关闭时仍可在发出语音指令后并行加载 |

`zipformer-ctc` 接受 sherpa-onnx 的**非流式** Zipformer CTC 单文件模型及对应词表，分别映射为 `model.onnx` 和 `tokens.txt`。流式 CTC、分离的 encoder/decoder/joiner 和 Dolphin CTC 使用不同接口，不能仅通过重命名切换。

不要在 URL 或配置中写入凭据。文件路径与哈希变化不需要改 Kotlin。同一适配器的自备权重仍需符合 sherpa-onnx 的张量、词表和元数据约定。[Qwen3-ASR 接口](https://k2-fsa.github.io/sherpa/onnx/c-api/html/offline_asr.html)需要前端、编码器、解码器与完整分词器。原始 safetensors、其他推理框架的权重、依赖额外外部数据文件的导出不能直接替换。引入新架构需要同步扩展[构建校验](../scripts/speech.py)、[识别器适配](../app/src/main/java/labs/satoru/tvagent/SpeechModel.kt)和[离线测试](testing.md)。
