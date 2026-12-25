package com.xiao.guard;

import android.content.Context;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 配置存储：改为“设备加密（DE）存储”，保证开机首次解锁前（directBootAware 的守护服务）也能读写。
 * 首次构造时自动把旧的 CE 存储配置一次性迁移过来。
 */
public class Prefs {
    private final SharedPreferences sp;

    public Prefs(Context c) {
        Context de = c.createDeviceProtectedStorageContext();
        sp = de.getSharedPreferences("guard", Context.MODE_PRIVATE);
        migrateFromCeIfNeeded(c, sp);
        migratePinEnc(sp);
    }

    /** 把旧版明文锁屏密码一次性迁移为密文（e1: 前缀） */
    private static synchronized void migratePinEnc(SharedPreferences sp) {
        try {
            String v = sp.getString("pin", "");
            if (v != null && !v.isEmpty() && !Secret.isEncrypted(v)) {
                sp.edit().putString("pin", Secret.enc(v)).commit();
            }
        } catch (Throwable ignored) {
        }
    }

    @SuppressWarnings("unchecked")
    private static synchronized void migrateFromCeIfNeeded(Context c, SharedPreferences deSp) {
        try {
            if (deSp.getBoolean("de_migrated", false)) return;
            SharedPreferences ce;
            try {
                ce = c.getSharedPreferences("guard", Context.MODE_PRIVATE);
            } catch (Throwable t) {
                // 用户尚未解锁（CE 存储不可用）：先不迁移，等解锁后的进程再迁
                return;
            }
            SharedPreferences.Editor ed = deSp.edit();
            Map<String, ?> all = ce.getAll();
            if (all != null) {
                for (Map.Entry<String, ?> e : all.entrySet()) {
                    String k = e.getKey();
                    Object v = e.getValue();
                    if (k == null || "de_migrated".equals(k)) continue;
                    if (v instanceof String) ed.putString(k, (String) v);
                    else if (v instanceof Boolean) ed.putBoolean(k, (Boolean) v);
                    else if (v instanceof Integer) ed.putInt(k, (Integer) v);
                    else if (v instanceof Long) ed.putLong(k, (Long) v);
                    else if (v instanceof Float) ed.putFloat(k, (Float) v);
                    else if (v instanceof Set) ed.putStringSet(k, (Set<String>) v);
                }
            }
            ed.putBoolean("de_migrated", true);
            ed.commit();
        } catch (Throwable ignored) {
        }
    }

    public String email() { return sp.getString("email", ""); }

    public void setEmail(String v) {
        String old = email();
        SharedPreferences.Editor e = sp.edit().putString("email", v);
        if (!old.equals(v)) {
            e.remove("uids").remove("last_uid").remove("last_uid_email");
        }
        e.apply();
    }

    public long lastUid(String email) {
        if (!email.equals(sp.getString("last_uid_email", ""))) return 0;
        return sp.getLong("last_uid", 0);
    }

    public boolean hasBaseline(String email) {
        return email.equals(sp.getString("last_uid_email", ""));
    }

    public void setLastUid(String email, long uid) {
        sp.edit().putString("last_uid_email", email).putLong("last_uid", uid).apply();
    }

    public String code() { return sp.getString("code", ""); }
    public void setCode(String v) { sp.edit().putString("code", v).apply(); }

    public String allowFrom() { return sp.getString("allow_from", ""); }
    public void setAllowFrom(String v) { sp.edit().putString("allow_from", v).apply(); }

    /** 锁屏密码（guard.xml 中为密文，读出时解密；未设置返回空串） */
    public String pin() {
        return Secret.dec(sp.getString("pin", ""));
    }

    public boolean hasPin() {
        return !pin().isEmpty();
    }

    /** 保存锁屏密码（加密后落盘，commit 保证重启前已写入） */
    public void setPin(String v) {
        sp.edit().putString("pin", Secret.enc(v)).commit();
    }

    /** 远程重启标记：仅由“魈守护 重启手机”邮件指令在重启前写入；本地重启不会写 */
    public boolean pendingRemoteUnlock() { return sp.getBoolean("pending_remote_unlock", false); }

