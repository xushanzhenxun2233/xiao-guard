package com.xiao.simunlock;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.telephony.TelephonyManager;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicBoolean;

import io.github.libxposed.api.XposedInterface.Chain;
import io.github.libxposed.api.XposedInterface.ExceptionMode;
import io.github.libxposed.api.XposedInterface.Hooker;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface.PackageLoadedParam;
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam;

/**
 * 魈·SIM 自动解锁 —— libxposed API 102 入口。
 *
 * ColorOS 13 实际 Hook：
 *   com.oplusos.systemui.keyguard.security.view.KeyguardSimPinView.checkSimPikOrPuk()
 *   BaseKeyguardSecurityView.getMEntry() / setMEntry(String)
 *   BaseKeyguardSimView.getMSlotId()
 * 在 checkSimPikOrPuk 执行前把配置 PIN 写入 mEntry，让系统自己走唯一一次校验。
 * AOSP 路径（KeyguardSimPinViewController / KeyguardSimPinView）作为兜底保留。
 *
 * 注意：SystemUI 以独立 uid（u0_aXXX / platform_app）运行，不能写 /data/local/tmp，
 * 因此日志与“本次开机已尝试”标记写到 SystemUI 的设备加密 files 目录（解锁前可写），
 * 配置通过 directBootAware 的 ConfigProvider 读取。
 */
public class XposedEntry extends XposedModule {

    private static final String TAG = "XiaoSimUnlock";
    private static final String LOG_NAME = "xg_sim_unlock.log";
    private static final String FLAG_PREFIX = "xg_sim_tried_";

    private final AtomicBoolean mInstalled = new AtomicBoolean(false);
    private final AtomicBoolean mTriedInProcess = new AtomicBoolean(false);
    private final AtomicBoolean mReceiverRegistered = new AtomicBoolean(false);
    private volatile File mLogDir;

    /* ---------------- libxposed 生命周期 ---------------- */

    @Override
    public void onModuleLoaded(ModuleLoadedParam param) {
        log("module loaded in process " + param.getProcessName());
    }

    @Override
    public void onPackageLoaded(PackageLoadedParam param) {
        if (!"com.android.systemui".equals(param.getPackageName())) return;
        installHooks(param.getDefaultClassLoader());
    }

    @Override
    public void onPackageReady(PackageReadyParam param) {
        if (!"com.android.systemui".equals(param.getPackageName())) return;
        installHooks(param.getClassLoader());
    }

    private void installHooks(ClassLoader cl) {
        if (cl == null) return;
        if (!mInstalled.compareAndSet(false, true)) return;
        log("SystemUI loaded, installing SIM PIN hook (api=" + getApiVersion()
                + " fw=" + safeFw() + ")");

        // 1) ColorOS 主路径（真实生效路径）
        hookOplusCheck(cl, "com.oplusos.systemui.keyguard.security.view.KeyguardSimPinView");
        hookOplusCheck(cl, "com.oplusos.systemui.keyguard.security.view.BaseKeyguardSimView");
        // 关键：ColorOS 的 checkSimPikOrPuk 只在用户点“确定”按钮时才调用，
        // 开机没人点，所以还要在 SIM PIN 界面显示（onResume）后主动注入并触发一次校验
        hookOplusResume(cl);

        // 2) AOSP 兜底路径
        hookAospController(cl);
        hookAospView(cl);
    }

    private String safeFw() {
        try {
            return getFrameworkName() + "/" + getFrameworkVersion();
        } catch (Throwable t) {
            return "unknown";
        }
    }

    /* ---------------- ColorOS 主路径 ---------------- */

