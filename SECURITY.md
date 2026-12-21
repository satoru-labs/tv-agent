# 安全反馈与使用边界

## 私下报告

请私下联系将源码交给你的维护者。若代码托管页提供 **Security → Report a vulnerability**，可使用该入口。当前本地副本没有配置公开报告地址。缺少私密渠道时，仅公开询问联系方式，等维护者提供渠道后再发送细节。

请提供版本号、设备和系统版本、影响范围、最小化复现步骤及预期行为。使用虚构的接口、模拟密钥和无个人资料的测试设备。请勿公开密钥、配对链接、录音、界面原文或完整日志。若密钥可能泄漏，请先在提供商处撤销，再在电视上更新。

目前提供公开测试版。报告请注明所用版本、安装来源和构建方式，方便在当前源码上确认问题。没有承诺旧版回补或固定响应时限。

## 使用时

- 无障碍服务能读取可见界面并执行操作。请在场观察，遇到异常长按返回或按方向键接管。需要彻底停用时，在系统设置关闭服务并撤销录音权限。
- 模型输出和应用界面均不可信。敏感词过滤、目标包限制、当前控件复查和步数限制能降低误操作风险，仍可能出现错误。不要让助手处理支付、登录、授权、删除或个人资料。
- 模型目录查询会用到 API Key。粘贴密钥前先核对 HTTPS 主机。建议使用可单独撤销、设有额度限制的密钥。
- 手机配对只用于可信局域网。详细风险和保留期限见[隐私说明](PRIVACY.md)。调试包及 ADB 仅供可信开发环境，日常分发使用专用签名的 Release 包。

## 维护时

在隔离模拟器中复现问题。权限、网络请求、远程输入、密钥存储和任务动作的修改要覆盖拒绝、取消及错误路径。避免在拉取请求的 CI 中注入生产凭据。依赖升级需要核对来源、校验和及许可证，并复验 APK 内容。

## Reporting in English

Contact the maintainer privately through the channel where you obtained this source, or use private vulnerability reporting if the host offers it. No public reporting address is configured for this local copy. Ask for a private contact without disclosing details if necessary. Include the build, device, impact and a minimal example with synthetic data. Revoke exposed credentials at the provider first.
