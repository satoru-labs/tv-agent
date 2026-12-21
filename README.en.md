# TV Agent

[中文文档](README.md) · [Contributing](CONTRIBUTING.md) · [Security](SECURITY.md) · [Privacy](PRIVACY.md)

**Take over the remote button that normally opens Xiaowei (小微) on mainland Chinese Sony TVs, without root.** TV Agent turns a single Mandarin request into a series of actions. It can open an app, search for a title and try to start playback, checking the controls on screen at each step. Choose your own AI provider and model in Settings, or [build with another offline recognizer](docs/speech.md).

**[Download the signed APK · v0.9.6-beta.4](https://github.com/satoru-labs/tv-agent/releases/download/v0.9.6-beta.4/tv-agent-0.9.6-beta.4.apk)** · [Release notes and checksums](https://github.com/satoru-labs/tv-agent/releases/tag/v0.9.6-beta.4)

The first public beta includes Zipformer CTC Small Mandarin INT8. Speech stays on the TV. Basic app launches and local IP queries work offline without an API key. Multi-step requests send text and filtered screen information to your configured provider. The source repository contains no model weights.

![TV Agent home](docs/assistant-home.png)

## Install and try it

This build targets the mainland China Sony KD-55X80L running Android TV 12 with the RMF-TX810C remote. Android 12 or later and ARMv7 or ARM64 are required. Other remotes need explicit key and audio route testing. This beta passed synthetic speech tests on the TV. Live Bluetooth input and end-to-end playback in third-party apps remain unverified for this build.

1. Transfer the APK to the TV and open it with the package installer if available, or use `adb install tv-agent-0.9.6-beta.4.apk`. A debug build uses a different signing key. Review the [migration notes](docs/compatibility.md#排障与恢复) before uninstalling it, as removal deletes local settings.
2. Open TV Agent and enable **TV Agent 语音键** in Android Accessibility settings. It can read visible controls, handle remote buttons and interact with other apps. If asked to choose an app for a long press, select TV Agent. Xiaowei stays installed and system dictation settings remain unchanged.
3. Tap the voice button. Grant microphone access if prompted and press again. Wait for **可以说话了**, then say **查询电视的局域网地址**. A pause ends recording. You can also hold the button and release it to finish.
4. Press Up on the home screen to reach settings. For multi-step tasks, supply a trusted HTTPS Chat Completions endpoint, API key and model with JSON output support. The app may fetch the model list automatically. Inference and test calls may incur charges.

The recognizer preloads when the service connects. A cold start takes about 20 seconds on the KD-55X80L. It unloads after 180 seconds of inactivity. Mandarin recognition can miss English initials. See the [device test results](docs/verification.md).

Use QR configuration only on a trusted LAN. The phone loads JavaScript over HTTP. A modified page could read credentials. Use the TV keyboard if the network is untrusted. Never share QR codes, screenshots of credentials or raw logs.

Press Back to cancel during recording or preview. During execution, a short Back press navigates back and continues. Hold Back to cancel or use the direction keys to take over. Avoid private screens. Filtering can miss personal data.

## Development

Use macOS or Linux with JDK 17, Android SDK Platform 36, Build Tools 35.0.0 and 36.0.0, Platform Tools, Python 3.9+, curl and shasum. Set `JAVA_HOME` and `ANDROID_HOME` and add `platform-tools` to `PATH`.

```sh
export TV_ASR_PROFILE=speech/examples/zipformer-ctc-small-zh.json
./scripts/verify.sh
```

Source builds require an explicit model choice. This example selects the offline Mandarin Zipformer CTC Small INT8 model (about 60 MiB including tokens). For mixed Chinese and English app names, try [Dolphin Small](speech/examples/dolphin-small.json) or [Qwen3-ASR 0.6B](speech/examples/qwen3-asr-0.6b.json). You can also point the variable at an external JSON file or use the ignored `.local/asr.json` when the variable is unset. Gradle downloads and verifies the selected files automatically. Run `./scripts/fetch-models.sh` for a separate prefetch. The verification script runs unit tests, Android Lint and the debug build without contacting a TV. The output is `app/build/outputs/apk/debug/app-debug.apk`.

For debug installation on the supported model, authorize your computer using ADB. Identify the TV with `adb devices -l`. Run `./scripts/verify.sh 'device-serial'` to install, grant microphone access and start the app.

Run `./scripts/check.sh` with Python 3.9+ and Node.js 24+ with npm for the complete device-free checks. This includes the offline phone bundle, debug, lab, fixture and test builds, and inspection of the unsigned release APK. No provider key is needed. See the [test guide](docs/testing.md), [architecture](docs/architecture.md) and [local signing process](docs/release.md) in Chinese.

The project uses the [Apache License 2.0](LICENSE). Review [third-party notices](THIRD_PARTY_NOTICES.md) before redistributing any binary. The APK embeds a single [ASR profile](docs/speech.md) with its weights and license. The provider in Settings handles text planning and does not change local ASR. No separate download is required on the TV.