    /** Hook ColorOS 的 checkSimPikOrPuk(): 在校验前注入 mEntry，然后放行原方法提交一次 */
    private void hookOplusCheck(ClassLoader cl, String className) {
        Class<?> c = findClass(cl, className);
        if (c == null) {
            log(className + " not found");
            return;
        }
        if (Modifier.isAbstract(c.getModifiers())) {
            // BaseKeyguardSimView 的 checkSimPikOrPuk 是抽象方法，无法（也不需要）Hook
            log("skip abstract class " + className);
            return;
        }
        boolean hooked = false;
        for (final Method m : c.getDeclaredMethods()) {
            if ("checkSimPikOrPuk".equals(m.getName()) && m.getParameterTypes().length == 0) {
                try {
                    hook(m).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(new Hooker() {
                        @Override
                        public Object intercept(Chain chain) throws Throwable {
                            try {
                                injectOplusEntry(chain.getThisObject());
                            } catch (Throwable t) {
                                log("inject error: " + t);
                            }
                            return chain.proceed();
                        }
                    });
                    hooked = true;
                    log("hooked " + className + ".checkSimPikOrPuk");
                } catch (Throwable t) {
                    log("hook " + className + " failed: " + t);
                }
            }
        }
        if (!hooked) log("checkSimPikOrPuk not found in " + className);
    }

    /**
     * Hook BaseKeyguardSimView.onResume(int)：SIM PIN 界面真正显示时（onResume）延迟一小会儿，
     * 注入 PIN 并调用 checkSimPikOrPuk() 走系统唯一一次校验。
     */
    private void hookOplusResume(ClassLoader cl) {
        Class<?> base = findClass(cl, "com.oplusos.systemui.keyguard.security.view.BaseKeyguardSimView");
        if (base == null) {
            log("BaseKeyguardSimView not found, no auto-submit");
            return;
        }
        for (final Method m : base.getDeclaredMethods()) {
            if ("onResume".equals(m.getName()) && m.getParameterTypes().length == 1
                    && m.getParameterTypes()[0] == int.class) {
                try {
                    hook(m).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(new Hooker() {
                        @Override
                        public Object intercept(Chain chain) throws Throwable {
                            Object result = chain.proceed();
                            try {
                                Object self = chain.getThisObject();
                                if (self != null && "com.oplusos.systemui.keyguard.security.view.KeyguardSimPinView"
                                        .equals(self.getClass().getName())) {
                                    scheduleAutoSubmit(self, 0);
                                }
                            } catch (Throwable t) {
                                log("onResume post error: " + t);
                            }
                            return result;
                        }
                    });
                    log("hooked BaseKeyguardSimView.onResume");
                } catch (Throwable t) {
                    log("hook BaseKeyguardSimView.onResume failed: " + t);
                }
            }
        }
    }

