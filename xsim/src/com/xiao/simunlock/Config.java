package com.xiao.simunlock;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

/**
 * 配置读写（不引用任何 Xposed API，设置界面 / ContentProvider / Hook 共用）。
 *
 * 说明：SystemUI 以独立 uid（u0_aXXX / platform_app）运行，对 /data/local/tmp（0771 shell:shell）
 * 没有写权限，所以配置改存模块 App 的设备加密 SharedPreferences（开机未解锁也可读），
 * 由 directBootAware 的 {@link ConfigProvider} 暴露给 SystemUI 进程查询；
 * 旧版 /data/local/tmp/xg_sim_pins.properties 仅作为兼容兜底读取。
 */
public final class Config {
    /** 旧版配置文件路径（兼容兜底） */
    public static final String PATH = "/data/local/tmp/xg_sim_pins.properties";
    public static final String LOG = "/data/local/tmp/xg_sim_unlock.log";
    public static final String FLAG_DIR = "/data/local/tmp/";

    public static final String AUTHORITY = "com.xiao.simunlock.cfg";
    public static final String PREFS = "xgsim";
    public static final Uri URI = Uri.parse("content://" + AUTHORITY + "/config");
    public static final Uri URI_TRIED = Uri.parse("content://" + AUTHORITY + "/tried");
    public static final String[] KEYS = {"enabled", "pin1", "pin2", "mode", "default_slot"};
    /** SystemUI 侧配置缓存文件名（放在 SystemUI 自己的 DE files 目录） */
    public static final String CACHE_FILE = "xg_sim_cfg.properties";
    /** 设置界面保存后通知 SystemUI 刷新配置缓存的广播 */
    public static final String REFRESH_ACTION = "com.xiao.simunlock.ACTION_REFRESH";

    private Config() {}

    public static Properties defaults() {
        Properties p = new Properties();
        p.setProperty("enabled", "1");
        p.setProperty("pin1", "");
        p.setProperty("pin2", "");
        p.setProperty("mode", "auto");
        p.setProperty("default_slot", "0");
        return p;
    }

    /** 模块 App 进程内使用：设备加密（DE）存储，开机首次解锁前也能读写 */
    public static SharedPreferences appPrefs(Context ctx) {
        Context de = ctx.createDeviceProtectedStorageContext();
        return de.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** 读取模块 App 配置（PIN 解密为明文，仅在内存中使用） */
    public static Properties readApp(Context ctx) {
        Properties p = defaults();
        try {
            SharedPreferences sp = appPrefs(ctx);
            p.setProperty("enabled", sp.getString("enabled", "1"));
            p.setProperty("pin1", Secret.dec(sp.getString("pin1", "")));
            p.setProperty("pin2", Secret.dec(sp.getString("pin2", "")));
            p.setProperty("mode", sp.getString("mode", "auto"));
            p.setProperty("default_slot", sp.getString("default_slot", "0"));
        } catch (Throwable ignored) {
        }
        return p;
    }

    /** 把旧版明文 PIN 一次性迁移为密文存储（DE prefs / 旧配置文件 / SystemUI 缓存均兼容明文读取） */
    public static void migrateAppPrefs(Context ctx) {
        try {
            SharedPreferences sp = appPrefs(ctx);
            SharedPreferences.Editor ed = sp.edit();
            boolean changed = false;
            for (String k : new String[]{"pin1", "pin2"}) {
                String v = sp.getString(k, "");
                if (v != null && !v.isEmpty() && !Secret.isEncrypted(v)) {
                    ed.putString(k, Secret.enc(v));
                    changed = true;
                }
            }
            if (changed) ed.commit();
        } catch (Throwable ignored) {
        }
    }

    /** 旧版文件配置（/data/local/tmp），仅作兼容兜底 */
    public static Properties loadLegacyFile() {
        Properties p = defaults();
        try (FileInputStream fis = new FileInputStream(PATH)) {
            p.load(fis);
        } catch (Throwable ignored) {
        }
        p.setProperty("pin1", Secret.dec(p.getProperty("pin1", "")));
        p.setProperty("pin2", Secret.dec(p.getProperty("pin2", "")));
        return p;
    }

    /** 查询模块 Provider 读取完整配置；Provider 不可用（如开机未解锁且无法启动）时返回 null */
    public static Properties queryProvider(Context ctx) {
        if (ctx == null) return null;
        Cursor c = null;
        try {
            c = ctx.getContentResolver().query(URI, null, null, null, null);
            if (c != null && c.moveToFirst()) {
                Properties p = defaults();
                boolean any = false;
                for (String k : KEYS) {
                    int idx = c.getColumnIndex(k);
                    if (idx >= 0) {
                        String v = c.getString(idx);
                        if (v != null) {
                            p.setProperty(k, v);
                            any = true;
                        }
                    }
                }
                if (any) return p;
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) {
                try {
                    c.close();
                } catch (Throwable ignored) {
                }
            }
        }
        return null;
    }

    /** SystemUI 侧读取配置缓存；不存在或损坏返回 null（文件内 PIN 为密文，读出时解密） */
    public static Properties readCache(File f) {
        if (f == null || !f.exists()) return null;
        try (FileInputStream fis = new FileInputStream(f)) {
            Properties p = defaults();
            p.load(fis);
            p.setProperty("pin1", Secret.dec(p.getProperty("pin1", "")));
            p.setProperty("pin2", Secret.dec(p.getProperty("pin2", "")));
            return p;
        } catch (Throwable t) {
            return null;
        }
    }

    /** SystemUI 侧写入配置缓存（供下次开机解锁前使用；PIN 加密后落盘） */
    public static void writeCache(File f, Properties p) {
        if (f == null || p == null) return;
        StringBuilder sb = new StringBuilder();
        for (String k : KEYS) {
            String v = p.getProperty(k, "");
            if ("pin1".equals(k) || "pin2".equals(k)) v = Secret.enc(v);
            sb.append(k).append('=').append(v).append('\n');
        }
        try (OutputStreamWriter w = new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8)) {
            w.write(sb.toString());
        } catch (Throwable ignored) {
        }
    }

