# 构建与验证

在仓库根目录运行以下命令。每次提交请说明运行到哪一层，参见[验收记录](verification.md)。

## 无设备检查

使用 JDK 17、Android SDK 36、Build Tools 35.0.0 和 36.0.0、Python 3.9+、Node.js 24+、npm、curl 和 shasum。macOS 和 Linux 均使用 POSIX shell 脚本。请配置 `JAVA_HOME`、`ANDROID_HOME`，把 `platform-tools` 和 `cmdline-tools/latest/bin` 加入 `PATH`。首次运行需要访问 Gradle、Google Maven、Maven Central、GitHub Releases、npm 及[语音配置](speech.md)中的模型与许可源。

```sh
sdkmanager "platforms;android-36" "build-tools;35.0.0" "build-tools;36.0.0" "platform-tools"
export TV_ASR_PROFILE=speech/examples/zipformer-ctc-small-zh.json
./scripts/check.sh
```

[CI 工作流](../.github/workflows/ci.yml)分别用三个示例执行同一入口。它检查 Wrapper、下载和校验模型、按 npm 锁文件重建比对手机模块，然后执行单元测试、Lint、Debug、Lab、测试包、示例应用和 Release 构建，最后检查未签名 APK。不会安装到设备、请求模型服务、签名或发布。结果位于 `app/build/test-results/testDebugUnitTest/` 和 `app/build/reports/lint-results-debug.html`。

日常迭代可直接运行 `./scripts/verify.sh`。先确认 `TV_ASR_PROFILE` 或 `.local/asr.json` 指向要验收的模型。若网络不稳定，可用 `./scripts/fetch-models.sh` 在构建前单独缓存语音文件。已有完整依赖缓存时可仅运行以下离线验证。

```sh
./gradlew --offline :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
python3 scripts/release.py
```

## 安装调试包

`./scripts/verify.sh` 运行单测、Lint 并生成 `app/build/outputs/apk/debug/app-debug.apk`。调试包与公开发布包签名不同，无法互相覆盖。切换前请查看[迁移与恢复说明](compatibility.md#排障与恢复)。

如需在 KD-55X80L 上调试，启用 ADB 调试并只授权自己的电脑。用 `adb devices -l` 核对设备号，再运行 `./scripts/verify.sh '电视设备号'`。脚本会检查机型、安装调试包、授予录音权限并打开应用。测试后可关闭调试。

## 模拟器回归

使用一次性、无个人数据的 ARM64 模拟器。推荐 `sdk_` 型号、1920 × 1080 横屏、320 dpi，关闭系统动画。镜像需支持 `uinput`、`run-as` 和 `toybox`。不要连接真实电视执行这些测试。初始化会安装测试应用、启用 Lab 无障碍服务并授予录音权限。听写测试临时更改系统默认识别服务，结束后恢复。用完请删除专用 AVD。

本地音频需要 FFmpeg。macOS 默认用 `say` 和 Tingting 声音生成。其他环境可把 `TEST_VOICE_DIR` 设为自备 WAV 文件夹的绝对路径。请使用以下合成口令，避免真人录音。

| 口令组 | 输入文件 | 语音内容 |
| --- | --- | --- |
| 共用 | `settings.wav` | 打开电视设置 |
| 共用 | `navigation.wav` | 打开星空图鉴，进入天文馆，查看木星详情 |
| `zh` | `lanzh.wav` | 查询电视的局域网地址 |
| `zh` | `playzh.wav` | 打开银河影视播放武林外传 |
| `mixed` | `localip.wav` | 我要查看本机的 IP 地址 |
| `mixed` | `mixed.wav` | 打开 OK 影视播放武林外传 |

中文 Zipformer 选择 `zh`。Dolphin 和 Qwen 选择 `mixed`，兼容旧脚本省略参数的写法。每组需要两条共用和两条专属样本。口令组选项仅控制测试，不影响构建时的模型选择。

```sh
adb devices -l
export AVD_SERIAL=emulator-5554
./scripts/prepare-test-audio.sh zh
./scripts/emulator-smoke.sh "$AVD_SERIAL" zh
```

把示例设备号替换为自己的模拟器。生成的 PCM 仅供本地使用，存于 `.local/test-audio/`。没有样本时仍可编译测试 APK，语音测试需准备样本后重新构建。脚本依次执行本机转写、界面焦点与配色、搜索与播放、虚拟遥控器、开屏弹窗、返回键、听写及离线启动。多步导航必须识别完整的「星空图鉴」，点播必须识别完整的「银河影视」或「OK影视」并保留片名。中文组不验证字母识别。IP 查询检查是否走本地处理。每轮必须出现对应的 PASS 或 passed 输出。测试包与日常 APK 分离。

## Sony 真机离线自动验收

使用已授权的 KD-55X80L，先按上文准备 JDK、SDK、语音配置和合成口令。使用专门的 ADB 服务时，在同一终端设置 `ANDROID_ADB_SERVER_PORT`。将下方占位符替换为 `adb devices -l` 中确认的设备号。

```sh
export TV_ASR_PROFILE=speech/examples/zipformer-ctc-small-zh.json
./scripts/prepare-test-audio.sh zh
./scripts/bravia-asr-smoke.sh '电视设备号' zh
```

脚本校验设备型号、两个测试包的应用 ID 和测试目标。它通过 `-PisolatedAsrTest=true` 临时构建包名带 `.asrtest` 的 Debug 变体和测试包，检测到同名包时停止。每轮在新进程中加载模型，检查合成口令、本机分派、模拟应用与片名选择。连续三轮均需出现 `offline=PASS` 和 `result=PASS`。测试不请求录音授权，不启用测试无障碍服务，不更改默认听写，不请求外部文字模型。

脚本退出时卸载本轮安装的两个包。若连接中断，重新连接后检查 `labs.satoru.tvagent.asrtest.test` 和 `labs.satoru.tvagent.asrtest` 是否残留。复核原应用版本、无障碍服务绑定及默认语音服务。测试包使用通常的 Debug 输出路径，日常安装前应按原配置重新构建。真人遥控器收音和播放仍需手动验证。

## 手机配对

接续模拟器回归，在使用默认模拟网络的全新测试环境运行。配对用 Debug 包必须没有已配置的接口。指定桌面 Chrome 或 Chromium 可执行文件的绝对路径。测试在独立浏览器会话运行，模型目录和连接测试使用模拟响应。

```sh
(cd tools/pairing && npm ci --ignore-scripts --no-audit --no-fund)
export CHROME_BIN='/Applications/Google Chrome.app/Contents/MacOS/Google Chrome'
node tools/pairing/phone-smoke.cjs "$AVD_SERIAL"
```

脚本从测试应用的缓存画面解码测试二维码，使用模拟器网络访问临时页面。核对首次拒绝显示、取消保存，第二次允许显示并确认推送，最后验证配置隔离与清除。测试会在一次性 Debug 包内留下模拟凭据，重新测试请使用全新环境。

## 可选的联网与实机检查

在 Lab 包上使用专用测试密钥时，可依次执行 `./scripts/zhipu.py "$AVD_SERIAL"` 和 `./scripts/smoke.sh "$AVD_SERIAL"`。脚本会请求真实服务，可能产生费用。不要把密钥当作参数。此项不属于 CI 或离线验收。

实机验证请按[兼容性清单](compatibility.md)逐项记录。至少测试一次冷启动真人口令、遥控器松键、退出接管、首页无目标时的搜索和真实播放器状态。请同时说明实际看到的结果以及没有覆盖的情形。
