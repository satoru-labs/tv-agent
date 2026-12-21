# 第三方声明与素材来源

TV Agent 自有源码和文档采用 [Apache License 2.0](LICENSE)。下表中的组件仍按各自许可分发。APK 把本文件、项目许可和附加声明存入 `assets/legal/`，手机端依赖的许可位于 `assets/pair/LICENSE-noble.txt`。可以用 ZIP 工具读取。

## 运行时

| 组件 | 来源和适用条款 |
| --- | --- |
| [Kotlin stdlib 2.1.20](https://github.com/JetBrains/kotlin/tree/v2.1.20/libraries/stdlib) 和 [JetBrains annotations 13.0](https://repo.maven.apache.org/maven2/org/jetbrains/annotations/13.0/) | Apache-2.0，附 [Kotlin 上游声明](licenses/kotlin-NOTICE.txt) |
| [ZXing Core 3.6.0](https://github.com/zxing/zxing/tree/zxing-3.6.0/core) | Apache-2.0，保留上游完整 [LICENSE](licenses/zxing-LICENSE.txt) 和 [NOTICE](licenses/zxing-NOTICE.txt) |
| [@noble/ciphers 1.3.0](https://github.com/paulmillr/noble-ciphers/tree/1.3.0) | MIT，离线打包 AES-GCM 模块，版权和许可见 APK 的 `assets/pair/LICENSE-noble.txt` 和源码中的 `app/src/main/assets/pair/LICENSE-noble.txt` |
| [sherpa-onnx 2.0.4](https://github.com/k2-fsa/sherpa-onnx/releases/tag/v2.0.4) | Apache-2.0，使用上游 AAR 的 JVM 接口和 JNI 库。仅打包两个 ARM ABI，排除独立 C/C++ API 库。参见 [原生依赖声明](licenses/sherpa-onnx-dependencies.txt) |
| [ONNX Runtime 1.28.2](https://github.com/microsoft/onnxruntime/tree/v1.28.2) | 随 AAR 提供。保留 [MIT 许可](licenses/onnxruntime-LICENSE.txt) 和 [上游第三方声明](licenses/onnxruntime-ThirdPartyNotices.txt) |

按照 [sherpa-onnx 构建配置](https://github.com/k2-fsa/sherpa-onnx/tree/v2.0.4/cmake) 整理以下依赖。上游声明可能包含当前构建未启用的可选功能。

- Apache-2.0 适用于 kaldi-native-fbank 1.23.3、kaldi-native-io 1.23.2、kaldi-decoder 0.6.5、kaldi-hmm-gmm 1.4.0、kaldifst 1.9.2、OpenFst 1.8.5-2026-11-21 和 simple-sentencepiece 0.7。
- 附件保留 KISS FFT（febd4ca，BSD-3-Clause）、Darts-clone（BSD-2-Clause）、ThreadPool（zlib）、hclust-cpp（2026-02-25，BSD-2-Clause）、nlohmann/json 3.12.0（MIT）以及 utf8proc 2.12.0（MIT 和 Unicode 数据条款）的声明。
- 2.0 系列已[移除 eSpeak NG 和 piper-phonemize](https://github.com/k2-fsa/sherpa-onnx/pull/4055)。更换 AAR 时需重新审查原生依赖。

## 本地识别模型

构建者通过[独立配置](docs/speech.md)选择一套权重。源码不含模型和词表。实际 APK 的 `assets/speech/profile.json` 记录所选名称、适配器和许可，`assets/speech/README.md` 及 `assets/speech/LICENSE` 保留对应的上游模型卡和许可全文。每份配置按文件固定下载地址和 SHA-256。TV Agent 保留下载文件的内容，按推理接口组织包内文件名。

每个示例分别构建为单独的 APK。使用自备配置时请核对实际模型的版权和分发条款。

- [Zipformer CTC Small 中文离线版](speech/examples/zipformer-ctc-small-zh.json) 使用 [csukuangfj 发布的 INT8 ONNX 权重和词表](https://huggingface.co/csukuangfj/sherpa-onnx-zipformer-ctc-small-zh-int8-2025-07-16/tree/220fccc064f49a904d0db9500e4d7e50a9da2490)。该版本的[模型卡](https://huggingface.co/csukuangfj/sherpa-onnx-zipformer-ctc-small-zh-int8-2025-07-16/blob/220fccc064f49a904d0db9500e4d7e50a9da2490/README.md)标注 Apache-2.0，未给出原始训练权重链接。构建附 [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0.txt)。
- [Dolphin Small CTC INT8](speech/examples/dolphin-small.json) 由 DataoceanAI 和清华大学合作开发。[Dolphin 项目](https://github.com/DataoceanAI/Dolphin#license)、[原始权重](https://huggingface.co/DataoceanAI/dolphin-small)与 [sherpa-onnx CTC 导出](https://huggingface.co/csukuangfj/sherpa-onnx-dolphin-small-ctc-multi-lang-int8-2025-04-02/tree/c8b6689509acfcd744c04e5e169164f9ac4cae32)标注 Apache-2.0。该构建附 [Copyright 2025 DataoceanAI 与上游许可](https://github.com/DataoceanAI/Dolphin/blob/78ea615194777f91a3970ff010b5d678d0bbf5f0/LICENSE)。
- [Qwen3-ASR 0.6B INT8](speech/examples/qwen3-asr-0.6b.json) 使用阿里云 Qwen 团队的[原始模型](https://huggingface.co/Qwen/Qwen3-ASR-0.6B)及 [thieunv-asilla 提供的社区 ONNX 量化版本](https://huggingface.co/thieunv-asilla/sherpa-onnx-qwen3-asr-0.6B-int8/tree/c12e7b0fc05e38e3949eacf3be13337c4df653b5)，两者均标注 Apache-2.0。模型卡记录了 cattle12、[转换脚本作者](https://github.com/Wasser1462/Qwen3-ASR-onnx)和 sherpa-onnx 的贡献。该构建附 [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0.txt)。

## 构建、测试和视觉素材

- [Gradle Wrapper 8.14.9](https://github.com/gradle/gradle/tree/v8.14.9) 采用 Apache-2.0。Gradle 脚本保留上游版权头，JAR 内含许可。
- [esbuild 0.25.12](https://github.com/evanw/esbuild/tree/v0.25.12)（MIT）、[JUnit 4.13.2](https://github.com/junit-team/junit4/tree/r4.13.2)（EPL-1.0）和 [JSON-java 20261213](https://github.com/stleary/JSON-java/tree/20261213)（Public Domain）仅用于构建或测试。手机浏览器回归还使用 jsQR、pngjs 和 Playwright Core，版本见 `tools/pairing/package-lock.json`。
- 峡湾与语音球为项目生成的离线素材，矢量图标、界面和文档截图随项目提供。设备、应用和服务名称用于说明兼容性及测试场景，商标权归各自权利人。
- 听写和转写用的合成音频由开发者在本地准备。源码包与日常 APK 均不附带语音样本。请遵守所用语音引擎及输入音频的条款，不分发本地测试 APK。
