package com.xiao.guard;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import java.io.File;
import java.io.FileInputStream;
import java.io.ByteArrayOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class GuardService extends Service {
    public static final String ACTION_START = "com.xiao.guard.action.START";
    public static final String ACTION_STOP = "com.xiao.guard.action.STOP";
    public static final String ACTION_CHECK = "com.xiao.guard.action.CHECK";
    public static final String ACTION_CHECK_MAIL = "com.xiao.guard.action.CHECK_MAIL";
    public static final String ACTION_KEEPALIVE = "com.xiao.guard.action.KEEPALIVE";
    public static final String ACTION_REPAIR = "com.xiao.guard.action.REPAIR";
    public static final String ACTION_RESTART_FORWARDER = "com.xiao.guard.action.RESTART_FORWARDER";
    public static final String CHANNEL_ID = "guard";
    public static final int NOTI_ID = 1001;

    public static volatile boolean alive = false;

    private Prefs prefs;
    private ScheduledExecutorService exec;
    private Handler handler;
    private volatile boolean running = false;
    private volatile boolean mailBusy = false;
    private volatile boolean rebootRequested = false;
    private long lastHealthAt = 0;
    private long lastRepairAt = 0;
    private long repairWindowStart = 0;
    private int repairCount = 0;
    private long lastMailAt = 0;
    private PowerManager.WakeLock wakeLock;

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = new Prefs(this);
        handler = new Handler(Looper.getMainLooper());
        createChannel();
        startForeground(NOTI_ID, buildNotification("魈守护正在启动"));
        running = true;
        alive = true;
        exec = Executors.newSingleThreadScheduledExecutor();
        exec.scheduleWithFixedDelay(new Runnable() {
            @Override
            public void run() {
                try {
                    doHealth(false);
                } catch (Throwable t) {
                    prefs.addLog("体检异常: " + t);
                }
            }
        }, 3, 30, TimeUnit.SECONDS);
        exec.scheduleWithFixedDelay(new Runnable() {
            @Override
            public void run() {
                try {
                    doMail(false);
                } catch (Throwable t) {
                    prefs.addLog("邮箱检查异常: " + t);
                }
            }
        }, 8, 10, TimeUnit.SECONDS);
        scheduleWatchdog();
        if (prefs.savedTimeout() > 0) ScreenKeeper.restore(prefs);
        if (prefs.pendingRemoteUnlock()) {
            // 仅“远程重启”（邮件指令）会在重启前写入该标记：开机后自动输入一次锁屏密码；本地重启没有该标记，不处理
            prefs.setPendingRemoteUnlock(false);
            prefs.addLog("检测到远程重启标记：开机后将自动输入一次锁屏密码");
            exec.execute(new Runnable() {
                @Override
                public void run() {
                    autoUnlockAfterRemoteReboot();
                }
            });
        }
        exec.execute(new Runnable() {
            @Override
            public void run() {
                checkRemoteUnlockResult();
            }
        });
        prefs.setRunning(true);
        prefs.addLog("魈守护服务已启动");
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String a = intent == null ? null : intent.getAction();
        if (prefs == null) prefs = new Prefs(this);
        if (ACTION_STOP.equals(a)) {
            prefs.setRunning(false);
            running = false;
            alive = false;
            prefs.addLog("魈守护服务已停止");
            if (exec != null) exec.shutdownNow();
            releaseWake();
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        prefs.setRunning(true);
        final ScheduledExecutorService ex = exec;
        if (ex != null) {
            if (ACTION_CHECK.equals(a)) {
                scheduleWatchdog();
                ex.execute(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            doHealth(true);
                        } catch (Throwable t) {
                            prefs.addLog("体检异常: " + t);
                        }
                    }
                });
            } else if (ACTION_CHECK_MAIL.equals(a)) {
                // 只重排查邮件闹钟，不要重排 8 秒保活闹钟（否则两个闹钟会互相推迟）
                scheduleMailAlarm();
                ex.execute(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            doMail(true);
                        } catch (Throwable t) {
                            prefs.addLog("邮箱检查异常: " + t);
                        }
                        try {
                            doHealth(false);
                        } catch (Throwable t) {
                            prefs.addLog("体检异常: " + t);
                        }
                    }
                });
            } else if (ACTION_KEEPALIVE.equals(a)) {
                // 8 秒精确闹钟：只重排自己，持续触发 ColorOS unfreeze(reason: Alarm)
                scheduleKeepAlive();
            } else if (ACTION_REPAIR.equals(a)) {
                scheduleWatchdog();
                ex.execute(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            doRepair();
                        } catch (Throwable t) {
                            prefs.addLog("修复异常: " + t);
                        }
                    }
                });
            } else if (ACTION_RESTART_FORWARDER.equals(a)) {
                scheduleWatchdog();
                ex.execute(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            restartAndReport("手动重启");
                        } catch (Throwable t) {
                            prefs.addLog("重启异常: " + t);
                        }
                    }
                });
            } else {
                scheduleWatchdog();
            }
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        alive = false;
        if (exec != null) exec.shutdownNow();
        releaseWake();
        super.onDestroy();
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        scheduleWatchdog();
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // ---------------- 体检与自动修复 ----------------

    private void doHealth(boolean force) {
        long now = System.currentTimeMillis();
        if (!force && now - lastHealthAt < 12000) return;
        lastHealthAt = now;
        // 开机脚本可能在守护启动后才写完自动解锁结果，体检时顺带检查一次（文件不存在时开销极小）
        try { checkRemoteUnlockResult(); } catch (Throwable ignored) { }
        Health h = Health.check();
        prefs.setLastCheck(now);
        prefs.setLastStatus(h.summary());
        updateNotification(h.ok() ? "短信转发器运行正常" : "检测到异常：" + h.problems.get(0));
        if (h.ok()) return;
        prefs.addLog("体检发现异常: " + h.problemsText());
        if (!prefs.autoRepair()) return;
        if (now - lastRepairAt < 30000) {
            prefs.addLog("距离上次修复不足30秒，等待下次体检");
            return;
        }
        if (now - repairWindowStart > 15 * 60 * 1000L) {
            repairWindowStart = now;
            repairCount = 0;
        }
        if (repairCount >= 5) {
            prefs.addLog("15分钟内已修复5次，暂停自动修复至窗口结束");
            return;
        }
        repairCount++;
        lastRepairAt = now;
        doRepairInternal("自动修复", h);
    }

    private void doRepair() {
        lastRepairAt = System.currentTimeMillis();
        repairWindowStart = lastRepairAt;
        repairCount = 0;
        Health h = Health.check();
        doRepairInternal("手动修复", h);
    }

    private void doRepairInternal(String reason, Health before) {
        prefs.addLog(reason + "开始，修复前: " + before.problemsText());
        Repair.fullRepair();
        sleep(3000);
        Health after = Health.check();
        prefs.setLastCheck(System.currentTimeMillis());
        prefs.setLastStatus(after.summary());
        String line = reason + "完成: " + (after.ok() ? "已恢复正常" : "仍异常: " + after.problemsText());
        prefs.addLog(line);
        updateNotification(after.ok() ? "短信转发器运行正常" : "修复后仍异常：" + after.problems.get(0));
        if (prefs.alertMail() && !prefs.email().isEmpty() && !prefs.code().isEmpty()) {
            try {
                String subject = "【魈守护】" + (after.ok() ? "已自动修复短信转发器" : "自动修复后仍异常");
                String body = "时间: " + now() + "\n原因: " + reason + "\n修复前: " + before.problemsText() +
                        "\n\n修复后:\n" + after.summary() + "\n";
                Smtp.send(prefs.email(), prefs.code(), prefs.email(), subject, body);
            } catch (Exception e) {
                prefs.addLog("告警邮件发送失败: " + e.getMessage());
            }
        }
    }

    private void restartAndReport(String reason) {
        prefs.addLog(reason + "转发器");
        Repair.restartForwarder();
        sleep(3000);
        Health h = Health.check();
        prefs.setLastCheck(System.currentTimeMillis());
        prefs.setLastStatus(h.summary());
        updateNotification(h.ok() ? "短信转发器运行正常" : "重启后异常：" + h.problems.get(0));
        prefs.addLog(reason + "结果: " + (h.ok() ? "已恢复正常" : h.problemsText()));
    }

    /**
     * 开机脚本（Magisk service.d/xgsim_remote_unlock.sh）在首次解锁前完成“远程重启自动输锁屏密码”后，
     * 会把结果写到 App 的 DE files 目录；守护启动后读取它，记日志并发回执邮件，然后删除。
     */
    private void checkRemoteUnlockResult() {
        try {
            android.content.Context de = createDeviceProtectedStorageContext();
            File dir = de.getFilesDir();
            if (dir == null) return;
            File f = new File(dir, "remote_unlock_result.txt");
            if (!f.exists()) return;
            String res = "";
            try (FileInputStream fis = new FileInputStream(f)) {
                byte[] b = new byte[1024];
                int n = fis.read(b);
                if (n > 0) res = new String(b, 0, n, "UTF-8").trim();
            } catch (Throwable ignored) {
            }
            try { f.delete(); } catch (Throwable ignored) {
            }
            if (!res.isEmpty()) {
                prefs.addLog("远程重启后自动解锁: " + res);
                notifyRemoteUnlock(res);
            }
        } catch (Throwable t) {
            prefs.addLog("读取自动解锁结果失败: " + t);
        }
    }

    // ---------------- 远程重启后的自动解锁（只一次） ----------------

    /**
     * 把锁屏密码以 root-only 临时文件（/data/adb/xg_unlock_pin，0600）交给开机脚本读取。
     * 持久化存储（guard.xml）里是密文，脚本无法解密；只有远程重启前才写这份明文，脚本用完立即删除。
     */
    public static void writeUnlockPinFile(String pin) {
        try {
            if (pin == null || pin.isEmpty() || !pin.matches("[0-9]+")) {
                Root.exec("rm -f /data/adb/xg_unlock_pin");
                return;
            }
            Root.exec("umask 077; printf '%s' '" + pin + "' > /data/adb/xg_unlock_pin; chmod 600 /data/adb/xg_unlock_pin");
        } catch (Throwable ignored) {
        }
    }

    private void syncUnlockPinFile() {
        writeUnlockPinFile(prefs.pin());
    }

    /**
     * 远程重启后自动输入一次锁屏密码：
     * 1) 等 sys.boot_completed=1；
     * 2) 若停在 SIM PIN 界面则等待（由 LSPosed 模块 xsim 自动通过，避免重复尝试）；
     * 3) 检测到锁屏界面后调用 Unlock.unlockToHome 输入一次锁屏密码，成功即止，失败不重试；
     * 4) 已在桌面则无需输入。
     */
    private void autoUnlockAfterRemoteReboot() {
        try {
            long deadline = System.currentTimeMillis() + 90000L;
            while (System.currentTimeMillis() < deadline) {
                String bc = Root.exec("getprop sys.boot_completed").out;
                if (bc != null && "1".equals(bc.trim())) break;
                sleep(2000);
            }
            sleep(1500);
            String pin = prefs.pin();
            for (int i = 0; i < 40; i++) {
                String focus = Root.exec("dumpsys window | grep mCurrentFocus").out;
                focus = focus == null ? "" : focus;
                if (isLauncherFocus(focus)) {
                    String r = "已在桌面，无需输入锁屏密码";
                    prefs.addLog("远程重启后自动解锁: " + r);
                    notifyRemoteUnlock(r);
                    return;
                }
                if (Unlock.isSimPinFocus(focus)) {
                    // SIM PIN 交给 xsim 模块处理，这里只等待
                    sleep(2000);
                    continue;
                }
                if (!isKeyguardFocus(focus)) {
                    // 锁屏界面还没出来（开机动画/Splash 等），稍后再看
                    sleep(1500);
                    continue;
                }
                // 确认不是 SIM PIN 界面（个别机型 focus 不体现），再输入锁屏密码
                String ui = Unlock.dumpUi();
                if (Unlock.isSimPinScreen(ui)) {
                    sleep(2000);
                    continue;
                }
                sleep(1200);
                String res = Unlock.unlockToHome(pin);
                boolean ok = res != null && res.contains("已解锁");
                prefs.addLog("远程重启后自动解锁: " + (res == null ? "无返回" : res.replace('\n', ' ')));
                notifyRemoteUnlock(ok ? "已自动输入锁屏密码并进入桌面" : res);
                return; // 只尝试一次，不重试
            }
            String r = "等待锁屏界面超时，未自动输入锁屏密码";
            prefs.addLog("远程重启后自动解锁: " + r);
            notifyRemoteUnlock(r);
        } catch (Throwable t) {
            prefs.addLog("远程重启后自动解锁异常: " + t);
        }
    }

    private static boolean isLauncherFocus(String focus) {
        if (focus == null) return false;
        String f = focus.toLowerCase(Locale.US);
        return f.contains("launcher") || f.contains("com.android.home") || f.contains("home");
    }

    private static boolean isKeyguardFocus(String focus) {
        if (focus == null) return false;
        String f = focus.toLowerCase(Locale.US);
        return f.contains("keyguard") || f.contains("notificationShade".toLowerCase(Locale.US))
                || f.contains("systemui") || f.contains("statusbar");
    }

    private void notifyRemoteUnlock(String result) {
        try {
            if (!prefs.replyMail()) return;
            String email = prefs.email();
            String code = prefs.code();
            if (email.isEmpty() || code.isEmpty()) return;
            String to = defaultRecipient("");
            if (to == null || to.isEmpty()) return;
            Smtp.send(email, code, to, "【魈守护】远程重启后自动解锁",
                    "手机已完成远程重启。\n\n自动解锁结果: " + result + "\n时间: " + now());
        } catch (Throwable t) {
            prefs.addLog("自动解锁通知邮件发送失败: " + t);
        }
    }

    // ---------------- 邮箱指令 ----------------

    private void doMail(boolean force) {
        // 先拿 WakeLock 再判断是否忙碌：ColorOS 熄屏冻结发生在闹钟广播结束后约 10s，
        // 尽早持锁可让 IMAP/SMTP 完整跑完，不会被冻结在半路。
        acquireWake(120000);
        long now = System.currentTimeMillis();
        long interval = prefs.mailIntervalMs();
        if (!force && now - lastMailAt < interval) return;
        if (mailBusy) return;
        String email = prefs.email();
        String code = prefs.code();
        if (email.isEmpty() || code.isEmpty()) {
            if (force) prefs.addLog("未配置邮箱账号或授权码");
            return;
        }
        mailBusy = true;
        lastMailAt = now;
        Imap imap = null;
        try {
            imap = new Imap(email, code);
            imap.connect();
            List<String> uids = imap.unseenUids();
            int total = uids.size();
            int handled = 0;
            long base = 0;
            boolean firstRun = !prefs.hasBaseline(email);
            if (firstRun) {
                // 首次接入：把当前已有未读邮件记为基线，不处理历史邮件
                long mx = 0;
                for (String s : uids) {
                    try {
                        mx = Math.max(mx, Long.parseLong(s));
                    } catch (Exception ignored) {
                    }
                }
                prefs.setLastUid(email, mx);
                base = mx;
            }
            // 注意：QQ 邮箱 IMAP UID 并非严格单调递增（邮件删除/归档后可能复用），
            // 不能再用 u <= lastUid 过滤新邮件，否则新指令会被静默跳过。
            // 首次接入用基线跳过历史未读；之后仅凭 UNSEEN + processedUid 去重。
            long maxUid = base;
            for (int idx = total - 1; idx >= 0; idx--) {
                String uid = uids.get(idx);
                long u;
                try {
                    u = Long.parseLong(uid);
                } catch (Exception e) {
                    continue;
                }
                if (u > maxUid) maxUid = u;
                if (firstRun && u <= base) continue;
                if (prefs.isProcessedUid(uid)) continue;
                Imap.Mail m = imap.fetch(uid);
                if (m == null) {
                    prefs.addProcessedUid(uid);
                    continue;
                }
                String subject = m.subject == null ? "" : m.subject.trim();
                String content = subject + "\n" + (m.text == null ? "" : m.text);
                // 忽略自己发出的回执/告警/测试邮件，避免循环
                if (subject.startsWith("【魈守护】") || subject.startsWith("[魈守护]")) {
                    prefs.addProcessedUid(uid);
                    continue;
                }
                boolean isCmd = content.contains("魈守护") || content.toLowerCase(Locale.US).contains("xiaoguard")
                        || content.contains("帮助") || content.toLowerCase(Locale.US).contains("help");
                if (!isCmd) {
                    prefs.addProcessedUid(uid);
                    continue;
                }
                String fromAddr = extractAddr(m.from);
                if (!allowSender(fromAddr)) {
                    prefs.addProcessedUid(uid);
                    prefs.addLog("忽略非白名单指令邮件: " + fromAddr);
                    continue;
                }
                prefs.addLog("收到指令邮件(" + fromAddr + "): " + subject);
                boolean remote = isRemoteCommand(content);
                if (remote) ScreenKeeper.begin(this, prefs);
                String reply;
                try {
                    reply = executeCommand(content);
                } finally {
                    if (remote) ScreenKeeper.end(this, prefs);
                }
                prefs.addProcessedUid(uid);
                imap.markSeen(uid);
                handled++;
                if (prefs.replyMail() && !fromAddr.isEmpty() && !reply.startsWith("__SENT__")) {
                    try {
                        Smtp.send(email, code, fromAddr, "【魈守护】指令回执", reply);
                    } catch (Exception e) {
                        prefs.addLog("回执邮件发送失败: " + e.getMessage());
                    }
                }
                if (rebootRequested) {
                    rebootRequested = false;
                    prefs.addLog("执行重启手机");
                    Root.exec("sleep 2; svc power reboot");
                    break;
                }
            }
            prefs.setLastMailCheck(System.currentTimeMillis());
            prefs.setLastMailResult(handled > 0 ? ("处理指令 " + handled + " 条") : ("未读 " + total + " 封，无新指令"));
            prefs.setLastUid(email, maxUid);
        } catch (Exception e) {
            prefs.setLastMailCheck(System.currentTimeMillis());
            prefs.setLastMailResult("失败: " + e.getMessage());
            prefs.addLog("邮箱检查失败: " + e.getMessage());
        } finally {
            if (imap != null) imap.close();
            mailBusy = false;
            releaseWake();
        }
    }

    private boolean isRemoteCommand(String content) {
        return content.contains("解锁") || content.contains("进入桌面") || content.contains("桌面")
                || content.contains("截图") || content.contains("截屏")
                || content.contains("拍照") || content.contains("自拍") || content.contains("前置")
                || content.contains("屏幕常亮") || content.contains("常亮");
    }

    private String executeCommand(String content) {
        if (content.contains("帮助") || content.toLowerCase(Locale.US).contains("help")) {
            return helpText();
        }
        if (content.contains("解锁") || content.contains("进入桌面") || content.contains("回桌面")
                || content.contains("桌面")) {
            return "已执行解锁:\n" + Unlock.unlockToHome(prefs.pin()) + "\n\n时间: " + now();
        }
        if (content.contains("常亮") || content.contains("屏幕不黑") || content.contains("保持亮屏")) {
            ScreenKeeper.setTimeout(0);
            prefs.setSavedTimeout(0);
            return "已开启屏幕常亮（不会自动锁屏）。\n\n需要恢复时发送：恢复锁屏";
        }
        if (content.contains("恢复锁屏") || content.contains("锁屏时间")) {
            Integer sec = firstNumber(content);
            int ms = sec != null ? Math.max(5, Math.min(3600, sec)) * 1000 : 15000;
            ScreenKeeper.setTimeout(ms);
            prefs.setSavedTimeout(0);
            return "已设置自动锁屏时间 " + (ms / 1000) + " 秒。";
        }
        if (content.contains("拍照") || content.contains("自拍") || content.contains("前置")
                || content.toLowerCase(Locale.US).contains("photo")) {
            return capturePhotoAndSend(content);
        }
        if (content.contains("截图") || content.contains("截屏")
                || content.toLowerCase(Locale.US).contains("screenshot")) {
            return captureAndSend(content);
        }
        if (content.contains("重启手机") || content.contains("手机重启") || content.contains("重启设备")
                || content.contains("重启系统") || content.contains("重启一下")) {
            rebootRequested = true;
            // 只有远程重启才写标记：开机后守护自动输入一次锁屏密码
            prefs.setPendingRemoteUnlock(true);
            syncUnlockPinFile(); // 供 Magisk service.d 开机脚本读取（root-only 临时文件，用完即删）
            return "已执行：重启手机，约 5 秒后开始重启。\n\n重启完成后魈守护与短信转发器会自动恢复（约 1–2 分钟），并自动输入一次锁屏密码进入桌面。\n\n时间: " + now();
        }
        if (content.contains("充电") || content.contains("限充") || content.contains("功率")) {
            return chargeCommand(content);
        }
        if (content.contains("电量") || content.contains("电池")) {
            return "手机电量与充电状态:\n\n" + Battery.report() + "\n\n时间: " + now();
        }
        if (content.contains("重启")) {
            restartAndReport("远程重启");
            Health h = Health.check();
            return "已执行：重启短信转发器。\n\n" + h.summary() + "\n\n时间: " + now();
        }
        if (content.contains("修复") || content.contains("保活")) {
            doRepair();
            Health h = Health.check();
            return "已执行：修复（重新授权 + 重启）。\n\n" + h.summary() + "\n\n时间: " + now();
        }
        if (content.contains("状态") || content.contains("体检") || content.contains("自检")) {
            Health h = Health.check();
            prefs.setLastCheck(System.currentTimeMillis());
            prefs.setLastStatus(h.summary());
            return "当前状态:\n\n" + h.summary() + "\n\n时间: " + now();
        }
        return "未识别的指令。\n\n" + helpText();
    }

    private String defaultRecipient(String content) {
        String to = "";
        String allow = prefs.allowFrom().trim();
        if (!allow.isEmpty()) {
            String[] parts = allow.split("[,，;；\\s]+");
            if (parts.length > 0) to = parts[0].trim();
        }
        if (to.isEmpty()) to = prefs.email();
        Matcher em = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}").matcher(content);
        if (em.find()) to = em.group();
        return to;
    }

    private String capturePhotoAndSend(String content) {
        Unlock.unlockToHome(prefs.pin());
        // 拍照在 CaptureActivity 异步完成，额外持有一份亮屏引用，结束后由 CaptureActivity 释放
        ScreenKeeper.begin(this, prefs);
        Root.exec("am start -n com.xiao.guard/.CaptureActivity --es content '" + content.replace("'", "") + "'");
        return "__SENT__已开始前置拍照，照片将以邮件发送";
    }

    private String captureAndSend(String content) {
        String path = "/data/local/tmp/xg_shot.png";
        Root.Result r = Root.exec("input keyevent 224; sleep 0.8; screencap -p " + path);
        if (r.code != 0) return "截图失败: " + r.out;
        byte[] png = readFile(path);
        if (png == null || png.length < 100) return "截图失败: 文件为空";
        String to = defaultRecipient(content);
        String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.CHINA).format(new Date());
        String filename = "xiaoguard_" + stamp + ".png";
        String body = "Ace Pro 屏幕截图\n时间: " + now() + "\n大小: " + (png.length / 1024) + " KB";
        try {
            Smtp.sendAttachment(prefs.email(), prefs.code(), to,
                    "【魈守护】屏幕截图", body, png, filename);
            return "__SENT__已截图并发送到 " + to + "（" + (png.length / 1024) + " KB）";
        } catch (Exception e) {
            return "截图成功，但邮件发送失败: " + e.getMessage();
        }
    }

    private static byte[] readFile(String path) {
        FileInputStream fis = null;
        try {
            fis = new FileInputStream(new File(path));
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = fis.read(buf)) > 0) bos.write(buf, 0, n);
            return bos.toByteArray();
        } catch (Exception e) {
            return null;
        } finally {
            if (fis != null) try { fis.close(); } catch (Exception ignored) {}
        }
    }

    private String chargeCommand(String content) {
        Matcher wm = Pattern.compile("(\\d+)\\s*(?:W|w|瓦)").matcher(content);
        Matcher pm = Pattern.compile("(\\d+)\\s*%").matcher(content);
        Integer w = wm.find() ? Integer.valueOf(wm.group(1)) : null;
        Integer p = pm.find() ? Integer.valueOf(pm.group(1)) : null;
        Integer num = firstNumber(content);
        String lower = content.toLowerCase(Locale.US);
        boolean off = content.contains("关闭") || content.contains("取消") || content.contains("不限")
                || content.contains("恢复") || content.contains("关掉") || lower.contains("off");
        boolean on = content.contains("开启") || content.contains("打开") || lower.contains("on");
        boolean socWord = content.contains("上限") || content.contains("百分比") || content.contains("充到")
                || content.contains("%") || p != null;
        boolean levelWord = content.contains("档位");

        if (levelWord) {
            if (off || content.contains("自动") || lower.contains("auto")) {
                cl("level auto");
                return "已恢复按瓦数自动换算档位。\n\n" + chargeSummary();
            }
            if (num != null) {
                cl("level " + num);
                return "已设置手动档位 " + num + "。\n\n" + chargeSummary();
            }
            return "请带上档位数字，例如：魈守护 充电档位 3";
        }
        if (socWord) {
            if (off) {
                cl("soc off");
                return "已关闭充电上限。\n\n" + chargeSummary();
            }
            if (num != null) {
                if (num < 10 || num > 100) return "充电上限需在 10–100 之间，例如：魈守护 充电上限 80";
                cl("soc " + num);
                return "已设置充电上限 " + num + "%（回落到 " + Math.max(0, num - 3) + "% 自动恢复充电）。\n\n" + chargeSummary();
            }
            return "请带上百分比，例如：魈守护 充电上限 80";
        }
        if (off) {
            cl("off");
            return "已关闭功率限制（恢复原厂满速）。\n\n" + chargeSummary();
        }
        if (on && w == null && num == null) {
            cl("on");
            return "已开启功率限制。\n\n" + chargeSummary();
        }
        Integer target = w != null ? w : num;
        if (target != null) {
            if (target < 5 || target > 150) return "目标功率需在 5–150W 之间，例如：魈守护 限制充电 30W";
            cl("set " + target);
            return "已设置目标充电功率 " + target + "W。\n\n" + chargeSummary();
        }
        if (content.contains("状态") || content.contains("详情") || content.contains("查询")) {
            String st = Battery.statusText();
            if (!st.isEmpty()) return "充电模块状态:\n\n" + st + "\n\n时间: " + now();
        }
        return chargeSummary();
    }

    private static void cl(String args) {
        Root.exec("sh " + Battery.CL + " " + args);
    }

    private static Integer firstNumber(String s) {
        Matcher m = Pattern.compile("(\\d+)").matcher(s);
        return m.find() ? Integer.valueOf(m.group(1)) : null;
    }

    private static String chargeSummary() {
        String j = Battery.json();
        if (j.isEmpty() || !j.startsWith("{")) return "ChargeLimit 模块不可用（未安装或路径变化）";
        String enabled = Battery.get(j, "enabled");
        String limitW = Battery.get(j, "limit_w");
        String level = Battery.get(j, "level");
        String soc = Battery.get(j, "soc_limit");
        String cap = Battery.get(j, "cap");
        String power = Battery.get(j, "power");
        String status = Battery.get(j, "status");
        String temp = Battery.get(j, "temp");
        StringBuilder sb = new StringBuilder();
        sb.append("当前状态:\n");
        sb.append("功率限制: ").append("1".equals(enabled) ? "开启 · 目标 " + limitW + "W（档位 " + level + "）" : "已关闭（原厂满速）").append('\n');
        sb.append("充电上限: ").append("0".equals(soc) || soc.isEmpty() ? "关闭" : soc + "%").append('\n');
        sb.append("电池: ").append(cap).append("% · ").append(temp).append("℃ · ")
                .append(Battery.reportStatus(status)).append(" · 实测 ").append(power).append("W");
        return sb.toString();
    }

    private static String helpText() {
        return "魈守护指令说明\n" +
                "邮件标题或正文中包含「魈守护」+ 关键词即可触发：\n\n" +
                "重启手机 — 重启手机（重启后自动恢复守护；远程重启后会自动输入一次锁屏密码，本地重启不会）\n" +
                "解锁 / 进入桌面 — 解锁手机并返回桌面\n" +
                "截图 / 截屏 — 截取当前屏幕并发到 6T 的QQ邮箱（可附邮箱指定收件人）\n" +
                "拍照 / 自拍 — 解锁并用 Camera2 API 前置直拍，发到 6T 的QQ邮箱\n" +
                "屏幕常亮 — 永不自动锁屏；恢复锁屏 / 恢复锁屏 30 — 恢复自动锁屏秒数\n" +
                "重启 / 重启转发 — 重启短信转发器\n" +
                "修复 / 保活 — 重新授予权限并重启转发器\n" +
                "状态 / 体检 / 自检 — 返回转发器健康状态\n" +
                "手机电量 / 电量 — 电量、温度、充电功率、充电限制状态\n" +
                "限制充电 30W — 设置充电功率上限（预设 10/20/30/50/80W，可 5–150W）\n" +
                "充电上限 80 — 充到 80% 停止，回落到 77% 恢复充电\n" +
                "取消充电上限 — 取消电量上限\n" +
                "关闭充电限制 / 恢复充电 — 关闭功率限制（原厂满速）\n" +
                "开启充电限制 — 重新开启功率限制\n" +
                "充电档位 3 / 充电档位自动 — 手动档位 / 恢复按瓦数换算\n" +
                "充电状态 — ChargeLimit 模块详细状态\n" +
                "帮助 / help — 显示本说明（也可单独发送 help 或 帮助）\n\n" +
                "例：标题「魈守护 重启手机」、正文「魈守护 限制充电 30W」「魈守护 充电上限 80」";
    }

    private boolean allowSender(String addr) {
        String allow = prefs.allowFrom().trim();
        if (allow.isEmpty()) return true;
        if (addr == null || addr.isEmpty()) return false;
        for (String s : allow.split("[,，;；\\s]+")) {
            String a = s.trim();
            if (!a.isEmpty() && a.equalsIgnoreCase(addr)) return true;
        }
        return false;
    }

    private static String extractAddr(String from) {
        if (from == null) return "";
        int l = from.indexOf('<');
        int r = from.indexOf('>', l + 1);
        if (l >= 0 && r > l) return from.substring(l + 1, r).trim();
        return from.trim();
    }

    // ---------------- 通知与闹钟 ----------------

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "魈守护", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            ch.setSound(null, null);
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(ch);
        }
    }

    private Notification buildNotification(String text) {
        Intent i = new Intent(this, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getActivity(this, 0, i, flags);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) b = new Notification.Builder(this, CHANNEL_ID);
        else b = new Notification.Builder(this);
        b.setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("魈守护")
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(pi);
        return b.build();
    }

    private void updateNotification(final String text) {
        if (handler == null) return;
        handler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    if (!running) return;
                    NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
                    if (nm != null) nm.notify(NOTI_ID, buildNotification(text));
                } catch (Throwable ignored) {
                }
            }
        });
    }

    private void scheduleWatchdog() {
        scheduleMailAlarm();
        scheduleKeepAlive();
    }

    private void scheduleMailAlarm() {
        try {
            AlarmManager am = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
            boolean exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms();
            Intent mail = new Intent(this, GuardReceiver.class).setAction(ACTION_CHECK_MAIL);
            PendingIntent piMail = PendingIntent.getBroadcast(this, 100, mail, flags);
            // 自定义秒级模式最短 10 秒；默认分钟模式沿用用户设置的分钟数
            long period = Math.max(10000L, Math.min(3600000L, prefs.mailIntervalMs()));
            setAlarm(am, piMail, System.currentTimeMillis() + period, exact);
        } catch (Throwable t) {
            prefs.addLog("设置查邮件闹钟失败: " + t);
        }
    }

    private void scheduleKeepAlive() {
        try {
            AlarmManager am = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
            boolean exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms();
            // 8 秒轻量保活。ColorOS HANS/OFreezer 在熄屏后约 10 秒把进程
            // 冻进 do_freezer_trap，root 广播/启动服务都无法解冻，只有系统闹钟会
            // 触发 unfreeze(reason: Alarm)。8 秒一次让进程始终处于解冻状态，
            // 保证邮箱轮询线程与远控指令在熄屏/后台也能正常执行。
            Intent keep = new Intent(this, GuardReceiver.class).setAction(ACTION_KEEPALIVE);
            PendingIntent piKeep = PendingIntent.getBroadcast(this, 101, keep, flags);
            setAlarm(am, piKeep, System.currentTimeMillis() + 8000L, exact);
        } catch (Throwable t) {
            prefs.addLog("设置保活闹钟失败: " + t);
        }
    }

    private static void setAlarm(AlarmManager am, PendingIntent pi, long at, boolean exact) {
        if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
    }

    private void acquireWake(long ms) {
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm == null) return;
            if (wakeLock == null) wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "xiaoguard:work");
            wakeLock.setReferenceCounted(false);
            wakeLock.acquire(ms);
        } catch (Throwable ignored) {
        }
    }

    private void releaseWake() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        } catch (Throwable ignored) {
        }
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
        }
    }

    private static String now() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(new Date());
    }
}
