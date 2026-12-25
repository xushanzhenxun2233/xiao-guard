# 魈·SIM自动解锁 + 魈守护 使用说明

> 适用设备：一加 Ace Pro（ColorOS 13 / Android 13，已 root，已安装 Magisk 与 LSPosed，启用 Zygisk）。
> 组件版本：`魈·SIM自动解锁（xsim）1.7`、`魈守护（xiaoguard）1.5`、Magisk 脚本 `xgsim_remote_unlock.sh` + `xiaoguard_boot.sh` + `xiaoguard_keepalive.sh`。
> 魈守护主界面已声明 `excludeFromRecents="true"`，不会出现在系统「最近任务 / 多任务」列表中；桌面图标可正常打开，守护前台服务照常运行。

---

## 〇、支持机型与系统

| 项目 | 说明 |
| --- | --- |
| 实测机型 / 系统 | 一加 Ace Pro（`OnePlus PGP110`）、ColorOS `13.1.0.184(CN01)` / Android 13（API 33）、`arm64-v8a` |
| 必要环境 | 已 root + Magisk（`/data/adb/service.d`）+ LSPosed（Zygisk，libxposed API 102）；手机可访问 `imap.qq.com:993` / `smtp.qq.com:465` |
| xsim 1.7 | minSdk 26（Android 8.0+），targetSdk 33；Hook 针对 ColorOS / 一加 SystemUI 的 `KeyguardSimPinView`、`BaseKeyguardSimView` |
| xiaoguard 1.5 | minSdk 26（Android 8.0+），targetSdk 33；需 root + 电池白名单；已内置 ColorOS HANS/OFreezer 防冻结（8 秒精确闹钟） |
| SmsForwarder 3.5.0 | minSdk 19（Android 4.4+），targetSdk 33；**仅 `arm64-v8a`** 64 位 |

**功能依赖**：SIM PIN 自动输入仅适配 ColorOS / 一加；开机自启、远程重启自动输入锁屏密码、解锁/截图/拍照/屏幕常亮需要 root + Magisk 脚本；充电功率/上限指令依赖设备已安装的对应充电控制模块（如 `charge-limit`）；前置拍照需相机权限。

**未验证 / 不支持**：Android 14/15 与 ColorOS 14/15、其他品牌 ROM 未实测（`minSdk 26` 仅代表可安装，SystemUI Hook 与后台冻结策略需自行验证）；无 root/Magisk/LSPosed、仅 32 位或 x86 架构、iOS / HarmonyOS NEXT 均不支持完整功能。

---

## 一、整体组成

| 组件 | 作用 | 安装位置 |
| --- | --- | --- |
| 短信转发器（SmsForwarder，第三方开源） | 监听短信/来电/通知并按规则转发到邮箱等；APK 已打包在 `third_party/smsforwarder/` | 普通 App（需授予短信/通知权限） |
| 魈·SIM自动解锁（xsim） | LSPosed 模块：开机自动输入 SIM 卡 PIN（每次开机仅 1 次，防锁卡） | 普通 App + LSPosed 作用域「系统界面」 |
| 魈守护（xiaoguard） | 短信转发器保活/自动修复 + QQ 邮箱关键词远程指令 + 远程重启后自动输锁屏密码 | 普通 App（需 root） |
| `xgsim_remote_unlock.sh` | 远程重启后自动输入一次锁屏密码（仅远程重启触发） | `/data/adb/service.d/`（root 755） |
| `xiaoguard_boot.sh` | 守护开机自启兜底（绕过 ColorOS 自启动拦截） | `/data/adb/service.d/`（root 755） |
| `xiaoguard_keepalive.sh` | 守护进程存活兜底（被杀自动拉起 + 免冻结/电池白名单） | `/data/adb/service.d/`（root 755） |

---

## 二、首次配置步骤

