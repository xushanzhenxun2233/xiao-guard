package com.xiao.guard;

import java.util.Locale;

public class Unlock {
    /** 不再内置默认锁屏密码：未设置时直接返回错误，不使用硬编码密码尝试 */
    public static final String DEFAULT_PIN = "";

    // Android KeyEvent: KEYCODE_0=7 ... KEYCODE_9=16
    private static final int[] KEY_BY_DIGIT = {7, 8, 9, 10, 11, 12, 13, 14, 15, 16};
    // 连按两下 HOME，确保回到桌面第一屏
    private static final String HOME_TWICE = "input keyevent 3; sleep 0.35; input keyevent 3; sleep 0.35";

    /** 安全解锁：只输入一次锁屏密码，失败立即报错，绝不重试；遇到 SIM PIN 界面不使用锁屏密码尝试 */
    public static String unlockToHome(String pin) {
        if (pin == null || pin.trim().isEmpty()) {
            return "未设置锁屏密码，请先在「魈守护」里设置锁屏密码";
        }
        pin = pin.trim();
        for (int i = 0; i < pin.length(); i++) {
            if (pin.charAt(i) < '0' || pin.charAt(i) > '9') return "密码只能包含数字";
        }
        // 临时延长亮屏，避免远控解锁过程中屏幕熄灭；结束后一定恢复原值
        String oldTimeout = Root.exec("settings get system screen_off_timeout").out.trim();
        if (!oldTimeout.matches("\\d+")) oldTimeout = "15000";
        Root.exec("settings put system screen_off_timeout 60000; input keyevent 224; sleep 0.5");
        try {
            return unlockToHomeInner(pin);
        } finally {
            Root.exec("settings put system screen_off_timeout " + oldTimeout);
        }
    }

    private static String unlockToHomeInner(String pin) {
        String ui = dumpUi();
        String focus = Root.exec("dumpsys window | grep mCurrentFocus").out;
        if (isSimPinScreen(ui) || isSimPinFocus(focus)) {
            // SIM PIN 与锁屏密码是两套独立密码，绝不能用锁屏密码去尝试 SIM PIN（避免累计失败锁卡）
            return "检测到 SIM PIN 界面，已停止解锁（SIM PIN 由自动解锁模块处理，不会用锁屏密码尝试）";
        }
        return unlockScreenPassword(pin);
    }

    private static String unlockScreenPassword(String pin) {
        String state = Root.exec("dumpsys power | grep mWakefulness=; dumpsys window | grep -E 'mDreamingLockscreen|mCurrentFocus'").out;
        boolean locked = state != null && (state.contains("Dozing") || state.contains("Asleep")
                || state.contains("mDreamingLockscreen=true") || state.contains("Keyguard")
                || state.contains("NotificationShade") || state.contains("SystemUI"));
        if (!locked) {
            Root.exec(HOME_TWICE);
            return "已解锁并进入桌面";
        }
        // 先唤醒并上滑打开密码输入界面，等待动画稳定后再一次性输入
        Root.exec("input keyevent 224; sleep 0.5; input swipe 500 1900 500 600 250; sleep 0.8");
        String ui = dumpUi();
        if (isSimPinScreen(ui)) {
            return "检测到 SIM PIN 界面，已停止解锁（交给 LSPosed 模块处理）";
        }
        // 只提交一次、不重试：用系统自带 input text 一次性注入，避免逐键丢键或误触发指纹
        Root.exec("input text " + pin + "; sleep 1.5");
        String focus = Root.exec("dumpsys window | grep mCurrentFocus").out;
        focus = focus == null ? "" : focus.trim();
        if (focus.contains("launcher") || focus.contains("Launcher")) {
            Root.exec(HOME_TWICE);
            return "已解锁并进入桌面";
        }
        return "解锁未完成，已停止且不重试（避免锁屏密码错误次数累积）。当前界面: " + focus
                + "\n界面文字: " + brief(ui);
    }

    public static String dumpUi() {
        Root.Result r = Root.exec("timeout 6 uiautomator dump /data/local/tmp/xg_ui.xml >/dev/null 2>&1; timeout 3 cat /data/local/tmp/xg_ui.xml");
        return r.out == null ? "" : r.out;
    }

    public static boolean isSimPinScreen(String ui) {
        if (ui == null || ui.isEmpty()) return false;
        String u = ui.toLowerCase(Locale.US);
        return u.contains("sim 卡") || u.contains("sim卡") || u.contains("sim pin")
                || u.contains("pin 码") || u.contains("pin码") || u.contains("输入 pin")
                || u.contains("输入pin") || u.contains("解锁 sim") || u.contains("锁定 sim");
    }

    public static boolean isSimPinFocus(String focus) {
        if (focus == null) return false;
        String f = focus.toLowerCase(Locale.US);
        return f.contains("simpin") || f.contains("iccpin") || f.contains("sim_unlock");
    }

    private static String brief(String ui) {
        String s = ui.replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ").trim();
        return s.length() > 160 ? s.substring(0, 160) : s;
    }
}
