# 魈守护 · 魈 SIM 自动解锁

面向 **一加 Ace Pro（ColorOS 13 / Android 13，已 root + Magisk + LSPosed）** 的一套个人自用工具，包含两个部分：

| 组件 | 类型 | 作用 |
| --- | --- | --- |
| `xsim`（魈·SIM自动解锁） | LSPosed 模块（libxposed API 102） | 开机自动输入 SIM 卡 PIN（每次开机只提交一次，失败即停，防锁卡；支持双卡与设置界面） |
| `xiaoguard`（魈守护） | 普通 Android App（需要 root） | 短信转发器保活 / 异常自动修复 / 邮箱关键词远程指令（重启、解锁、截图、前置拍照、电量、充电限制、屏幕常亮等），并支持「远程重启后自动输入一次锁屏密码」 |

> 本项目仅为个人设备自动化学习与自用整理，按「现状」提供，不保证适用于其他机型或系统版本。

> 短信转发由第三方开源项目 **SmsForwarder（短信转发器）** 完成，官方 APK 已打包在 [`third_party/smsforwarder/`](third_party/smsforwarder/)（BSD 2-Clause，原作者 pppscn，未修改）。

---

## 支持机型与系统要求

### 实测环境

| 项目 | 实测值 |
| --- | --- |
| 机型 | 一加 Ace Pro（`OnePlus PGP110`） |
| 系统 | ColorOS `13.1.0.184(CN01)` / Android 13（API 33） |
| 架构 | `arm64-v8a`（仅 64 位） |
| 必要环境 | 已 root + Magisk（`/data/adb/service.d` 可执行）+ LSPosed（Zygisk 模式，libxposed API 102） |
| 网络 | 可访问 `imap.qq.com:993` 与 `smtp.qq.com:465` |

### 各组件兼容范围

| 组件 | 最低系统 | 目标系统 | 架构 | 额外依赖 |
| --- | --- | --- | --- | --- |
| `xsim` 1.7（魈·SIM自动解锁） | Android 8.0（API 26） | Android 13（API 33） | 通用（无 native 库） | LSPosed（Zygisk，libxposed API 102）；**Hook 路径针对 ColorOS / 一加 SystemUI 的 `KeyguardSimPinView`、`BaseKeyguardSimView` 编写** |
| `xiaoguard` 1.5（魈守护） | Android 8.0（API 26） | Android 13（API 33） | 通用（无 native 库） | root / Magisk 脚本；前台服务、通知与电池优化白名单；QQ 邮箱 IMAP/SMTP |
| `SmsForwarder` 3.5.0（第三方） | Android 4.4（API 19） | Android 13（API 33） | **仅 `arm64-v8a`** | 短信、通知权限；实际转发通道由用户配置 |

### 功能与环境的对应关系

| 功能 | 依赖条件 |
| --- | --- |
| 开机自动输入 SIM PIN | 仅 ColorOS / 一加 SystemUI（已实测）；其他品牌 ROM 的锁屏视图类名不同，需自行适配 Hook |
| 邮箱远控、短信转发器保活/体检 | Android 8.0+ 通用，需配置 QQ 邮箱与电池白名单 |
| 熄屏/后台仍执行远控指令 | 已针对 ColorOS HANS/OFreezer 做 8 秒精确闹钟防冻结；其他 ROM 的后台限制策略不同，需自行确认 |
| 开机自启、远程重启后自动输锁屏密码、解锁/截图/拍照/屏幕常亮 | **必须有 root 与 Magisk `service.d` 脚本** |
| 充电功率限制 / 充电上限 / 档位 | 依赖设备上已安装的对应充电控制模块（如 `charge-limit`），非所有机型具备 |
| 前置摄像头拍照 | 需设备具备前置摄像头并授予相机权限 |

### 未验证 / 不支持