### 1. 安装并启用「魈·SIM自动解锁」
1. 安装 `XiaoSimUnlock.apk`。
2. 打开 **LSPosed 管理器 → 模块**，启用「魈·SIM自动解锁」，作用域勾选 **系统界面（com.android.systemui）**（模块声明了静态作用域，一般会自动勾选）。
3. 打开桌面「魈·SIM自动解锁」设置界面：
   - 勾选 **开机自动输入 SIM PIN（每次开机最多尝试 1 次）**；
   - **SIM 卡 1 PIN**：输入 SIM 卡的 PIN 码（4–8 位数字）；已设置过会显示「已设置，留空表示不修改」，**留空不会清空原 PIN**，输入新 PIN 才会覆盖；
   - **SIM 卡 2 PIN**：没插第二张卡可留空；
   - **卡槽选择模式**：不确定选「自动识别（按实际卡槽）」，单卡可固定「强制使用 SIM 卡 1」；
   - **无法识别卡槽时的默认卡槽**：默认 SIM 卡 1；
   - 点击 **保存设置**。
4. 重启手机验证：开机后 SIM 卡 PIN 应自动提交并进入系统。
   - 验证日志：`/data/user_de/0/com.android.systemui/files/xg_sim_unlock.log`
   - 正常日志顺序：`config loaded from cache` → `resolved slot=0 key=pin1 mode=...` → `boot flag written: ...xg_sim_tried_<本次boot_id>` → `auto-submit: injecting PIN and submitting (slot=0, simState=2)` → `checkSimPikOrPuk invoked`。
   - 也可在 LSPosed 日志中搜索 `XiaoSimUnlock` 查看。

> 如果 LSPosed 里没勾选「系统界面」，模块不会生效。每次开机只尝试一次，**不要反复重启测试**，以免 SIM 卡被锁。

### 2. 配置「魈守护」
打开「魈守护」App：

| 界面项 | 填写说明 |
| --- | --- |
| 远程指令邮箱（Pro 上的 QQ 邮箱账号） | 守护使用的 QQ 邮箱账号，如 `your-account@qq.com`（需开启 IMAP/SMTP 服务） |
| IMAP/SMTP 授权码 | QQ 邮箱设置 → 账户 → 生成授权码（不是 QQ 密码），密码圆点显示 |
| 允许发指令的邮箱 | 允许给守护发指令的邮箱，多个用逗号分隔；留空则默认只允许上面的守护邮箱自己 |
| 检查邮箱间隔（分钟） | 默认 3 分钟，建议 1–3 分钟；勾选「自定义检查邮箱间隔（秒，最短 10 秒）」后可填 10–3600 秒（最短 10 秒），此时分钟输入框置灰 |
| **锁屏密码（远程重启后自动解锁用，仅数字）** | 手机锁屏密码（4–12 位数字）。已设置时显示「已设置（6 位，留空表示不修改）」，**留空不修改**，输入新密码才覆盖；界面不回显明文 |
| 转发器异常时自动修复并重启 | 建议勾选 |
| 自动修复后发邮件通知我 | 建议勾选 |
| 收到指令后回执邮件 | 建议勾选 |

填写完成后点击 **保存并启动守护**，按提示授予通知权限、相机权限（拍照指令需要），并允许后台运行/忽略电池优化。

主界面按钮：
- **保存并启动守护**：保存所有配置并启动前台守护服务；
- **停止守护**：停止服务；
- **立即体检**：立刻检查转发器、权限、白名单状态；
- **立即检查邮箱**：立刻拉取一次指令邮件；
- **测试发信**：给自己发一封测试邮件，验证账号/授权码；
- **查看日志**：查看最近运行日志（自动解锁结果、指令执行、修复记录等）。

### 3. 部署 Magisk 开机脚本
把 `scripts/` 下的三个 `.sh` 放到 `/data/adb/service.d/` 并设置 root 755 权限：

```bash
adb push scripts/xgsim_remote_unlock.sh /data/local/tmp/
adb push scripts/xiaoguard_boot.sh /data/local/tmp/
adb shell "su -c 'cp /data/local/tmp/*.sh /data/adb/service.d/ && chmod 755 /data/adb/service.d/*.sh && chown root:root /data/adb/service.d/*.sh'"
```

脚本日志：
- 远程重启自动解锁：`/data/local/tmp/xg_remote_unlock.log`
- 守护开机自启：`/data/local/tmp/xiaoguard_boot.log`

