# 魈守护 · 魈 SIM 自动解锁

面向 **一加 Ace Pro（ColorOS 13 / Android 13，已 root + Magisk + LSPosed）** 的一套个人自用工具，包含两个部分：

| 组件 | 类型 | 作用 |
| --- | --- | --- |
| `xsim`（魈·SIM自动解锁） | LSPosed 模块（libxposed API 102） | 开机自动输入 SIM 卡 PIN（每次开机只提交一次，失败即停，防锁卡；支持双卡与设置界面） |
| `xiaoguard`（魈守护） | 普通 Android App（需要 root） | 短信转发器保活 / 异常自动修复 / 邮箱关键词远程指令（重启、解锁、截图、前置拍照、电量、充电限制、屏幕常亮等），并支持「远程重启后自动输入一次锁屏密码」 |

> 本项目仅为个人设备自动化学习与自用整理，按「现状」提供，不保证适用于其他机型或系统版本。

> 短信转发由第三方开源项目 **SmsForwarder（短信转发器）** 完成，官方 APK 已打包在 [`third_party/smsforwarder/`](third_party/smsforwarder/)（BSD 2-Clause，原作者 pppscn，未修改）。

---

## 界面预览

| 魈·SIM自动解锁 设置界面 | 魈守护 主界面（示例邮箱已打码） |
| --- | --- |
| ![xsim 设置界面](docs/screenshots/ui_xsim_settings.png) | ![魈守护主界面](docs/screenshots/ui_guard_main.png) |

- 详细图文使用说明：[docs/USAGE.md](docs/USAGE.md)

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

### 3. Magisk 开机脚本（`scripts/`）
| 脚本 | 说明 |
| --- | --- |
| `xgsim_remote_unlock.sh` | 远程重启后自动输入一次锁屏密码：消费 `pending_remote_unlock` 标记 → 读 root-only 临时密码并删除 → 等 `sys.boot_completed=1` → 等 SIM 卡 READY/LOADED → 确认不在 SIM PIN 界面 → 等锁屏界面 → 一次性 `input text` 锁屏密码 → 确认进入桌面 → 写结果文件供守护 App 记日志/发邮件 |
| `xiaoguard_boot.sh` | 守护开机自启兜底：ColorOS 会在 BOOT_COMPLETED 阶段拦截部分应用的后台启动，导致 App 自己的 `BootReceiver` 拉不起守护服务；该脚本在系统启动完成且用户首次解锁（CE 可用）后，以 root 身份 `am start-foreground-service` 拉起守护并重试，保证守护一定自启 |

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
│   └── xiaoguard_boot.sh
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
   - 检查邮箱间隔（分钟）
   - **锁屏密码**（仅数字，远程重启后自动解锁用；已设置时留空表示不修改）
3. 点击「保存并启动守护」，按提示授予通知、相机等权限。
4. 邮箱远控要求手机可访问 `imap.qq.com:993` / `smtp.qq.com:465`（其他邮箱服务商需自行修改 `Imap.java` / `Smtp.java` 中的服务器地址）。

### 3. 部署 Magisk 开机脚本
```bash
adb push scripts/xgsim_remote_unlock.sh /data/local/tmp/
adb push scripts/xiaoguard_boot.sh /data/local/tmp/
adb shell "su -c 'cp /data/local/tmp/xgsim_remote_unlock.sh /data/adb/service.d/ && cp /data/local/tmp/xiaoguard_boot.sh /data/adb/service.d/ && chmod 755 /data/adb/service.d/xgsim_remote_unlock.sh /data/adb/service.d/xiaoguard_boot.sh && chown root:root /data/adb/service.d/*.sh'"
```
- 脚本在 Magisk 的 `service.d` 中开机执行（root 权限）。
- 日志：`/data/local/tmp/xg_remote_unlock.log`、`/data/local/tmp/xiaoguard_boot.log`。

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

## 免责声明

本项目仅供学习交流与个人设备自动化使用。修改系统组件、使用 root / LSPosed / Magisk 脚本存在风险（包括但不限于 SIM 卡锁死、系统不稳定、数据丢失），使用前请确认你了解相关风险并自行承担后果。请勿将本工具用于未经授权的设备或侵犯他人隐私的用途。

## 许可证

[MIT](LICENSE)
