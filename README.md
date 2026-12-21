# TV Agent · 电视语音助手

[English](README.en.md) · [使用指南](docs/usage.md) · [设备兼容性](docs/compatibility.md) · [隐私说明](PRIVACY.md) · [变更记录](CHANGELOG.md)

**无需 Root，接管国行索尼电视上原本唤起小微语音助手的遥控器语音键。** 还是按同一个键，你可以用更智能、可自由定制的 TV Agent 打开应用、查找节目，或一句话完成搜索和点播。日常使用无需连接电脑。

**[下载签名 APK · v0.9.6-beta.4](https://github.com/satoru-labs/tv-agent/releases/download/v0.9.6-beta.4/tv-agent-0.9.6-beta.4.apk)** · [发布说明与校验文件](https://github.com/satoru-labs/tv-agent/releases/tag/v0.9.6-beta.4)

- **中文离线识别**　安装包内置 Zipformer CTC Small 中文离线版（INT8）。电视无需另下模型。打开名称明确的应用、查询本机地址都能离线完成，无需 API Key。
- **一句话完成多步操作**　比如说「打开银河影视，播放武林外传」。换成你已安装的应用和想看的片名，配置好大模型后，助手会根据可见控件尝试搜索、选择和播放。每一步都在电视上核对，你可以随时接手。
- **自由定制**　在电视上选择大模型服务商、接口和模型，也可用手机扫码配置。自行构建时可[更换本地语音模型](docs/speech.md)或[适配其他遥控器](docs/compatibility.md#新增遥控器)。源码仓库不含模型权重。

![电视主屏和遥控器焦点](docs/assistant-home.png)

## 下载安装

首个公开测试版面向**国行 Sony KD-55X80L、Android TV 12、RMF-TX810C 遥控器**。最低要求为 Android 12 和 ARMv7 或 ARM64。其他电视即使能安装，也需要单独验证按键和蓝牙收音。

1. [下载 APK](https://github.com/satoru-labs/tv-agent/releases/download/v0.9.6-beta.4/tv-agent-0.9.6-beta.4.apk) 并传到电视。如果系统允许，可用 U 盘打开安装包。已连接 ADB 的用户也可执行 `adb install tv-agent-0.9.6-beta.4.apk`。
2. 打开 TV Agent，在电视的无障碍设置中启用「TV Agent 语音键」。系统询问长按语音键的默认应用时，选择 TV Agent。
3. 短按语音键。首次出现录音权限提示时，授权后再按一次。等「可以说话了」后说「查询电视的局域网地址」，停顿约 1.2 秒结束。也可长按说话、松手结束。
4. 想试跨应用点播，在主屏按上键进入设置中心，填写兼容 Chat Completions 的 HTTPS 接口、API Key 和模型。语音仍在本机识别，复杂任务会发送文字和界面摘要，调用可能产生费用。

接管范围是遥控器的语音键。小微仍保留在系统中，安装不会更改[默认听写服务](docs/usage.md#应用内听写)。关闭无障碍服务并按需清除长按默认应用即可恢复原入口。**旧调试包与发布包签名不同**，迁移前请先看[配置保留与恢复说明](docs/compatibility.md#排障与恢复)，卸载会删除本地配置。

在 KD-55X80L 上，Zipformer 首次加载约需 20 秒，空闲 180 秒后释放。中文模型可能漏掉英文缩写。本版已在该机型通过[合成语音自动验收](docs/verification.md)，尚未复测真人遥控器收音和第三方应用全程点播。

## 试用

| 示例 | 运行条件 |
| --- | --- |
| 「查询电视的局域网地址」 | 本机检查局域网接口。结果显示 12 秒。 |
| 「打开设置」 | 设备上有唯一同名应用时本地启动。多个匹配时用左右键选择。 |
| 「打开某应用，播放某片名」 | 换成真实名称。需要兼容 Chat Completions 的 HTTPS 接口及模型，并且目标应用提供可读控件。 |
| 在搜索框旁选择麦克风 | 需单独配置[默认听写服务](docs/usage.md#应用内听写)。 |

设置中心的模型用于[文字任务规划](docs/architecture.md#ai-调用)，不会替换本地识别模型。扫码配置请使用可信家庭网络，先阅读[手机配对注意事项](PRIVACY.md#手机配对)。

**随时接管**　收音、选择或预览时按返回可取消。任务执行中轻按返回会退一层并继续，长按返回可取消，方向键可接管。关闭无障碍服务可停止全局按键接管。

## 权限和限制

- 录音用于本地识别。无障碍服务可读取前台控件、过滤按键并执行操作。复杂指令会将任务文字、相关应用名、控件摘要及动作状态发给所选服务。脱敏可能遗漏个人信息，请勿在敏感页面试用。
- 不支持代付、登录、授权或删除等敏感任务。界面可能误导模型，执行期间请观察电视。遇到多个同名结果、自绘界面或跨应用跳转时，可能需要手动操作。
- 调试安装仅供自行开发和验证。升级或卸载前请查看[签名、恢复与排障](docs/compatibility.md)。

## 从源码构建

在 macOS 或 Linux 准备 JDK 17、Android SDK Platform 36、Build Tools 35.0.0 和 36.0.0、Platform Tools、Python 3.9+、curl 和 shasum。安装 SDK 并接受许可后，设置 `JAVA_HOME` 和 `ANDROID_HOME`，将 `platform-tools` 放入 `PATH`。构建无需 API Key。

**源码构建不预设语音模型。** 下方选择 [Zipformer CTC Small 中文离线版](speech/examples/zipformer-ctc-small-zh.json)，权重和词表约 60 MiB。需要识别英文应用名称时可选 [Dolphin Small](speech/examples/dolphin-small.json)、[Qwen3-ASR 0.6B](speech/examples/qwen3-asr-0.6b.json) 或自备配置。

```sh
export TV_ASR_PROFILE=speech/examples/zipformer-ctc-small-zh.json
./scripts/verify.sh
```

Gradle 自动下载并校验语音库和选定的权重。缓存保存在被忽略的 `.local/`。也可以用 `.local/asr.json` 保存本机选择，详见[构建时配置](docs/speech.md)。不传设备参数时，验证脚本运行单测、Lint 和 Debug 构建。APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。

如需调试安装，在电视上启用 ADB 调试，只授权自己的电脑。运行 `adb devices -l` 找到设备号，再执行 `./scripts/verify.sh '电视设备号'`。脚本只接受已适配的 KD-55X80L，会安装调试包、授予录音权限并打开应用。测试结束后可关闭调试。

## 开发与贡献

| 目的 | 入口 |
| --- | --- |
| 理解语音、模型和控件如何交互 | [架构和流程图](docs/architecture.md) · [界面设计](DESIGN.md) |
| 复现本地检查、模拟器和手机测试 | [验证指南](docs/testing.md) · [验收记录](docs/verification.md) |
| 适配其他电视、提交改动 | [贡献指南](CONTRIBUTING.md) · [安全反馈](SECURITY.md) |
| 检查和签名本地 APK | [发布流程](docs/release.md) |

## 许可证

TV Agent 自有代码和文档采用 [Apache License 2.0](LICENSE)。第三方库、识别模型和素材的来源、适用条款及分发注意事项见[第三方声明](THIRD_PARTY_NOTICES.md)。
