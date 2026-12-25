# 短信转发器（SmsForwarder）第三方组件

本目录打包的是第三方开源项目 **SmsForwarder（短信转发器）** 的官方发布 APK，用于配合「魈守护」实现短信/通知转发到邮箱。

| 项 | 内容 |
| --- | --- |
| 项目名称 | SmsForwarder（短信转发器） |
| 包名 | `cn.ppps.forwarder` |
| 版本 | `3.5.0.260224`（versionCode `300055`，arm64-v8a） |
| 文件 | `SmsForwarder_3.5.0.260224_arm64-v8a.apk`（16.7 MB） |
| 上游仓库 | https://github.com/pppscn/SmsForwarder |
| 发布页 | https://github.com/pppscn/SmsForwarder/releases |
| 开源协议 | BSD 2-Clause（见同目录 `LICENSE`） |
| 签名 | `CN=PPPSCN, OU=IDORMY, O=IDORMY, L=FUZHOU, ST=FUJIAN, C=CN`（官方签名，未修改） |

## 说明

- 该 APK 为上游官方发布版本，**未做任何修改**，仅作打包分发方便配合本项目使用。
- 版权归原作者 [pppscn](https://github.com/pppscn) 所有；使用、分发请遵守上游 BSD 2-Clause 协议及项目声明：
  - 仅用于测试和学习研究，禁止用于商业用途；
  - 上游声明见 https://github.com/pppscn/SmsForwarder 。
- 与本项目的关系：SmsForwarder 负责监听短信/来电/通知并按规则转发（例如转发到 QQ 邮箱）；「魈守护」负责保活、体检、异常自动修复，以及通过邮箱关键词远程控制手机。
- 详细配置见根目录 [README.md](../../README.md) 与 [docs/USAGE.md](../../docs/USAGE.md)。