> `xiaoguard_boot.sh` 在系统启动完成、首次解锁（CE 存储可用）后，由 root 直接执行 `am start-foreground-service` 拉起守护服务，用来兜底 ColorOS 拦截 `BOOT_COMPLETED` 导致守护不自启的问题。

---

## 三、界面说明

### 1. 「魈·SIM自动解锁」设置界面
- **开关**：开机是否自动输入 SIM PIN。
- **状态行**：`本次开机已尝试：是/否 | 模式：...`，以及 `SIM 卡1 PIN：已设置（6 位）/未设置 | SIM 卡2 PIN：...`。
- **SIM 卡 1 PIN / SIM 卡 2 PIN**：密码输入框（圆点显示）。已设置的 PIN 不会回填到输入框，只显示「已设置，留空表示不修改（输入新 PIN 可覆盖）」。
- **卡槽选择模式**：自动识别 / 强制 SIM 卡 1 / 强制 SIM 卡 2。
- **无法识别卡槽时的默认卡槽**：SIM 卡 1 / SIM 卡 2。
- **保存设置**：保存后自动通知 SystemUI 刷新配置缓存；Toast 显示「已保存配置（PIN 已加密存储）」。
- 底部安全提示：每次开机只提交一次 PIN，失败立即停止，不会反复尝试导致 SIM 卡锁死；PIN 密文保存，界面不回显明文。

### 2. 「魈守护」主界面
- **顶部状态卡**：守护服务运行状态、Root 权限、邮箱账号、最近体检时间、转发器状态（进程/前台服务/通知监听/短信权限/通知权限/电池优化白名单）、邮箱检查结果。
- **远程指令邮箱 / 授权码 / 允许发指令邮箱 / 检查间隔**：见上表。
- **锁屏密码**：密码圆点输入框，已设置时只显示「已设置（N 位，留空表示不修改）」。
- **三个勾选项**：自动修复、修复通知、指令回执。
- **操作按钮**：保存并启动守护 / 停止守护 / 立即体检 / 立即检查邮箱 / 测试发信 / 查看日志。
- **指令说明**：界面内置指令列表。
- **最近日志**：显示最近运行记录（远程重启自动解锁结果、收到的指令、修复记录等）。

---

## 四、邮箱远程指令

用任意邮箱给「远程指令邮箱」发邮件，**标题或正文包含「魈守护」+ 关键词**即可（例如标题：`魈守护 重启手机`）。执行结果会回执到发件邮箱。

| 关键词 | 功能说明 |
| --- | --- |
| `重启手机` | 重启手机；**仅此指令**会写入远程重启标记，开机后自动输入一次锁屏密码进入桌面 |
| `解锁` / `进入桌面` / `回桌面` | 解锁并回到桌面（只尝试一次，不重试） |
| `截图` / `截屏` | 截图并发送到指定/默认邮箱 |
| `拍照` / `自拍` / `前置` | 前置摄像头拍照并发送到邮箱 |
| `屏幕常亮` | 保持屏幕常亮不自动锁屏 |
| `恢复锁屏` / `恢复锁屏 30` / `锁屏时间 30` | 恢复自动锁屏或设置自动锁屏秒数（5–3600 秒） |
| `重启` | 重启短信转发器并回复健康状态 |
| `修复` / `保活` | 重新授权并重启转发器 |
| `状态` / `体检` / `自检` | 回复转发器健康状态 |
| `手机电量` / `电量` / `电池` | 回复电量、温度、充电功率、限制状态 |
| `限制充电 30W` | 设置充电功率上限 |
| `充电上限 80` | 充到 80% 停止充电 |
| `取消充电上限` / `关闭充电限制` | 取消充电限制 |
| `充电档位 3` / `充电档位自动` | 手动设置充电档位 / 自动 |
| `充电状态` | 回复充电模块详细状态 |
| `帮助` / `help` | 回复指令说明 |

> 远程指令邮件由守护服务定时检查邮箱（间隔见设置），执行后回执主题为「【魈守护】指令回执」；远程重启后的解锁结果会另发主题为「【魈守护】远程重启后自动解锁」的邮件。

---

## 五、远程重启自动解锁流程

