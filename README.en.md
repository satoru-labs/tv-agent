# TV Agent

**Use the Xiaowei (小微) voice button on mainland Chinese Sony TVs with a customizable Mandarin assistant. No root required.** Xiaowei stays installed and your system dictation settings stay unchanged.

**[Download APK · v0.9.6-beta.4 · 111 MiB](https://github.com/satoru-labs/tv-agent/releases/download/v0.9.6-beta.4/tv-agent-0.9.6-beta.4.apk)** · [Release notes and checksums](https://github.com/satoru-labs/tv-agent/releases/tag/v0.9.6-beta.4) · [中文](README.md)

- **Offline commands** use the bundled Zipformer CTC Small Mandarin model. Open apps or check the TV’s local IP address without an API key.
- **Voice search and playback** use a provider and model you choose. Press Up on the home screen to configure them. Hold Back to cancel a running task.

![TV Agent home screen](docs/assistant-home.png)

## Quick start

This beta targets the **Sony KD-55X80L** with Android TV 12 and the RMF-TX810C remote. Check [device compatibility](docs/compatibility.md) before trying other hardware.

1. Install the APK on the TV or run `adb install tv-agent-0.9.6-beta.4.apk`. If you have a debug build, read the [migration notes](docs/compatibility.md#排障与恢复) first.
2. Enable **TV Agent 语音键** in Accessibility settings. If prompted, select TV Agent for a long press of the voice button.
3. Tap the voice button. If asked, grant microphone access and tap again. Wait for **可以说话了**, then say **查询电视的局域网地址** to check the local IP address. The first model load takes about 20 seconds.

Audio stays on the TV. The accessibility service can read controls and interact with apps. Multi-step tasks send text and screen summaries to your provider and may incur charges. [User guide](docs/usage.md) · [Privacy](PRIVACY.md)

## Development

The repository contains no model weights. [Choose an offline recognizer](docs/speech.md) at build time or [add a remote](docs/compatibility.md#新增遥控器).

[Build and test](docs/testing.md) · [Architecture](docs/architecture.md) · [Contributing](CONTRIBUTING.md) · [Security](SECURITY.md) · [Apache-2.0](LICENSE) · [Third-party notices](THIRD_PARTY_NOTICES.md)
