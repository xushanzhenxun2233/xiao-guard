package com.xiao.guard;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.PowerManager;

public class GuardReceiver extends BroadcastReceiver {
    private static PowerManager.WakeLock bridgeLock;

    @Override
    public void onReceive(Context context, Intent intent) {
        Prefs p = new Prefs(context);
        if (!p.running()) return;
        String a = intent.getAction();
        Intent s = new Intent(context, GuardService.class);
        if (GuardService.ACTION_CHECK_MAIL.equals(a)) {
            s.setAction(GuardService.ACTION_CHECK_MAIL);
        } else if (GuardService.ACTION_KEEPALIVE.equals(a)) {
            s.setAction(GuardService.ACTION_KEEPALIVE);
        } else {
            s.setAction(GuardService.ACTION_CHECK);
        }
        // 闹钟广播结束后 ColorOS 约 10s 就会冻结进程，这里先补一份短时 WakeLock
        // 桥接到前台服务内部的长时 WakeLock，避免查邮件被冻结在半途。
        acquireBridge(context);
        if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(s);
        else context.startService(s);
    }

    private static synchronized void acquireBridge(Context context) {
        try {
            PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            if (pm == null) return;
            if (bridgeLock == null) {
                bridgeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "xiaoguard:alarm");
                bridgeLock.setReferenceCounted(false);
            }
            bridgeLock.acquire(30000);
        } catch (Throwable ignored) {
        }
    }
}
