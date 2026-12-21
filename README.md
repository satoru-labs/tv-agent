# TV Agent · 电视语音助手

**无需 Root，接管国行索尼电视的小微语音键。** 按下遥控器上的同一个键，即可唤起更智能、可自由定制的 TV Agent。小微语音助手仍保留在系统中，默认听写设置不变。

**[下载 APK · v0.9.6-beta.4 · 111 MiB](https://github.com/satoru-labs/tv-agent/releases/download/v0.9.6-beta.4/tv-agent-0.9.6-beta.4.apk)** · [发布说明与校验文件](https://github.com/satoru-labs/tv-agent/releases/tag/v0.9.6-beta.4) · [English](README.en.md)

- **离线使用**　内置 Zipformer CTC Small 中文离线版。打开应用、查询电视的局域网地址，无需联网或 API Key。
- **智能点播**　在主屏按上键，自选大模型服务商和模型。说出应用名和片名，助手会尝试搜索并播放。执行中长按返回可取消。

![TV Agent 电视主屏](docs/assistant-home.png)

## 快速开始

本测试版适配国行 **Sony KD-55X80L**、Android TV 12 和 RMF-TX810C 遥控器。其他设备请先查看[兼容性与测试范围](docs/compatibility.md)。

1. 将 APK 传到电视安装，或运行 `adb install tv-agent-0.9.6-beta.4.apk`。旧调试版用户请先看[迁移说明](docs/compatibility.md#排障与恢复)。
2. 在电视无障碍设置中启用「TV Agent 语音键」。若系统询问长按语音键的默认应用，选择 TV Agent。
3. 短按语音键。若提示录音权限，授权后再按一次。等「可以说话了」后说「查询电视的局域网地址」。首次加载约需 20 秒。

录音在本机识别。无障碍服务可读取界面并执行操作。复杂任务会向所选服务发送指令文字和界面摘要，可能产生费用。[使用指南](docs/usage.md) · [隐私说明](PRIVACY.md)

## 开发与贡献

源码不含模型权重。自行构建时可[选择离线语音模型](docs/speech.md)或[适配其他遥控器](docs/compatibility.md#新增遥控器)。

[构建与测试](docs/testing.md) · [架构](docs/architecture.md) · [贡献指南](CONTRIBUTING.md) · [安全反馈](SECURITY.md) · [Apache-2.0](LICENSE) · [第三方声明](THIRD_PARTY_NOTICES.md)