- **仅在一加 Ace Pro + ColorOS 13 / Android 13 实测通过**；Android 14/15、ColorOS 14/15 及其他品牌 ROM 未实测，`minSdk 26` 只代表可安装，SystemUI Hook 与后台冻结行为需自行验证。
- **无 root / 无 Magisk / 无 LSPosed**：无法使用 SIM PIN 自动输入、开机脚本兜底、远程重启自动解锁、解锁/截图/充电控制等 root 功能；邮箱远控也会受 ROM 后台限制影响。
- **仅 32 位或 x86 架构设备**不支持 SmsForwarder（该 APK 仅含 `arm64-v8a`）。
- **iOS、HarmonyOS NEXT 等非 Android 系统不支持**。

---

## 界面预览

| 魈·SIM自动解锁 设置界面 | 魈守护 主界面（示例邮箱已打码） |
| --- | --- |
| ![xsim 设置界面](docs/screenshots/ui_xsim_settings.png) | ![魈守护主界面](docs/screenshots/ui_guard_main.png) |

- 详细图文使用说明：[docs/USAGE.md](docs/USAGE.md)

### 发行版（免编译）

无需自行构建时，可直接在 [Releases](../../releases/latest) 下载 **`xiao-guard-v1.7.zip`**，内含三个 APK（xsim 1.7、魈守护 1.5、SmsForwarder 官方版）、Magisk 开机脚本、使用说明与[解压与安装说明](https://github.com/xushanzhenxun2233/xiao-guard/releases/tag/v1.7)。解压后按说明依次安装即可，详见发行包内 `解压与安装说明.md`。

---

## 功能特性

### 1. 魈·SIM自动解锁（`xsim`）
- 通过 LSPosed 模块 Hook ColorOS 锁屏的 `KeyguardSimPinView` / `BaseKeyguardSimView`，开机自动填写并提交 SIM PIN。
- **防锁卡**：每次开机最多提交 1 次；提交前先在 SystemUI 的设备加密（DE）目录落盘标记，失败不重试。
- 设置界面：开关、SIM 卡 1 / 卡 2 PIN、卡槽模式（自动识别 / 强制卡 1 / 强制卡 2）、默认卡槽。
- **PIN 加密存储且界面不回显明文**：配置保存在模块 App 的 DE 存储（`xgsim.xml`）中，PIN 使用 AES 加密（密文前缀 `e1:`）；设置界面只显示「已设置（N 位）」，留空表示不修改。
- 通过 `directBootAware` 的 `ConfigProvider`（`content://com.xiao.simunlock.cfg/config`）把配置提供给 SystemUI 进程，并在 SystemUI DE 目录缓存加密后的配置，保证首次解锁前可用。
- 应用图标：`xsim/res/mipmap-*/ic_launcher.png`。

### 2. 魈守护（`xiaoguard`）
- 保活与体检：定时检查短信转发器进程、前台服务、通知监听、权限、电池优化白名单，异常自动修复并重启转发器。
- 邮箱远控（QQ 邮箱 IMAP/SMTP）：发邮件到守护邮箱，标题或正文包含「魈守护」+ 关键词即可执行指令并回执。
- 远程重启后自动解锁：仅通过邮件指令「魈守护 重启手机」触发——重启前写入 `pending_remote_unlock=true` 与 root-only 临时密码文件，开机后由 Magisk 脚本输入一次锁屏密码进入桌面；**本地开机/重启不会输入锁屏密码**。
- 锁屏密码可在 App 内更改（「锁屏密码」输入框，密码圆点显示、不回填明文、留空不修改），并与 SIM PIN 一样加密存储（`guard.xml` 中为密文）。
- 邮箱授权码、邮箱账号等均在 App 内填写，不写入代码。
- **不出现在多任务列表**：主界面与拍照透明页声明了 `excludeFromRecents="true"`，不会在系统「最近任务」中留下卡片；守护前台服务照常运行，仍可从桌面图标打开设置。
- **熄屏/后台防冻结**：ColorOS HANS/OFreezer 会在熄屏约 10 秒后把后台进程冻进 `do_freezer_trap`，root 广播与 `start-foreground-service` 都无法解冻，只有系统闹钟能触发 `unfreeze(reason: Alarm)`。守护内置 **8 秒精确闹钟**（`ACTION_KEEPALIVE`）持续保持进程解冻，并按检查间隔触发**强制查邮件闹钟**（`ACTION_CHECK_MAIL`），配合 `WakeLock` 保证熄屏状态下也能正常收指令；同时移除了「按 UID 大小跳过新邮件」的旧基线判断，避免 QQ 邮箱 UID 复用导致漏执行。

### 3. Magisk 开机脚本（`scripts/`）
| 脚本 | 说明 |
| --- | --- |
| `xgsim_remote_unlock.sh` | 远程重启后自动输入一次锁屏密码：消费 `pending_remote_unlock` 标记 → 读 root-only 临时密码并删除 → 等 `sys.boot_completed=1` → 等 SIM 卡 READY/LOADED → 确认不在 SIM PIN 界面 → 等锁屏界面 → 一次性 `input text` 锁屏密码 → 确认进入桌面 → 写结果文件供守护 App 记日志/发邮件 |
| `xiaoguard_boot.sh` | 守护开机自启兜底：ColorOS 会在 BOOT_COMPLETED 阶段拦截部分应用的后台启动，导致 App 自己的 `BootReceiver` 拉不起守护服务；该脚本在系统启动完成且用户首次解锁（CE 可用）后，以 root 身份 `am start-foreground-service` 拉起守护并重试，保证守护一定自启 |
| `xiaoguard_keepalive.sh` | 守护进程存活兜底：每 30 秒检查一次进程，被杀则以 root 拉起；并补齐 ColorOS 免冻结与电池白名单（防冻结主方案由 App 内 8 秒闹钟完成） |

---

## 目录结构

```
.
├── README.md
├── LICENSE
├── .gitignore
├── xsim/                       # LSPosed 模块（魈·SIM自动解锁）
│   ├── AndroidManifest.xml
│   ├── build.sh                # 使用 aapt2 + javac + d8 + zipalign + apksigner 构建
│   ├── assets/xposed_init
│   ├── meta/                   # libxposed API 102 模块声明（module.prop / scope.list / java_init.list）
│   ├── res/mipmap-*/ic_launcher.png
│   └── src/com/xiao/simunlock/
│       ├── XposedEntry.java    # 模块入口（extends XposedModule）
│       ├── Config.java         # 配置读写（DE 存储 + 加密）
│       ├── ConfigProvider.java # 供 SystemUI 读取配置的 ContentProvider
│       ├── Secret.java         # AES 加密工具
│       └── SettingsActivity.java
├── xiaoguard/                  # 魈守护 App
│   ├── AndroidManifest.xml
│   ├── build.sh
│   ├── add_dex.py
│   ├── res/
│   └── src/com/xiao/guard/
│       ├── GuardService.java   # 前台服务：体检/保活/邮箱指令/远程重启自动解锁
│       ├── MainActivity.java   # 设置界面
│       ├── Prefs.java          # DE 存储 + 密码加密迁移
│       ├── Unlock.java         # 解锁工具（只尝试一次）
│       ├── Secret.java         # AES 加密工具
│       ├── Imap.java / Smtp.java / Mime.java
│       ├── Battery.java / ScreenKeeper.java / Health.java / Repair.java
│       ├── FrontCamera.java / CaptureActivity.java
│       ├── Root.java / BootReceiver.java / GuardReceiver.java
│       └── ...
├── scripts/
│   ├── fetch_libxposed.sh      # 下载 libxposed API 102 编译期依赖
│   ├── xgsim_remote_unlock.sh
│   ├── xiaoguard_boot.sh
│   └── xiaoguard_keepalive.sh
└── third_party/
    └── smsforwarder/           # 第三方：短信转发器（SmsForwarder）官方 APK + 协议说明
        ├── SmsForwarder_3.5.0.260224_arm64-v8a.apk
        ├── LICENSE
        └── README.md
```

---

## 构建

### 依赖
- JDK 17
- Android build-tools 34（`aapt2`、`zipalign`、`d8`、`apksigner`）
- Android 13 platform `android.jar`（`platforms/android-13/android.jar`）
- libxposed API 102 编译期依赖（仅 `xsim` 需要）

构建脚本默认按下面的目录查找工具链，也可以用环境变量 `JDK`、`BT`、`AJ` 覆盖：

```
tools/jdk17/jdk-17.0.2
tools/bt34/android-14
tools/plat33/android-13/android.jar
```

### 构建 xsim
```bash
# 1) 下载 libxposed API 102（解出 classes.jar 到 xsim/lib/api102/classes.jar）
bash scripts/fetch_libxposed.sh

# 2) 构建
bash xsim/build.sh
# 产物: xsim/XiaoSimUnlock.apk
```

### 构建 xiaoguard
```bash
bash xiaoguard/build.sh
# 产物: xiaoguard/XiaoGuard.apk
```

> 首次构建会自动生成调试签名用的 `*.jks`（已在 `.gitignore` 中忽略，不会提交）。正式发布请自行替换签名。

---

## 安装与配置

### 1. 魈·SIM自动解锁（xsim）
1. 安装 `XiaoSimUnlock.apk`。
2. 在 LSPosed 管理器中启用模块，作用域勾选 **系统界面（com.android.systemui）**（模块声明了静态作用域，通常会自动勾选）。
3. 打开「魈·SIM自动解锁」设置：开启开关，填写 SIM 卡 1 PIN（卡 2 可选），选择卡槽模式（不确定选「自动识别」），保存。
4. 重启手机验证：开机应自动提交 SIM PIN 并进入系统；日志位于 `/data/user_de/0/com.android.systemui/files/xg_sim_unlock.log`（同时写入 LSPosed 日志）。

### 1.5 短信转发器（SmsForwarder，第三方）
1. 安装 `third_party/smsforwarder/SmsForwarder_3.5.0.260224_arm64-v8a.apk`（或从上游 [Releases](https://github.com/pppscn/SmsForwarder/releases) 下载最新版）。
2. 打开 App，按需授予短信、通知、通话等权限，配置「发送通道」（如 QQ 邮箱 SMTP）与「转发规则」（如短信 → 邮箱）。
3. 在系统设置中允许其自启动/后台运行；「魈守护」会定时体检并在异常时自动重启它。
4. 本目录 APK 为上游官方签名版本，未做任何修改；版权归原作者 pppscn 所有，协议为 BSD 2-Clause。

### 2. 魈守护（xiaoguard）
1. 安装 `XiaoGuard.apk`，打开 App。
2. 填写：
   - 远程指令邮箱（QQ 邮箱账号）与 IMAP/SMTP 授权码
   - 允许发指令的邮箱（可选，多个用逗号分隔）
   - 检查邮箱间隔（分钟，默认 3）；勾选「自定义检查邮箱间隔（秒，最短 10 秒）」后可改为秒级间隔（10–3600 秒，默认 10 秒），分钟输入框自动置灰
   - **锁屏密码**（仅数字，远程重启后自动解锁用；已设置时留空表示不修改）
3. 点击「保存并启动守护」，按提示授予通知、相机等权限。
4. 邮箱远控要求手机可访问 `imap.qq.com:993` / `smtp.qq.com:465`（其他邮箱服务商需自行修改 `Imap.java` / `Smtp.java` 中的服务器地址）。

### 3. 部署 Magisk 开机脚本
```bash
adb push scripts/xgsim_remote_unlock.sh /data/local/tmp/
adb push scripts/xiaoguard_boot.sh /data/local/tmp/
adb push scripts/xiaoguard_keepalive.sh /data/local/tmp/
adb shell "su -c 'cp /data/local/tmp/*.sh /data/adb/service.d/ && chmod 755 /data/adb/service.d/*.sh && chown root:root /data/adb/service.d/*.sh'"
```
- 脚本在 Magisk 的 `service.d` 中开机执行（root 权限）。
- 日志：`/data/local/tmp/xg_remote_unlock.log`、`/data/local/tmp/xiaoguard_boot.log`、`/data/local/tmp/xiaoguard_keepalive.log`。

---

## 邮箱远程指令（魈守护）

发邮件到守护邮箱，标题或正文包含「魈守护」+ 关键词（示例：`魈守护 重启手机`）：

| 关键词 | 作用 |
| --- | --- |
| `重启手机` | 重启手机；**仅此指令**会触发开机后自动输入一次锁屏密码 |
| `解锁` / `进入桌面` | 解锁并回桌面（只尝试一次） |
| `截图` / `截屏` | 截图并发送到指定/默认邮箱 |
| `拍照` / `自拍` | 前置摄像头拍照并发送 |
| `屏幕常亮` / `恢复锁屏` | 控制自动锁屏时间（结束后恢复原值） |
| `重启` | 重启短信转发器 |
| `修复` / `保活` | 重新授权并重启转发器 |
| `状态` / `体检` / `自检` | 回复转发器健康状态 |
| `手机电量` | 电量、温度、充电功率、限制状态 |
| `限制充电 30W` / `充电上限 80` / `取消充电上限` / `充电档位 3` / `充电状态` | 充电控制（依赖设备对应的充电模块） |
| `帮助` / `help` | 回复指令说明 |

---

## 安全与隐私说明

- **不包含任何真实凭据**：本仓库源码中不含邮箱账号、授权码、SIM PIN、锁屏密码、设备序列号等；所有敏感配置均在设备端填写。
- **防锁卡**：SIM PIN 每次开机只提交 1 次，失败不重试；远程解锁脚本遇到 SIM PIN 界面会跳过，不会把锁屏密码输入到 SIM 解锁框。
- **只输一次**：远程重启后的锁屏密码只尝试 1 次，不重试，避免密码错误次数累积。
- **加密存储**：SIM PIN 与锁屏密码使用 AES 加密后保存（`e1:` 前缀），界面不回填、不显示明文；远程重启前写入的 root-only 临时密码文件（`/data/adb/xg_unlock_pin`，0600）会被脚本读完立即删除。
- **本地重启不输入锁屏密码**：只有邮件指令「重启手机」写入 `pending_remote_unlock=true` 后，开机脚本才会执行自动解锁。
- **明文风险提示**：`Secret.java` 使用内置混淆密钥的 AES-128-ECB，目的是避免配置文件中出现明文、界面不回显明文，并非抵御逆向的强安全方案；如需要更高安全性请改用 Android Keystore（注意首次解锁前的可用性限制）。
- 截图、拍照、邮箱远控等功能会涉及个人隐私，请仅在自己的设备上合法合规使用。

---

## 常见问题

<details>
<summary><b>Q1：为什么本地重启没有自动输入锁屏密码？</b></summary>

A：这是刻意设计。只有邮件指令「魈守护 重启手机」才会写入 `pending_remote_unlock=true` 与 root-only 临时密码文件；本地开机/重启不会触发自动解锁，避免误触与密码尝试次数累积。

</details>

<details>
<summary><b>Q2：开机卡在 SIM PIN 界面，会自动用锁屏密码尝试吗？</b></summary>

A：不会。`xgsim_remote_unlock.sh` 会先等 `gsm.sim.state` 为 READY/LOADED（明确排除 `NOT_READY`），并通过 `uiautomator dump` 确认不在 SIM PIN 界面；若是 SIM PIN 界面则直接跳过，写结果文件告知「SIM PIN 尚未解锁」，SIM PIN 由 `xsim` 模块单独处理。

</details>

<details>
<summary><b>Q3：为什么 SIM PIN 每次开机只提交一次？</b></summary>

A：防锁卡。提交前先在 SystemUI 的 DE 目录落盘 `xg_sim_tried_<boot_id>` 标记，最多提交 1 次，失败即停不重试；远程解锁脚本同样只尝试一次锁屏密码。

</details>

<details>
<summary><b>Q4：守护 App 开机没有自启怎么办？</b></summary>

A：ColorOS 会在 `BOOT_COMPLETED` 阶段拦截部分新装应用的后台启动，导致 App 自身的 `BootReceiver` 拉不起服务。部署 `scripts/xiaoguard_boot.sh` 到 `/data/adb/service.d/` 后，系统启动完成且 CE 可用时会以 root `am start-foreground-service` 兜底拉起并重试；排查看 `/data/local/tmp/xiaoguard_boot.log`。

</details>

<details>
<summary><b>Q5：怎么修改 SIM PIN 或锁屏密码？会不会明文保存？</b></summary>

A：在「魈·SIM自动解锁」设置页或「魈守护」主界面输入新 PIN / 锁屏密码保存即可；已设置时输入框不回填明文，留空表示不修改。两者均以 AES 加密后保存（密文前缀 `e1:`），配置与界面都不出现明文；但 `Secret.java` 使用内置混淆密钥，仅防明文泄露，不是抵御逆向的强安全方案。

</details>

<details>
<summary><b>Q6：远程重启后没收到「已自动输入锁屏密码」回执？</b></summary>

A：先看 `/data/local/tmp/xg_remote_unlock.log` 与 `/data/user_de/0/com.xiao.guard/files/remote_unlock_result.txt`。守护服务 `doHealth()` 会补发结果邮件；常见原因是 SIM 卡未 READY、仍停在 SIM PIN 界面或系统策略干扰焦点判断，结果文件会写明具体原因与当前焦点。

</details>

<details>
<summary><b>Q7：可以用 QQ 以外的邮箱吗？</b></summary>

A：当前 `Imap.java` / `Smtp.java` 默认写死 `imap.qq.com:993` 与 `smtp.qq.com:465`，其他服务商需自行修改服务器地址与端口；邮箱账号与授权码均在 App 内填写，不写入代码。

</details>

<details>
<summary><b>Q8：怎么把邮箱检查间隔调到 10 秒？</b></summary>

A：在「魈守护」主界面勾选「自定义检查邮箱间隔（秒，最短 10 秒）」，填入 10–3600 秒后点「保存并启动守护」即可；主界面状态卡会显示当前生效的间隔（如 `10 秒（自定义）`）。关闭该开关后恢复按分钟检查。注意：间隔越短 IMAP 连接越频繁，过短可能触发邮箱服务器限流，建议日常使用 30–60 秒或 1 分钟。

</details>

<details>
<summary><b>Q9：熄屏或不打开魈守护时，远程指令不执行怎么办？</b></summary>

A：这是 ColorOS HANS/OFreezer 冻结后台进程导致的（logcat 可见 `freeze uid:... com.xiao.guard scene: LcdOff` 与 `do_freezer_trap`），root 广播、`start-foreground-service` 均无法解冻，只有系统闹钟能触发 `unfreeze(reason: Alarm)`。v1.7.1 起守护内置 8 秒精确保活闹钟 + 按间隔强制查邮件闹钟，并在查邮件前先拿 `WakeLock`；同时部署 `scripts/xiaoguard_keepalive.sh` 做进程被杀后的自动拉起。升级守护 APK 并重启手机后，熄屏状态应能在 1 个检查周期内执行指令。若仍不执行，先确认「检查邮箱间隔」不要过大、电池优化白名单已放行、且 `dumpsys alarm | grep com.xiao.guard.action` 中能看到 `CHECK_MAIL` 与 `KEEPALIVE` 两个闹钟。

</details>

---

## 免责声明

本项目仅供学习交流与个人设备自动化使用。修改系统组件、使用 root / LSPosed / Magisk 脚本存在风险（包括但不限于 SIM 卡锁死、系统不稳定、数据丢失），使用前请确认你了解相关风险并自行承担后果。请勿将本工具用于未经授权的设备或侵犯他人隐私的用途。请确保自己有救砖能力，使用转发功能可能会触发安全风险如账号被盗等造成的损失请自行承担

## 许可证

[MIT](LICENSE)
