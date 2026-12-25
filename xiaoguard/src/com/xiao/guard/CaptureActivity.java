package com.xiao.guard;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 透明激活页：让应用进入前台以通过 ColorOS 相机策略，完成后自动关闭 */
public class CaptureActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        final String content = getIntent().getStringExtra("content");
        new Thread(new Runnable() {
            @Override
            public void run() {
                Prefs prefs = new Prefs(CaptureActivity.this);
                ScreenKeeper.begin(CaptureActivity.this, prefs);
                try {
                    Thread.sleep(400);
                } catch (Exception ignored) {
                }
                String reply;
                byte[] data = FrontCamera.captureJpeg(CaptureActivity.this);
                if (data == null || data.length < 1000) {
                    reply = "前置拍照失败: " + (FrontCamera.lastError.isEmpty() ? "未知错误" : FrontCamera.lastError);
                } else {
                    String to = recipient(prefs, content);
                    String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.CHINA).format(new Date());
                    String body = "Ace Pro 前置摄像头照片（Camera2 API 直拍）\n时间: " + now()
                            + "\n大小: " + (data.length / 1024) + " KB";
                    try {
                        Smtp.sendAttachment(prefs.email(), prefs.code(), to,
                                "【魈守护】前置拍照", body, data,
                                "xiaoguard_front_" + stamp + ".jpg", "image/jpeg");
                        reply = "已前置拍照并发送到 " + to + "（" + (data.length / 1024) + " KB）";
                    } catch (Exception e) {
                        reply = "拍照成功，但邮件发送失败: " + e.getMessage();
                    }
                }
                prefs.addLog("前置拍照: " + reply);
                if (reply.contains("失败")) {
                    try {
                        Smtp.send(prefs.email(), prefs.code(), recipient(prefs, content),
                                "【魈守护】指令回执", reply + "\n\n时间: " + now());
                    } catch (Exception ignored) {
                    }
                }
                ScreenKeeper.end(CaptureActivity.this, prefs);
                new Handler(Looper.getMainLooper()).post(new Runnable() {
                    @Override
                    public void run() {
                        finish();
                    }
                });
            }
        }).start();
    }

    private static String recipient(Prefs p, String content) {
        String to = "";
        String allow = p.allowFrom().trim();
        if (!allow.isEmpty()) {
            String[] parts = allow.split("[,，;；\\s]+");
            if (parts.length > 0) to = parts[0].trim();
        }
        if (to.isEmpty()) to = p.email();
        if (content != null) {
            Matcher em = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}").matcher(content);
            if (em.find()) to = em.group();
        }
        return to;
    }

    private static String now() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(new Date());
    }
}