1. 发送邮件 `魈守护 重启手机`。
2. 守护收到指令：写入 `pending_remote_unlock=true`，并把锁屏密码写到 root-only 临时文件 `/data/adb/xg_unlock_pin`（0600），约 5 秒后重启。
3. 开机后 `xgsim_remote_unlock.sh` 检测到标记：
   - 立即把标记改回 `false`（只执行一次）；
   - 读取临时密码并**立即删除**该文件；
   - 等 `sys.boot_completed=1`，等 SIM 卡状态变为 `READY/LOADED`（由 xsim 自动提交 SIM PIN）；
   - 若仍在 SIM PIN 界面则**跳过**（不会把锁屏密码输入到 SIM 解锁框）；
   - 等锁屏界面出现，唤醒并上滑，一次性 `input text` 锁屏密码，按 HOME，确认当前焦点是桌面 Launcher；
   - 结果写入 `/data/user_de/0/com.xiao.guard/files/remote_unlock_result.txt`。
4. 守护启动后读取结果文件：写日志并发邮件「【魈守护】远程重启后自动解锁」，内容为「已自动输入锁屏密码并进入桌面」。
5. **本地开机/重启**：没有 `pending_remote_unlock` 标记，脚本直接退出，**不会输入锁屏密码**。

注意：
- 解锁后 15 秒无操作，屏幕会按系统自动锁屏时间熄灭并重新上锁，这是正常现象；首次解锁已使 CE 存储可用，转发器与远程指令不受影响。
- 远程指令「解锁」仍可随时再输入一次锁屏密码。
- 若结果邮件显示「未设置锁屏密码，跳过自动解锁」，请在魈守护里重新设置锁屏密码。

---

## 六、修改 SIM PIN / 锁屏密码

- **改 SIM PIN**：打开「魈·SIM自动解锁」→ 在 SIM 卡 1 PIN 输入框直接输入新 PIN（留空则保持原值）→ 保存设置。
- **改锁屏密码**：先在系统设置里改手机锁屏密码，再打开「魈守护」→ 在「锁屏密码」输入框输入新的锁屏密码 → 点「保存并启动守护」（或任意保存操作）。
- 两处密码均加密存储（密文前缀 `e1:`），界面不回填明文；旧版明文配置会在首次启动时自动迁移为密文。

---

## 七、安全与注意事项

1. **防锁卡**：SIM PIN 每次开机只提交一次，失败不重试；请确认 PIN 填写正确后再重启。SIM 卡 PIN 连续输错会触发 PUK 锁定，PUK 输错 10 次会永久锁卡，请谨慎操作。
2. **锁屏密码只试一次**：远程解锁/解锁指令均只尝试一次，不重试，避免错误次数累积。
3. **两套密码独立**：SIM PIN 与锁屏密码是两套独立密码，脚本/守护不会用锁屏密码去尝试 SIM PIN。
4. **本地重启不输锁屏密码**：只有邮件指令「重启手机」才会触发自动解锁。
5. **加密说明**：`Secret.java` 使用内置混淆密钥的 AES-128-ECB，用于避免配置文件中出现明文以及界面不回显明文，并非防逆向的强安全方案；请妥善保管手机与 root 权限。
6. **邮箱授权码**：请使用 QQ 邮箱授权码而非 QQ 密码；授权码泄露等同于邮箱可被登录，请勿外传。
7. **截图/拍照/邮箱远控**：涉及个人隐私，请仅用于自己的设备并遵守法律法规。

---

## 八、常见问题

**Q1：重启后 SIM PIN 没有自动输入？**
- 检查 LSPosed 中模块是否启用、作用域是否勾选「系统界面」；
- 查看 `/data/user_de/0/com.android.systemui/files/xg_sim_unlock.log` 是否有 `auto-submit` 日志；
- 查看 LSPosed 日志搜索 `XiaoSimUnlock` 是否有 `hooked ...KeyguardSimPinView.checkSimPikOrPuk`；
- 确认设置界面已开启开关且 PIN 已设置（状态行显示「SIM 卡1 PIN：已设置」）；
- 确认卡槽模式与 SIM 卡实际卡槽一致（单卡可试「强制使用 SIM 卡 1」）。

