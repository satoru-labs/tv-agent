# TV Agent · 电视语音助手

[English](README.en.md) · [使用指南](docs/usage.md) · [设备兼容性](docs/compatibility.md) · [隐私说明](PRIVACY.md) · [变更记录](CHANGELOG.md)

按电视遥控器的语音键，说出要打开的应用或要播放的片名。语音指令和系统听写共用构建时选择的[本地语音模型](docs/speech.md)。只打开一个名称明确的应用时可以离线运行。需要在应用里搜索、选择或播放时，由你配置的模型根据界面摘要规划操作，电视逐步核对并执行。

![电视主屏和遥控器焦点](docs/assistant-home.png)

**当前为 0.9.6-beta.4 开发版。** 适配范围为国行 Sony KD-55X80L、Android TV 12 和 RMF-TX810C 遥控器。设备要求为 Android 12 或更高、ARMv7 或 ARM64。其他机型需要验证语音键及音频路由。日常运行无需 Root 或常驻电脑。

## 首次安装

在 macOS 或 Linux 准备 JDK 17、Android SDK Platform 36、Build Tools 35.0.0 和 36.0.0、Platform Tools、Python 3.9+、curl 和 shasum。安装 SDK 并接受许可后，设置 `JAVA_HOME` 和 `ANDROID_HOME`，将 `platform-tools` 放入 `PATH`。构建无需 API Key。

**没有默认语音模型。** 下方选择 [Zipformer CTC Small 中文离线版](speech/examples/zipformer-ctc-small-zh.json)，权重和词表约 60 MiB。需要识别英文应用名称时可选 [Dolphin Small](speech/examples/dolphin-small.json)、[Qwen3-ASR 0.6B](speech/examples/qwen3-asr-0.6b.json) 或自备配置。

```sh
export TV_ASR_PROFILE=speech/examples/zipformer-ctc-small-zh.json
./scripts/verify.sh
```

Gradle 自动下载并校验语音库和选定的权重。缓存保存在被忽略的 `.local/`。也可以用 `.local/asr.json` 保存本机选择，详见[构建时配置](docs/speech.md)。不传设备参数时，验证脚本运行单测、Lint 和 Debug 构建。APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。

1. 在电视上启用 ADB 调试，只授权自己的电脑。用 `adb devices -l` 找到设备号。
2. 运行 `./scripts/verify.sh '电视设备号'`。脚本只接受已适配的 KD-55X80L，会安装调试包、授予录音权限并打开应用。使用同一签名可覆盖升级。
3. 在电视无障碍设置中手动启用「TV Agent 语音键」。如系统询问长按语音键的默认应用，按需选择 TV Agent。安装不会自动改变系统默认听写服务。
4. 短按语音键，等「可以说话了」后说「查询电视的局域网地址」。停顿约 1.2 秒结束。也可长按说话、松手结束。安装完成后可断开调试连接并关闭调试。

在 KD-55X80L 上，Zipformer 冷加载约需 20 秒。示例启用后台预热，空闲 180 秒后释放，详见[真机验收记录](docs/verification.md)。

## 试用

| 示例 | 运行条件 |
| --- | --- |
| 「查询电视的局域网地址」 | 本机检查局域网接口。结果显示 12 秒。 |
| 「打开设置」 | 设备上有唯一同名应用时本地启动。多个匹配时用左右键选择。 |
| 「打开某应用，播放某片名」 | 换成真实名称。需要兼容 Chat Completions 的 HTTPS 接口及模型，并且目标应用提供可读控件。 |
| 在搜索框旁选择麦克风 | 需单独配置[默认听写服务](docs/usage.md#应用内听写)。 |

设置中心的模型用于[文字任务规划](docs/architecture.md#ai-调用)，不会替换本地识别模型。在主屏按上键进入设置中心。可用遥控器直接填写配置，也可在可信家庭网络中扫码输入。请先阅读[手机配对注意事项](PRIVACY.md#手机配对)。查询模型列表会访问所选服务，测试对话和复杂任务可能产生费用。

**随时接管**　收音、选择或预览时按返回可取消。任务执行中轻按返回会退一层并继续，长按返回可取消，方向键可接管。关闭无障碍服务可停止全局按键接管。

## 权限和限制

- 录音用于本地识别。无障碍服务可读取前台控件、过滤按键并执行操作。复杂指令会将任务文字、相关应用名、控件摘要及动作状态发给所选服务。脱敏可能遗漏个人信息，请勿在敏感页面试用。
- 不支持代付、登录、授权或删除等敏感任务。界面可能误导模型，执行期间请观察电视。遇到多个同名结果、自绘界面或跨应用跳转时，可能需要手动操作。
- 调试安装仅供自行开发和验证。升级或卸载前请查看[签名、恢复与排障](docs/compatibility.md)。

## 开发与贡献

| 目的 | 入口 |
| --- | --- |
| 理解语音、模型和控件如何交互 | [架构和流程图](docs/architecture.md) · [界面设计](DESIGN.md) |
| 复现本地检查、模拟器和手机测试 | [验证指南](docs/testing.md) · [验收记录](docs/verification.md) |
| 适配其他电视、提交改动 | [贡献指南](CONTRIBUTING.md) · [安全反馈](SECURITY.md) |
| 检查和签名本地 APK | [发布流程](docs/release.md) |

## 许可证

TV Agent 自有代码和文档采用 [Apache License 2.0](LICENSE)。第三方库、识别模型和素材的来源、适用条款及分发注意事项见[第三方声明](THIRD_PARTY_NOTICES.md)。
