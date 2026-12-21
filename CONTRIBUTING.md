# 贡献指南

欢迎改进语音识别、设备适配、无障碍操作、界面和文档。提交前请阅读[架构说明](docs/architecture.md)、[兼容性](docs/compatibility.md)与[安全反馈流程](SECURITY.md)。

## 准备与验证

1. 按[首页](README.md)准备 Android 工具链、Python 3.9+ 并选择[语音配置](docs/speech.md)。完整检查还需要 Node.js 24+ 和 npm。
2. 尽量让一次改动解决一个可描述的问题。修复缺陷时增加能复现旧行为的测试，写明预期结果。
3. 执行 `./scripts/check.sh`，命令从项目根目录运行，不使用真实密钥或电视。涉及音频、遥控器、弹窗、配对或 UI 的修改还要按[验证指南](docs/testing.md)运行相关测试。
4. 提交前检查 `git status --short` 和 `git diff --cached --check`。说明改动原因、运行过的命令、已验证的设备及未覆盖场景。

## 设计约束

- 应用选择来自 Android 当前能解析的入口。生产代码不要写死目标应用的包名、名称、组件、深链、专属控件 ID 或点击坐标。新增操作使用至少两个不同应用身份与布局验证。
- 将硬件按键规则放在 [RemoteProfile.kt](app/src/main/java/labs/satoru/tvagent/RemoteProfile.kt)。保持未知按键原样传递，不能放宽遥控器音频路由检查来适配其他设备。
- 在操作前重新确认目标和当前控件，保留取消、超时和敏感操作拦截。不要记录原始录音、转写、页面内容或凭据。
- 手机加密模块由锁文件生成。若变更依赖，在 `tools/pairing` 更新清单和锁文件，再从根目录运行 `./scripts/bundle-pairing.sh`。提交更新后的模块、许可和锁文件。
- 保留测试包与日常包的隔离。第三方代码、模型或素材必须注明来源、版本和许可，更新[第三方声明](THIRD_PARTY_NOTICES.md)及相关检查。更换语音模型时，优先选用原始权重和实际导出文件均有明确开源许可的版本。核对两处许可、词表与模型卡，更新[所选配置](docs/speech.md)中的文件地址和 SHA-256，复测离线语音指令和听写。

提交者应有权提供所提交的内容。提交至本项目的贡献遵循 [Apache License 2.0](LICENSE) 第 5 条。

## English

Keep each change focused. Run `./scripts/check.sh`, add regression tests, and identify which scenarios you verified on a real TV or emulator. Keep app selection dynamic, never weaken remote-only audio capture, and document third-party licenses. Omit secrets, recordings and generated APKs. See [Security](SECURITY.md) for confidential reports.