    /** 设置界面 / Provider 进程内读取配置：优先 ContentProvider，其次旧文件，最后默认值 */
    public static Properties loadFromContext(Context ctx) {
        migrateAppPrefs(ctx);
        Properties p = queryProvider(ctx);
        if (p != null) return p;
        return readApp(ctx);
    }

    /** 设置界面保存：主写 DE SharedPreferences（PIN 加密），并尽力同步一份旧文件（同样加密） */
    public static boolean save(Context ctx, String enabled, String pin1, String pin2, String mode, String defaultSlot) {
        boolean ok = false;
        try {
            ok = appPrefs(ctx).edit()
                    .putString("enabled", enabled)
                    .putString("pin1", Secret.enc(pin1))
                    .putString("pin2", Secret.enc(pin2))
                    .putString("mode", mode)
                    .putString("default_slot", defaultSlot)
                    .commit();
        } catch (Throwable ignored) {
        }
        File f = new File(PATH);
        StringBuilder sb = new StringBuilder();
        sb.append("enabled=").append(enabled).append('\n');
        sb.append("pin1=").append(Secret.enc(pin1)).append('\n');
        sb.append("pin2=").append(Secret.enc(pin2)).append('\n');
        sb.append("mode=").append(mode).append('\n');
        sb.append("default_slot=").append(defaultSlot).append('\n');
        try (OutputStreamWriter w = new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8)) {
            w.write(sb.toString());
        } catch (Throwable ignored) {
        }
        return ok;
    }

    /** Hook 侧（SystemUI）上报“本次开机已尝试”，供设置界面显示状态（尽力而为） */
    public static void markTried(Context ctx, String bootId) {
        if (ctx == null) return;
        try {
            ContentValues cv = new ContentValues();
            cv.put("boot_id", bootId);
            ctx.getContentResolver().update(URI_TRIED, cv, null, null);
        } catch (Throwable ignored) {
        }
    }

    public static String bootId() {
        try (FileInputStream fis = new FileInputStream("/proc/sys/kernel/random/boot_id")) {
            byte[] b = new byte[64];
            int n = fis.read(b);
            return n > 0 ? new String(b, 0, n, StandardCharsets.UTF_8).trim() : "unknown";
        } catch (Throwable t) {
            return "unknown";
        }
    }

    /** 设置界面查询本次开机是否已尝试过（DE prefs 优先，其次旧标记文件） */
    public static boolean triedThisBoot(Context ctx) {
        String bootId = bootId();
        try {
            String v = appPrefs(ctx).getString("tried_boot_id", "");
            if (bootId.equals(v)) return true;
        } catch (Throwable ignored) {
        }
        return new File(FLAG_DIR, "xg_sim_tried_" + bootId).exists();
    }
}