    public void setPendingRemoteUnlock(boolean v) {
        // 用 commit 确保重启前已落盘
        sp.edit().putBoolean("pending_remote_unlock", v).commit();
    }

    public int savedTimeout() { return sp.getInt("saved_timeout", 0); }
    public void setSavedTimeout(int v) { sp.edit().putInt("saved_timeout", v).apply(); }

    public int intervalMin() {
        try {
            return Math.max(1, Integer.parseInt(sp.getString("interval_min", "3").trim()));
        } catch (Exception e) {
            return 3;
        }
    }
    public void setIntervalMin(int v) { sp.edit().putString("interval_min", String.valueOf(Math.max(1, v))).apply(); }

    /** 是否启用自定义秒级邮箱检查间隔（最短 10 秒） */
    public boolean customInterval() { return sp.getBoolean("custom_interval", false); }
    public void setCustomInterval(boolean v) { sp.edit().putBoolean("custom_interval", v).apply(); }

    /** 自定义检查间隔（秒），范围 10–3600，默认 10 秒 */
    public int intervalSec() {
        try {
            return Math.max(10, Math.min(3600, Integer.parseInt(sp.getString("interval_sec", "10").trim())));
        } catch (Exception e) {
            return 10;
        }
    }
    public void setIntervalSec(int v) {
        sp.edit().putString("interval_sec", String.valueOf(Math.max(10, Math.min(3600, v)))).apply();
    }

    /** 统一邮箱检查间隔（毫秒）：自定义模式按秒，否则按分钟 */
    public long mailIntervalMs() {
        return customInterval() ? intervalSec() * 1000L : intervalMin() * 60000L;
    }

    public boolean autoRepair() { return sp.getBoolean("auto_repair", true); }
    public void setAutoRepair(boolean v) { sp.edit().putBoolean("auto_repair", v).apply(); }

    public boolean alertMail() { return sp.getBoolean("alert_mail", true); }
    public void setAlertMail(boolean v) { sp.edit().putBoolean("alert_mail", v).apply(); }

    public boolean replyMail() { return sp.getBoolean("reply_mail", true); }
    public void setReplyMail(boolean v) { sp.edit().putBoolean("reply_mail", v).apply(); }

    public boolean running() { return sp.getBoolean("running", false); }
    public void setRunning(boolean v) { sp.edit().putBoolean("running", v).apply(); }

    public long lastCheck() { return sp.getLong("last_check", 0); }
    public void setLastCheck(long v) { sp.edit().putLong("last_check", v).apply(); }

    public String lastStatus() { return sp.getString("last_status", "尚未体检"); }
    public void setLastStatus(String v) { sp.edit().putString("last_status", v).apply(); }

    public long lastMailCheck() { return sp.getLong("last_mail_check", 0); }
    public void setLastMailCheck(long v) { sp.edit().putLong("last_mail_check", v).apply(); }

    public String lastMailResult() { return sp.getString("last_mail_result", "尚未检查"); }
    public void setLastMailResult(String v) { sp.edit().putString("last_mail_result", v).apply(); }

    public String log() { return sp.getString("log", ""); }

    public synchronized void addLog(String line) {
        String ts = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.CHINA).format(new Date());
        String all = ts + "  " + line + "\n" + sp.getString("log", "");
        if (all.length() > 8000) all = all.substring(0, 8000);
        sp.edit().putString("log", all).apply();
    }

    public boolean isProcessedUid(String uid) {
        String s = "," + sp.getString("uids", "") + ",";
        return s.contains("," + uid + ",");
    }

    public synchronized void addProcessedUid(String uid) {
        String s = sp.getString("uids", "");
        if (s.isEmpty()) {
            s = uid;
        } else {
            String[] arr = s.split(",");
            StringBuilder sb = new StringBuilder(uid);
            int start = Math.max(0, arr.length - 199);
            for (int i = start; i < arr.length; i++) {
                sb.append(',').append(arr[i]);
            }
            s = sb.toString();
        }
        sp.edit().putString("uids", s).apply();
    }
}