    private void scheduleAutoSubmit(final Object view, final int attempt) {
        long delay = attempt == 0 ? 1200L : 1000L;
        try {
            new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                @Override
                public void run() {
                    try {
                        tryAutoSubmit(view, attempt);
                    } catch (Throwable t) {
                        log("auto-submit error: " + t);
                    }
                }
            }, delay);
        } catch (Throwable t) {
            log("scheduleAutoSubmit failed: " + t);
        }
    }

    private void tryAutoSubmit(Object view, int attempt) {
        if (view == null) return;
        if (mTriedInProcess.get()) {
            log("auto-submit: already tried in this process, skip");
            return;
        }
        Context ctx = ctxOf(view);
        initLogDir(ctx);
        ensureRefreshReceiver(ctx);
        if (!isViewShown(view)) {
            if (attempt < 4) {
                scheduleAutoSubmit(view, attempt + 1);
            } else {
                log("auto-submit: view not visible after retries, give up");
            }
            return;
        }
        Properties cfg = loadCfg(ctx);
        if (!"1".equals(cfg.getProperty("enabled", "1"))) {
            log("auto-submit: disabled by config");
            return;
        }
        String pin = pickPin(view, cfg);
        if (pin == null || pin.length() < 4) {
            log("auto-submit: no PIN configured for current slot");
            return;
        }
        String cur = callString(view, "getMEntry");
        if (cur != null && cur.length() >= 4) {
            log("auto-submit: entry already filled (user typing), skip");
            return;
        }
        int slot = resolveSlot(view, cfg);
        Integer simState = simState(ctx, slot);
        if (simState != null && simState != TelephonyManager.SIM_STATE_PIN_REQUIRED) {
            // 只有 SIM 确实处于“需要 PIN”状态才提交，避免误尝试消耗重试次数
            log("auto-submit: sim state=" + simState + " (slot " + slot + ") not PIN_REQUIRED, skip");
            return;
        }
        // 每次开机只允许一次尝试，先落盘标记，避免任何重复提交锁死 SIM
        if (!markTriedOnce(ctx)) return;

        log("auto-submit: injecting PIN and submitting (slot=" + slot + ", simState=" + simState + ")");
        try {
            callVoid(view, "setMEntry", pin);
            Method m = findMethod(view.getClass(), "checkSimPikOrPuk");
            if (m == null) {
                log("auto-submit: checkSimPikOrPuk method not found");
                return;
            }
            m.setAccessible(true);
            m.invoke(view);
            log("auto-submit: checkSimPikOrPuk invoked");
        } catch (Throwable t) {
            log("auto-submit failed: " + t);
        }
    }

    private static boolean isViewShown(Object view) {
        if (!(view instanceof View)) return true;
        try {
            View v = (View) view;
            return v.isAttachedToWindow() && v.getVisibility() == View.VISIBLE
                    && v.getWindowVisibility() == View.VISIBLE;
        } catch (Throwable t) {
            return true;
        }
    }

    private static Integer simState(Context ctx, int slot) {
        if (ctx == null) return null;
        try {
            TelephonyManager tm = (TelephonyManager) ctx.getSystemService(Context.TELEPHONY_SERVICE);
            if (tm == null) return null;
            return tm.getSimState(slot);
        } catch (Throwable t) {
            return null;
        }
    }

    private void injectOplusEntry(Object view) {
        if (view == null) return;
        Context ctx = ctxOf(view);
        initLogDir(ctx);
        ensureRefreshReceiver(ctx);
        Properties cfg = loadCfg(ctx);
        if (!"1".equals(cfg.getProperty("enabled", "1"))) {
            log("disabled by config");
            return;
        }
        String pin = pickPin(view, cfg);
        if (pin == null || pin.length() < 4) {
            log("no PIN configured for current slot");
            return;
        }
        String cur = callString(view, "getMEntry");
        if (cur != null && cur.length() >= 4) {
            // 用户已经开始输入，不覆盖，也不额外提交
            log("entry already filled, skip");
            return;
        }
        // 每次开机只允许一次尝试，先落盘标记，避免任何重复提交锁死 SIM
        if (!markTriedOnce(ctx)) return;

        log("injecting PIN into mEntry (pin len=" + pin.length() + ")");
        try {
            callVoid(view, "setMEntry", pin);
            log("setMEntry ok, letting checkSimPikOrPuk submit once");
        } catch (Throwable t) {
            log("setMEntry failed: " + t);
        }
    }

    /**
     * 每次开机只尝试一次，防止 SIM 卡被锁。
     * 进程内 AtomicBoolean 兜底 + 设备加密目录下 xg_sim_tried_<boot_id> 标记文件（跨 SystemUI 重启仍有效）。
     */
    private boolean markTriedOnce(Context ctx) {
        if (!mTriedInProcess.compareAndSet(false, true)) {
            log("already tried in this process, skip (avoid SIM lock)");
            return false;
        }
        String bootId = bootId();
        if (ctx != null) {
            try {
                Context de = ctx.createDeviceProtectedStorageContext();
                File dir = de.getFilesDir();
                if (dir != null) {
                    dir.mkdirs();
                    mLogDir = dir;
                    File flag = new File(dir, FLAG_PREFIX + bootId);
                    if (flag.exists()) {
                        log("already tried this boot, skip (avoid SIM lock)");
                        return false;
                    }
                    try {
                        FileOutputStream fos = new FileOutputStream(flag);
                        fos.write("1".getBytes(StandardCharsets.UTF_8));
                        fos.close();
                        log("boot flag written: " + flag.getAbsolutePath());
                    } catch (Throwable t) {
                        log("cannot write boot flag: " + t);
                    }
                    Config.markTried(ctx, bootId);
                    return true;
                }
            } catch (Throwable t) {
                log("boot flag dir error: " + t);
            }
        }
        // 没有 Context 时退化到旧路径
        File flag = new File(Config.FLAG_DIR, FLAG_PREFIX + bootId);
        if (flag.exists()) {
            log("already tried this boot, skip (avoid SIM lock)");
            return false;
        }
        try {
            new FileOutputStream(flag).write("1".getBytes(StandardCharsets.UTF_8));
            log("legacy boot flag written");
        } catch (Throwable t) {
            log("cannot write legacy boot flag: " + t);
        }
        return true;
    }

    /** 解析当前 SIM 卡槽：强制模式优先，否则 getMSlotId()，再否则 default_slot */
    private int resolveSlot(Object view, Properties cfg) {
        String mode = cfg.getProperty("mode", "auto").trim().toLowerCase();
        if ("slot1".equals(mode) || "card1".equals(mode) || "sim1".equals(mode)) return 0;
        if ("slot2".equals(mode) || "card2".equals(mode) || "sim2".equals(mode)) return 1;
        int slot = -1;
        try {
            Object v = callInt(view, "getMSlotId");
            if (v instanceof Integer && (Integer) v >= 0) slot = (Integer) v;
        } catch (Throwable ignored) {
        }
        if (slot < 0) {
            try {
                slot = Integer.parseInt(cfg.getProperty("default_slot", "0").trim());
            } catch (Throwable ignored) {
                slot = 0;
            }
        }
        return slot;
    }

    /** 根据 mode / getMSlotId() 选 pin1 / pin2 */
    private String pickPin(Object view, Properties cfg) {
        String mode = cfg.getProperty("mode", "auto").trim().toLowerCase();
        int slot = resolveSlot(view, cfg);
        String key = slot == 1 ? "pin2" : "pin1";
        String pin = cfg.getProperty(key, "").trim();
        if (pin.isEmpty() && slot == 1 && "auto".equals(mode)) {
            pin = cfg.getProperty("pin1", "").trim();
            log("pin2 empty, fallback to pin1");
        }
        log("resolved slot=" + slot + " key=" + key + " mode=" + mode);
        return pin.isEmpty() ? null : pin;
    }

    /* ---------------- AOSP 兜底（部分机型可能用 AOSP 视图） ---------------- */

    private void hookAospController(ClassLoader cl) {
        final Class<?> ctrl = findClass(cl, "com.android.keyguard.KeyguardSimPinViewController");
        if (ctrl == null) return;
        for (final Constructor<?> c : ctrl.getDeclaredConstructors()) {
            try {
                hook(c).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(new Hooker() {
                    @Override
                    public Object intercept(Chain chain) throws Throwable {
                        final Object controller = chain.getThisObject();
                        Object result = chain.proceed();
                        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    tryFillAosp(controller);
                                } catch (Throwable t) {
                                    log("AOSP fill error: " + t);
                                }
                            }
                        }, 1800);
                        return result;
                    }
                });
                log("hooked AOSP controller ctor");
            } catch (Throwable t) {
                log("hook AOSP controller failed: " + t);
            }
        }
    }

    private void hookAospView(ClassLoader cl) {
        Class<?> view = findClass(cl, "com.android.keyguard.KeyguardSimPinView");
        if (view == null) return;
        for (final Method m : view.getDeclaredMethods()) {
            if ("checkPin".equals(m.getName()) && m.getParameterTypes().length == 1
                    && m.getParameterTypes()[0] == String.class) {
                try {
                    hook(m).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(new Hooker() {
                        @Override
                        public Object intercept(Chain chain) throws Throwable {
                            List<Object> args = chain.getArgs();
                            Object a0 = args.isEmpty() ? null : args.get(0);
                            if (a0 == null || String.valueOf(a0).length() < 4) {
                                Object self = chain.getThisObject();
                                Context ctx = ctxOf(self);
                                initLogDir(ctx);
                                String pin = pickPin(self, loadCfg(ctx));
                                if (pin != null) {
                                    log("AOSP checkPin fallback -> configured PIN");
                                    return chain.proceed(new Object[]{pin});
                                }
                            }
                            return chain.proceed();
                        }
                    });
                    log("hooked AOSP checkPin");
                } catch (Throwable t) {
                    log("hook AOSP checkPin failed: " + t);
                }
            }
        }
    }

    private void tryFillAosp(Object controller) {
        Context ctx = ctxOf(controller);
        initLogDir(ctx);
        Properties cfg = loadCfg(ctx);
        if (!"1".equals(cfg.getProperty("enabled", "1"))) return;
        String pin = pickPin(controller, cfg);
        if (pin == null || pin.length() < 4) return;
        if (!markTriedOnce(ctx)) return;
        View root = findView(controller);
        EditText et = root == null ? null : findEditText(root);
        if (et == null) {
            log("AOSP PIN EditText not found");
            return;
        }
        et.setText(pin);
        et.setSelection(pin.length());
        for (String name : new String[]{"checkPin", "onPinEntered", "verifyPin"}) {
            Method m = findMethod(controller.getClass(), name);
            if (m == null) continue;
            try {
                m.setAccessible(true);
                if (m.getParameterTypes().length == 0) m.invoke(controller);
                else if (m.getParameterTypes()[0] == String.class) m.invoke(controller, pin);
                else continue;
                log("AOSP submitted via " + name);
                return;
            } catch (Throwable ignored) {
            }
        }
        View btn = findArrowButton(root);
        if (btn != null) {
            btn.performClick();
            log("AOSP submitted via arrow button");
        }
    }

    /* ---------------- Context / 日志目录 ---------------- */

    private Context ctxOf(Object obj) {
        try {
            if (obj instanceof View) {
                Context c = ((View) obj).getContext();
                if (c != null) return c;
            }
        } catch (Throwable ignored) {
        }
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Method m = at.getMethod("currentApplication");
            Object app = m.invoke(null);
            if (app instanceof Context) return (Context) app;
        } catch (Throwable ignored) {
        }
        return null;
    }

    private void initLogDir(Context ctx) {
        if (mLogDir != null || ctx == null) return;
        try {
            Context de = ctx.createDeviceProtectedStorageContext();
            File d = de.getFilesDir();
            if (d != null) {
                d.mkdirs();
                mLogDir = d;
            }
        } catch (Throwable ignored) {
        }
    }

    /* ---------------- 反射工具 ---------------- */

    private static Object callInt(Object obj, String name) {
        try {
            Method m = findMethod(obj.getClass(), name);
            if (m == null) return null;
            m.setAccessible(true);
            return m.getParameterTypes().length == 0 ? m.invoke(obj) : null;
        } catch (Throwable t) {
            return null;
        }
    }

    private static String callString(Object obj, String name) {
        try {
            Object r = callInt(obj, name);
            return r instanceof String ? (String) r : null;
        } catch (Throwable t) {
            return null;
        }
    }

    private static void callVoid(Object obj, String name, String arg) throws Throwable {
        Method m = findMethod(obj.getClass(), name, String.class);
        if (m == null) throw new NoSuchMethodError(name + "(String)");
        m.setAccessible(true);
        m.invoke(obj, arg);
    }

    private static View findView(Object controller) {
        if (controller instanceof View) return (View) controller;
        Object v = getFieldDeep(controller, "mView");
        return v instanceof View ? (View) v : null;
    }

    private static EditText findEditText(View v) {
        if (v instanceof EditText) return (EditText) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                EditText e = findEditText(g.getChildAt(i));
                if (e != null) return e;
            }
        }
        return null;
    }

    private static View findArrowButton(View v) {
        if (!(v instanceof ViewGroup)) return null;
        ViewGroup g = (ViewGroup) v;
        for (int i = 0; i < g.getChildCount(); i++) {
            View c = g.getChildAt(i);
            String id = "";
            try {
                if (c.getId() != View.NO_ID) id = c.getResources().getResourceEntryName(c.getId());
            } catch (Throwable ignored) {
            }
            if (id.toLowerCase().contains("arrow") || id.toLowerCase().contains("unlock")
                    || id.toLowerCase().contains("ok") || id.toLowerCase().contains("next")) return c;
            View r = findArrowButton(c);
            if (r != null) return r;
        }
        return null;
    }

    private static Object getFieldDeep(Object obj, String name) {
        Class<?> c = obj == null ? null : obj.getClass();
        while (c != null) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(obj);
            } catch (Throwable t) {
                c = c.getSuperclass();
            }
        }
        return null;
    }

    private static Method findMethod(Class<?> c, String name) {
        Class<?> k = c;
        while (k != null) {
            for (Method m : k.getDeclaredMethods()) {
                if (m.getName().equals(name) && m.getParameterTypes().length == 0) return m;
            }
            k = k.getSuperclass();
        }
        return null;
    }

    private static Method findMethod(Class<?> c, String name, Class<?> arg) {
        Class<?> k = c;
        while (k != null) {
            for (Method m : k.getDeclaredMethods()) {
                if (m.getName().equals(name) && m.getParameterTypes().length == 1
                        && m.getParameterTypes()[0] == arg) return m;
            }
            k = k.getSuperclass();
        }
        return null;
    }

    private static Class<?> findClass(ClassLoader cl, String name) {
        try {
            return cl.loadClass(name);
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * 监听设置界面的“配置已更新”广播：解锁后 Provider 可用，此时刷新配置缓存到 SystemUI 的 DE 目录，
     * 保证下次开机（首次解锁前）也能读到最新配置。
     */
    private void ensureRefreshReceiver(final Context ctx) {
        if (ctx == null || !mReceiverRegistered.compareAndSet(false, true)) return;
        try {
            final Context app = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
            IntentFilter filter = new IntentFilter(Config.REFRESH_ACTION);
            BroadcastReceiver receiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent i) {
                    new Thread(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                Properties p = Config.queryProvider(app);
                                if (p != null) {
                                    cacheCfg(p);
                                    if (mTriedInProcess.get()) Config.markTried(app, bootId());
                                    log("config refreshed from provider by broadcast");
                                } else {
                                    log("config refresh failed: provider unavailable");
                                }
                            } catch (Throwable t) {
                                log("config refresh error: " + t);
                            }
                        }
                    }, "xgsim-cfg-refresh").start();
                }
            };
            if (Build.VERSION.SDK_INT >= 33) {
                ctx.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                ctx.registerReceiver(receiver, filter);
            }
            log("config refresh receiver registered");
        } catch (Throwable t) {
            mReceiverRegistered.set(false);
            log("register refresh receiver failed: " + t);
        }
    }

    private void cacheCfg(Properties p) {
        File dir = mLogDir;
        if (dir != null && p != null) {
            Config.writeCache(new File(dir, Config.CACHE_FILE), p);
        }
    }

    /**
     * SystemUI 侧读取配置：
     *   1) ContentProvider（可用时）→ 同时刷新本地缓存
     *   2) SystemUI DE 目录下的缓存文件（开机首次解锁前 Provider 不可用时的主路径）
     *   3) 旧版 /data/local/tmp/xg_sim_pins.properties
     *   4) 内置默认值
     */
    private Properties loadCfg(Context ctx) {
        try {
            if (ctx != null) {
                Properties p = Config.queryProvider(ctx);
                if (p != null) {
                    cacheCfg(p);
                    return p;
                }
                File dir = mLogDir;
                if (dir != null) {
                    Properties c = Config.readCache(new File(dir, Config.CACHE_FILE));
                    if (c != null) {
                        log("config loaded from cache");
                        return c;
                    }
                }
            }
        } catch (Throwable t) {
            log("loadCfg error: " + t);
        }
        return Config.loadLegacyFile();
    }

    private static String bootId() {
        return Config.bootId();
    }

    /* ---------------- 日志 ---------------- */

    private void log(String s) {
        File dir = mLogDir;
        if (dir != null) {
            try {
                FileOutputStream fos = new FileOutputStream(new File(dir, LOG_NAME), true);
                fos.write(("xg-sim " + s + "\n").getBytes(StandardCharsets.UTF_8));
                fos.close();
            } catch (Throwable ignored) {
            }
        }
        try {
            log(Log.INFO, TAG, s);
        } catch (Throwable ignored) {
        }
    }
}
