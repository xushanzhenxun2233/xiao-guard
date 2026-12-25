package com.xiao.simunlock;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;

/**
 * 把模块配置暴露给 SystemUI 进程（platform_app / u0_aXXX）读取。
 * directBootAware：开机首次解锁前（SIM PIN 界面阶段）也能被查询；数据存 DE 存储。
 *
 *  query  content://com.xiao.simunlock.cfg/config -> enabled,pin1,pin2,mode,default_slot
 *  update content://com.xiao.simunlock.cfg/tried  (boot_id) -> 记录本次开机已尝试
 */
public class ConfigProvider extends ContentProvider {

    @Override
    public boolean onCreate() {
        try {
            Config.migrateAppPrefs(getContext());
        } catch (Throwable ignored) {
        }
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        // readApp 内部已把加密存储的 PIN 解密；Cursor 仅在进程间内存传递，不落盘明文
        java.util.Properties p = Config.readApp(getContext());
        MatrixCursor c = new MatrixCursor(Config.KEYS);
        c.addRow(new Object[]{
                p.getProperty("enabled", "1"),
                p.getProperty("pin1", ""),
                p.getProperty("pin2", ""),
                p.getProperty("mode", "auto"),
                p.getProperty("default_slot", "0")
        });
        return c;
    }

    @Override
    public String getType(Uri uri) {
        return "vnd.android.cursor.item/vnd.xgsim.config";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        if (uri != null && "tried".equals(uri.getLastPathSegment()) && values != null) {
            String bootId = values.getAsString("boot_id");
            if (bootId != null && !bootId.isEmpty()) {
                try {
                    Config.appPrefs(getContext()).edit().putString("tried_boot_id", bootId).commit();
                    return 1;
                } catch (Throwable ignored) {
                }
            }
        }
        return 0;
    }
}
