# 隐私与数据处理

适用于从本仓库构建的 TV Agent。使用前请了解无障碍权限的范围，再选择是否启用联网任务。第三方应用、输入法、模型服务和 Android 系统各自处理的数据由各自的隐私条款约束。

| 功能 | 电视处理的内容 | 离开电视的内容 |
| --- | --- | --- |
| 语音诊断和识别 | 录音最长 10 秒。诊断只测音量，[构建时选定的识别器](docs/speech.md)在本地完成转写。应用处理后清空持有的样本缓冲区。 | 助手不上传录音。 |
| 本地指令 | 读取局域网接口，或按名称匹配可启动应用。 | 查询本机 IP 和唯一匹配的直接启动无需联网规划。启动后的应用可能自行联网。 |
| 应用内听写 | 通过系统服务接收请求，检查录音授权并在本机识别。 | 结果文字交给请求应用。该应用可能将文字用于联网搜索。 |
| 联网规划 | 读取目标应用的无障碍树，筛去密码控件和识别出的敏感内容。 | 所选模型服务收到任务文字、候选或目标应用名、控件标签、粗略位置、可用动作和操作历史等必要摘要。 |
| 接口设置 | 本机保存名称、地址和模型 ID。每个完整接口地址分别使用 Android Keystore 管理的密钥加密 API Key。 | 填写地址和密钥后可自动请求模型目录。测试、查询和推理会向所选主机发送鉴权密钥。服务可看到网络来源，并可能记录请求或收费。 |

语音识别无需 API Key。复杂操作可能触发多轮[文字推理](docs/architecture.md#ai-调用)。应用不设置自有遥测或广告服务。运行日志可能含时间、按键、音量、状态码及动作类型。不要公开完整日志。应用不会主动发送屏幕截图、完整应用列表、控件路径或输入框已有内容。可见标签和口述文字仍可能包含个人信息，请避开账号、支付和私密页面。

## 手机配对

- 仅在可信家庭网络扫码。电视临时提供 HTTP 页面，二维码含一次性配对材料，可能包含配置名称、接口和模型。扫码本身不会直接返回已保存的 API Key。
- 配置内容和响应使用 AES-GCM 加密。页面脚本本身通过 HTTP 加载，网络中的篡改者可能替换脚本。无法确认网络可信时，请在电视上直接输入。
- 二维码最长有效 3 分钟。请比对两端六位确认码和服务商主机。查看已保存的密钥需要电视单独批准。推送后须在 60 秒内确认保存，取消或超时会丢弃草稿。
- 不要把二维码、完整配对地址或确认码发给其他人。操作后关闭手机页面，避免在共享设备上保存表单内容。

## 删除与退出

在设置中心清除单个接口的本机密钥。撤销服务端密钥、删除服务端记录或查询保留期，请联系所用服务商。电视系统设置中清除应用数据或卸载会删除本机配置。关闭无障碍服务可停止全局按键接管，撤销麦克风权限可停止录音。改过默认听写服务时，请先按[恢复步骤](docs/usage.md#应用内听写)还原。

调试脚本 `scripts/zhipu.py` 通过 ADB 在调试包私有目录短暂写入明文凭据，待服务连接或下次读取时加密导入。导入前或失败时暂存文件可能仍存在。只对受信任的设备使用，优先通过设置中心配置。更多信息见[安全说明](SECURITY.md)。

## English summary

Audio stays on the TV. Dictation returns text to the requesting app. Complex tasks send filtered transcripts, relevant app names, visible labels and action summaries to your selected provider. Sensitive text may survive filtering. Model discovery, connection tests and inference send your credential to the configured endpoint. QR pairing serves the page over HTTP and requires a trusted LAN. Remove credentials on the TV and revoke them separately at the provider.