**Q2：远程重启后停在锁屏密码界面？**
- 查看 `/data/local/tmp/xg_remote_unlock.log` 最后几行：
  - `no valid lock password configured` → 魈守护里未设置锁屏密码；
  - `sim pin screen still showing` → SIM PIN 未解锁（检查 xsim 模块）；
  - `unlock not confirmed` → 锁屏密码与手机实际锁屏密码不一致，或界面未出现锁屏（可看日志里的当前焦点）。
- 查看邮箱「【魈守护】远程重启后自动解锁」回执内容。

**Q3：重启后魈守护没有自启？**
- 已由 `/data/adb/service.d/xiaoguard_boot.sh` 兜底：等首次解锁后以 root 拉起守护；
- 查看 `/data/local/tmp/xiaoguard_boot.log` 是否出现 `guard started by root boot script`；
- 确认脚本存在且权限为 755 root：`ls -la /data/adb/service.d/`；
- 若日志为 `guard start failed`，检查 Magisk 是否授予了 root、`su -c am start-foreground-service ...` 是否可用。

**Q4：邮箱指令没反应，必须亮屏打开魈守护才执行？**
- 这是 ColorOS HANS/OFreezer 冻结后台进程导致（logcat 可见 `freeze uid:... com.xiao.guard scene: LcdOff`、`do_freezer_trap`）；v1.7.1 起守护内置 8 秒精确保活闹钟 + 强制查邮件闹钟，并部署 `xiaoguard_keepalive.sh` 兜底，升级并重启后熄屏也能执行；
- 魈守护主界面点「立即检查邮箱」看结果；
- 确认发件邮箱在「允许发指令的邮箱」里（或留空），标题/正文含「魈守护」+ 关键词；
- 确认守护邮箱的 IMAP/SMTP 已开启、授权码正确（可用「测试发信」验证发信）；
- 确认「检查邮箱间隔」不要过大；`dumpsys alarm | grep com.xiao.guard.action` 应能看到 `CHECK_MAIL` 与 `KEEPALIVE` 两个闹钟；
- 查看「查看日志」与状态卡中的「邮箱检查」结果。

**Q5：怎么完全卸载/恢复？**
1. 在 LSPosed 管理器中停用「魈·SIM自动解锁」模块并卸载 App；
2. 卸载「魈守护」；
3. 删除 `/data/adb/service.d/xgsim_remote_unlock.sh`、`/data/adb/service.d/xiaoguard_boot.sh`、`/data/adb/service.d/xiaoguard_keepalive.sh` 及 `/data/adb/xg_unlock_pin`、`/data/local/tmp/xg_*` 日志；
4. 重启手机。

---

## 九、文件与日志路径速查

| 路径 | 说明 |
| --- | --- |
| `/data/user_de/0/com.android.systemui/files/xg_sim_unlock.log` | xsim 自动输入 SIM PIN 日志 |
| `/data/user_de/0/com.android.systemui/files/xg_sim_cfg.properties` | SystemUI 侧加密配置缓存 |
| `/data/user_de/0/com.xiao.simunlock/shared_prefs/xgsim.xml` | xsim 模块配置（DE 存储，PIN 密文） |
| `/data/user_de/0/com.xiao.guard/shared_prefs/guard.xml` | 魈守护配置（DE 存储，锁屏密码密文） |
| `/data/user_de/0/com.xiao.guard/files/remote_unlock_result.txt` | 开机脚本写入的自动解锁结果 |
| `/data/local/tmp/xg_remote_unlock.log` | 远程重启自动解锁脚本日志 |
| `/data/local/tmp/xiaoguard_boot.log` | 守护开机自启脚本日志 |
| `/data/local/tmp/xiaoguard_keepalive.log` | 守护进程存活兜底日志 |
| `/data/adb/service.d/xgsim_remote_unlock.sh` | 远程重启自动解锁脚本 |
| `/data/adb/service.d/xiaoguard_boot.sh` | 守护开机自启脚本 |
| `/data/adb/service.d/xiaoguard_keepalive.sh` | 守护进程存活兜底脚本 |
| `/data/adb/xg_unlock_pin` | 远程重启前临时锁屏密码（0600 root，脚本读完即删） |
