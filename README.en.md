# TV Agent

[中文文档](README.md) · [Contributing](CONTRIBUTING.md) · [Security](SECURITY.md) · [Privacy](PRIVACY.md)

TV Agent turns a TV remote into a Mandarin voice controller. Voice commands and system dictation share the offline ASR model selected at build time. Simple app launches and local IP queries work offline. For multi-step requests, the app sends filtered text to a provider you configure and checks each proposed action against the current screen.

![TV Agent home](docs/assistant-home.png)

## Compatibility

The current development build is 0.9.6-beta.4. The hardware profile targets the mainland China Sony KD-55X80L running Android TV 12 with the RMF-TX810C remote. Android 12 or later and an ARMv7 or ARM64 processor are required. Other remotes need explicit key and audio route testing. The interface and command grammar are designed for Mandarin. Root access and an always-on computer are unnecessary.

## Build and try it

Use macOS or Linux with JDK 17, Android SDK Platform 36, Build Tools 35.0.0 and 36.0.0, Platform Tools, Python 3.9+, curl and shasum. Set `JAVA_HOME` and `ANDROID_HOME` and add `platform-tools` to `PATH`.

```sh
export TV_ASR_PROFILE=speech/examples/zipformer-ctc-small-zh.json
./scripts/verify.sh
```

There is no default model. This example selects the offline Mandarin Zipformer CTC Small INT8 model (about 60 MiB including tokens). For mixed Chinese and English app names, try [Dolphin Small](speech/examples/dolphin-small.json) or [Qwen3-ASR 0.6B](speech/examples/qwen3-asr-0.6b.json). You can also point the variable at an external JSON file or use the ignored `.local/asr.json` when the variable is unset. Gradle downloads and verifies the selected files automatically. Run `./scripts/fetch-models.sh` for a separate prefetch. The verification script runs unit tests, Android Lint and the debug build without contacting a TV. The output is `app/build/outputs/apk/debug/app-debug.apk`.

On the KD-55X80L, the Mandarin Zipformer takes about 20 seconds to load. Its profile starts loading when the accessibility service connects. After 180 seconds of inactivity, the recognizer is released and the next request needs a fresh load. See the [device test results](docs/verification.md).

1. Authorize your computer using ADB. Identify the TV with `adb devices -l`. On the supported model, `./scripts/verify.sh 'device-serial'` installs the debug build, grants microphone access and starts the app.
2. Enable **TV Agent 语音键** in Android Accessibility settings. It can read visible controls, handle remote buttons and interact with other apps. The installer leaves the system dictation setting unchanged.
3. Tap the voice button, wait for **可以说话了**, then say **查询电视的局域网地址**. A pause ends recording. You can also hold the button and release it to finish.
4. Press Up on the home screen to reach settings. For multi-step tasks, supply a trusted HTTPS Chat Completions endpoint, API key and model with JSON output support. The app may fetch the model list automatically. Inference and test calls may incur charges.

Use QR configuration only on a trusted LAN. The phone loads JavaScript over HTTP. A modified page could read credentials. Use the TV keyboard if the network is untrusted. Never share QR codes, screenshots of credentials or raw logs.

Press Back to cancel during recording or preview. During execution, a short Back press navigates back and continues. Hold Back to cancel or use the direction keys to take over. Avoid private screens. Filtering can miss personal data.

## Development

Run `./scripts/check.sh` with Python 3.9+ and Node.js 24+ with npm for the complete device-free checks. This includes the offline phone bundle, debug, lab, fixture and test builds, and inspection of the unsigned release APK. No provider key is needed. See the [test guide](docs/testing.md), [architecture](docs/architecture.md) and [local signing process](docs/release.md) in Chinese.

The project uses the [Apache License 2.0](LICENSE). Review [third-party notices](THIRD_PARTY_NOTICES.md) before redistributing any binary. The APK embeds a single [ASR profile](docs/speech.md) with its weights and license. The provider in Settings handles text planning and does not change local ASR. No separate download is required on the TV.
