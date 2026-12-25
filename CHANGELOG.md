# 更新记录

## v1.7.3（2026-12-25）

- `xiaoguard` 升级到 1.5：`MainActivity` 与 `CaptureActivity` 增加 `android:excludeFromRecents="true"`，主界面不再出现在系统「最近任务 / 多任务」列表中；守护前台服务照常运行，桌面图标仍可正常打开设置页。

## v1.7.2（2026-12-25）

- `xiaoguard` 升级到 1.4：新增「自定义检查邮箱间隔（秒，最短 10 秒）」开关，可填 10–3600 秒；关闭开关时维持原分钟间隔（默认 3 分钟）。主界面状态卡显示当前生效间隔。
- `GuardService` 拆分 `scheduleMailAlarm()` 与 `scheduleKeepAlive()`：修复两个闹钟互相推迟重排的问题；查邮件闹钟周期按 `mailIntervalMs()` 生效（自定义模式最短 10 秒），8 秒防冻结闹钟独立运行；`ACTION_CHECK_MAIL` 中的体检改为节流调用，避免高频查邮件时反复执行 root 体检。
- `Prefs` 新增 `customInterval()` / `intervalSec()` / `mailIntervalMs()`；`MainActivity` 新增开关与秒数输入框并联动启用状态。

## v1.7.1（2026-12-25）

- 修复 ColorOS 熄屏/后台时邮件远控指令不执行：定位为 HANS/OFreezer 在熄屏约 10 秒后将守护进程冻入 `do_freezer_trap`，而原有 60 秒闹钟只触发体检（`ACTION_CHECK`），IMAP 轮询线程在冻结期间停摆，必须亮屏打开 App 解冻后才执行。
- `GuardService`：新增 8 秒精确闹钟 `ACTION_KEEPALIVE`（持续触发 `unfreeze(reason: Alarm)`），并将原闹钟改为 `ACTION_CHECK_MAIL`（强制查邮件 + 体检）；`doMail()` 进入即先持 `WakeLock(120000)`；移除 `u <= lastUid` 的旧基线过滤，避免 QQ 邮箱 IMAP UID 复用导致新指令被静默跳过。
- `GuardReceiver`：闹钟广播期间补一份短时 `WakeLock` 桥接到前台服务。
- `scripts/xiaoguard_keepalive.sh`：新增 Magisk 进程存活兜底（每 30 秒检查，被杀自动拉起；补齐免冻结与电池白名单）。
- README 补充防冻结说明与常见问题 Q8。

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
