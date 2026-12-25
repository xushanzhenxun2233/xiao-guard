package com.xiao.guard;

import android.content.Context;
import android.os.PowerManager;

/** 远控期间用 WakeLock API 保持亮屏，并临时放宽超时兜底；结束后立即恢复用户原设定 */
public class ScreenKeeper {
    public static final int REMOTE_TIMEOUT_MS = 600000; // 10 分钟，仅操作期间兜底

    private static int refs = 0;
    private static PowerManager.WakeLock brightLock = null;

    public static int currentTimeout() {
        String s = Root.exec("settings get system screen_off_timeout").out.trim();
        try {
            return Integer.parseInt(s);
        } catch (Exception e) {
            return 15000;
        }
    }

    public static void setTimeout(int ms) {
        Root.exec("timeout 6 settings put system screen_off_timeout " + ms);
    }

    public static synchronized void begin(Context ctx, Prefs prefs) {
        if (refs == 0) {
            int cur = currentTimeout();
            if (prefs.savedTimeout() <= 0 && cur > 0 && cur < REMOTE_TIMEOUT_MS) {
                prefs.setSavedTimeout(cur);
            }
            if (cur > 0 && cur < REMOTE_TIMEOUT_MS) setTimeout(REMOTE_TIMEOUT_MS);
            acquireBright(ctx);
        }
        refs++;
    }

    public static synchronized void end(Context ctx, Prefs prefs) {
        if (refs <= 0) return;
        refs--;
        if (refs == 0) {
            releaseBright();
            int saved = prefs.savedTimeout();
            if (saved > 0) {
                prefs.setSavedTimeout(0);
                setTimeout(saved);
            }
        }
    }

    /** 服务重启时兜底恢复（防止进程被杀导致超时未还原） */
    public static void restore(Prefs prefs) {
        if (refs > 0) return;
        int saved = prefs.savedTimeout();
        if (saved > 0) {
            prefs.setSavedTimeout(0);
            setTimeout(saved);
        }
    }

    private static void acquireBright(Context ctx) {
        try {
            PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
            if (pm == null) return;
            brightLock = pm.newWakeLock(
                    PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP
                            | PowerManager.ON_AFTER_RELEASE, "XiaoGuard:Remote");
            brightLock.setReferenceCounted(false);
            brightLock.acquire();
        } catch (Exception ignored) {
        }
    }

    private static void releaseBright() {
        try {
            if (brightLock != null && brightLock.isHeld()) brightLock.release();
        } catch (Exception ignored) {
        }
        brightLock = null;
    }
}
