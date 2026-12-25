# 更新记录

## v1.7（2026-12-25）

- 发布免编译整合包 [`xiao-guard-v1.7.zip`](https://github.com/xushanzhenxun2233/xiao-guard/releases/download/v1.7/xiao-guard-v1.7.zip)，包含 xsim 1.7、魈守护 1.3、SmsForwarder 官方 APK、Magisk 脚本、使用说明、解压与安装说明及 SHA-256 校验值。
- `xsim`：SIM PIN 自动输入（每次开机只提交一次、失败即停）、AES 加密存储与设置界面不回显明文、应用图标。
- `xiaoguard`：邮箱远控、短信转发器保活与体检、锁屏密码加密存储与界面不回显、远程重启后自动输入一次锁屏密码。
- `scripts/xgsim_remote_unlock.sh`：等 SIM READY/LOADED、排除 SIM PIN 界面、只输一次锁屏密码、按 `mCurrentFocus` 确认进入桌面。
- `scripts/xiaoguard_boot.sh`：绕过 ColorOS 对 `BOOT_COMPLETED` 的拦截，保证守护服务开机自启。
- README 补充「发行版（免编译）」入口与 7 条常见问题。

## v1.6（2026-12-25）

- 增加第三方 SmsForwarder 官方 APK（BSD 2-Clause）与归属说明。
- 增加图文使用说明、打码界面截图与视频制作参考文档。
- 源码与配置全面脱敏，移除真实凭据与本地绝对路径。
