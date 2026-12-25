package com.xiao.guard;

public class Repair {
    public static String fixPermissions() {
        String cmd =
            "for p in android.permission.RECEIVE_SMS android.permission.RECEIVE_MMS android.permission.READ_SMS " +
            "android.permission.READ_PHONE_STATE android.permission.READ_CONTACTS android.permission.READ_CALL_LOG " +
            "android.permission.CALL_PHONE android.permission.POST_NOTIFICATIONS; do " +
            "pm grant cn.ppps.forwarder $p >/dev/null 2>&1; done; " +
            "cmd notification allow_listener cn.ppps.forwarder/cn.ppps.forwarder.service.NotificationService >/dev/null 2>&1; " +
            "cmd appops set cn.ppps.forwarder RUN_ANY_IN_BACKGROUND allow >/dev/null 2>&1; " +
            "cmd appops set cn.ppps.forwarder START_FOREGROUND allow >/dev/null 2>&1; " +
            "dumpsys deviceidle whitelist +cn.ppps.forwarder >/dev/null 2>&1; " +
            "echo FIXED";
        return Root.exec(cmd).out;
    }

    public static String restartForwarder() {
        Root.exec("am force-stop cn.ppps.forwarder");
        Root.exec("sleep 1; am start-foreground-service -n cn.ppps.forwarder/.service.ForegroundService -a START");
        Root.exec("am start -n cn.ppps.forwarder/.activity.MainActivity");
        Root.exec("sleep 4");
        return "已重启";
    }

    public static String fullRepair() {
        String f = fixPermissions();
        String r = restartForwarder();
        return (f == null ? "" : f.trim()) + " / " + r;
    }
}
