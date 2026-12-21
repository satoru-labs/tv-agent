# 本地构建、签名与校验

本流程只生成本地文件。维护者单独发布 [GitHub Release](https://github.com/satoru-labs/tv-agent/releases)。构建脚本和 CI 不会自动签名、推送标签或上传附件。

## 公开测试版的签名

从 [v0.9.6-beta.4](https://github.com/satoru-labs/tv-agent/releases/tag/v0.9.6-beta.4) 开始，官方 APK 使用独立发布证书。用文末的 `apksigner` 命令检查 `Signer #1 certificate SHA-256 digest`，应为以下指纹。

```text
e3b471bfa3a665c163351b170d2a9f2381a05d5d4dee01daa92310720bec8e76
```

`SHA256SUMS` 记录每个 APK 的文件摘要。发布证书指纹用于识别签名者，文件摘要随版本变化。自行构建的调试包或使用其他证书签名的包无法直接覆盖官方版本。

## 发布前检查

1. 核对 [版本号](../app/build.gradle.kts)、[变更记录](../CHANGELOG.md)、[验收记录](verification.md) 和目标设备范围。正式升级需要更大的 `versionCode` 和相同的应用签名。
2. 保持构建时使用的 [ASR 配置](speech.md)，检查项目 [LICENSE](../LICENSE)、[第三方声明](../THIRD_PARTY_NOTICES.md) 和变更过的原生依赖。逐项核对原始权重与实际打包的量化版本。APK 的 `assets/speech/` 中须包含与所选配置一致的 `profile.json`、`LICENSE` 和 `README.md`。
3. 在可信干净副本中执行 `./scripts/check.sh`。完成对应的[模拟器和实机回归](testing.md)。检查源码包中没有 `.local`、测试音频、签名材料、生成目录或个人配置。
4. 再次运行 `python3 scripts/release.py` 可以单独检查已有的 `app/build/outputs/apk/release/app-release-unsigned.apk`。它读取包名、权限、调试标志、ZIP 对齐、ARM 原生库、测试代码标记、模型文件清单、摘要和上游许可标识、手机资源及许可文件。它不判断上游授权本身，也不会重建 APK。

## 只验证签名流程

运行 `./scripts/test-signing.sh`。此脚本需要先构建未签名 Release 包，并将 JDK 17 的 `keytool` 放入 `PATH`。它在临时目录生成一次性证书，检查签名、摘要、错误别名和重复输出。结束时移除测试密钥及测试包，不读正式密钥。

## 离线签名

使用仓库之外的专用密钥库并安全备份。已有安装用户时，必须先确认对应的原签名。不要使用 Android Debug 证书分发。新项目若没有签名身份，可在隔离的签名环境中用 JDK `keytool -genkeypair` 创建并妥善保存，密钥不应写入仓库、命令行或 CI。

在完成构建后再进入签名环境。使用交互提示输入密码，命令中的路径和别名为示例。

```sh
python3 scripts/release.py --keystore "$HOME/keys/tv-agent.p12" --alias tv-agent
```

非交互签名时，可由受信任的密钥管理器仅向签名进程提供 `TV_AGENT_STORE_PASSWORD` 和可选的 `TV_AGENT_KEY_PASSWORD`。不要将密码写入 shell 历史、项目属性或日志。

脚本使用 Build Tools 36.0.0 的 `apksigner`，签名后复验内容及证书。默认将签名包、`certificate.txt` 和 `SHA256SUMS` 写入 `dist/tv-agent-<版本>/`，可通过 `--out` 更换父目录。已存在的版本目录不会被覆盖。校验失败时不输出成品目录。

## 独立校验

```sh
cd dist/tv-agent-0.9.6-beta.4
shasum -a 256 -c SHA256SUMS
"$ANDROID_HOME/build-tools/36.0.0/apksigner" verify --verbose --print-certs ./*.apk
```

将证书 SHA-256 指纹与独立保存的受信任记录比对。文件摘要只用于核对文件内容。确认签名、来源、权限、许可证及真机回归后，再单独决定是否分发。参考 [Android 官方应用签名说明](https://developer.android.com/studio/publish/app-signing)。
