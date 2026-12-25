package com.xiao.guard;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends Activity {
    private Prefs prefs;
    private EditText etEmail, etCode, etAllow, etInterval, etIntervalSec, etPin;
    private CheckBox cbCustomInterval, cbRepair, cbAlert, cbReply;
    private TextView tvStatus, tvLog, tvMailInfo;
    private volatile boolean rootOk = false;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresher = new Runnable() {
        @Override
        public void run() {
            refreshUi();
            handler.postDelayed(this, 2000);
        }
    };

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new Prefs(this);
        setContentView(buildUi());
        loadFields();
        applyIntentExtras(getIntent());
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
            }
        }
    }

    private void applyIntentExtras(Intent it) {
        if (it == null) return;
        boolean changed = false;
        String e = it.getStringExtra("email");
        if (e != null && !e.isEmpty()) { prefs.setEmail(e.trim()); changed = true; }
        String c = it.getStringExtra("code");
        if (c != null && !c.isEmpty()) { prefs.setCode(c.trim()); changed = true; }
        String a = it.getStringExtra("allow");
        if (a != null) { prefs.setAllowFrom(a.trim()); changed = true; }
        String pin = it.getStringExtra("pin");
        if (pin != null && !pin.isEmpty()) { prefs.setPin(pin.trim()); changed = true; }
        String iv = it.getStringExtra("interval");
        if (iv != null) {
            try { prefs.setIntervalMin(Math.max(1, Integer.parseInt(iv.trim()))); changed = true; } catch (Exception ignored) { }
        }
        if (it.hasExtra("custom_interval")) {
            prefs.setCustomInterval(it.getBooleanExtra("custom_interval", false)); changed = true;
        }
        String is = it.getStringExtra("interval_sec");
        if (is != null) {
            try { prefs.setIntervalSec(Integer.parseInt(is.trim())); changed = true; } catch (Exception ignored) { }
        }
        if (it.hasExtra("start") && it.getBooleanExtra("start", false)) {
            loadFields();
            startGuard();
        } else if (changed) {
            loadFields();
        }
    }

    private View buildUi() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Color.parseColor("#F5F6F8"));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        root.setPadding(pad, pad, pad, pad);
        sv.addView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = new TextView(this);
        title.setText("魈守护");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Color.parseColor("#12261F"));
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("短信转发器保活 · 异常自动修复 · 邮箱关键词远程指令");
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        sub.setTextColor(Color.parseColor("#6B7280"));
        sub.setPadding(0, dp(2), 0, dp(10));
        root.addView(sub);

        tvStatus = new TextView(this);
        tvStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tvStatus.setTextColor(Color.parseColor("#111827"));
        tvStatus.setBackgroundColor(Color.WHITE);
        tvStatus.setPadding(dp(12), dp(10), dp(12), dp(10));
        tvStatus.setLineSpacing(dp(2), 1f);
        root.addView(tvStatus, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        addLabel(root, "远程指令邮箱（Pro 上的 QQ 邮箱账号）");
        etEmail = addEdit(root, "QQ邮箱账号", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        etCode = addEdit(root, "IMAP/SMTP 授权码（QQ邮箱设置-账户里生成）", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        etAllow = addEdit(root, "允许发指令的邮箱（可选，多个用逗号分隔）", InputType.TYPE_CLASS_TEXT);
        etInterval = addEdit(root, "检查邮箱间隔（分钟，默认 3；开启下方开关后此项不生效）", InputType.TYPE_CLASS_NUMBER);
        cbCustomInterval = addCheck(root, "自定义检查邮箱间隔（秒，最短 10 秒）");
        etIntervalSec = addEdit(root, "间隔秒数（10–3600，默认 10）", InputType.TYPE_CLASS_NUMBER);
        cbCustomInterval.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                applyIntervalUi(isChecked);
            }
        });

        addLabel(root, "锁屏密码（远程重启后自动解锁用，仅数字）");
        etPin = addEdit(root, "未设置，请输入锁屏密码（仅数字）", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        etPin.setSaveEnabled(false);
        etPin.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);

        cbRepair = addCheck(root, "转发器异常时自动修复并重启");
        cbRepair.setChecked(true);
        cbAlert = addCheck(root, "自动修复后发邮件通知我");
        cbAlert.setChecked(true);
        cbReply = addCheck(root, "收到指令后回执邮件");
        cbReply.setChecked(true);

        LinearLayout row1 = addRow(root);
        Button btnStart = addButton(row1, "保存并启动守护", true);
        Button btnStop = addButton(row1, "停止守护", false);

        LinearLayout row2 = addRow(root);
        Button btnCheck = addButton(row2, "立即体检", false);
        Button btnMail = addButton(row2, "立即检查邮箱", false);

        LinearLayout row3 = addRow(root);
        Button btnTest = addButton(row3, "测试发信", false);
        Button btnLog = addButton(row3, "查看日志", false);

        addLabel(root, "指令说明：发邮件给上面的 QQ 邮箱，标题或正文包含「魈守护」+ 关键词");
        TextView help = new TextView(this);
        help.setText("重启手机 — 重启手机\n解锁 / 进入桌面 — 解锁并回桌面\n截图 / 截屏 — 截图发到 6T 的QQ邮箱\n拍照 / 自拍 — 前置拍照并发邮箱\n屏幕常亮 / 恢复锁屏 — 控制自动锁屏\n重启 — 重启短信转发器\n修复 / 保活 — 重新授权并重启转发器\n状态 / 体检 / 自检 — 回复转发器健康状态\n手机电量 — 电量、温度、充电功率、限制状态\n限制充电 30W — 设置充电功率上限\n充电上限 80 — 充到 80% 停止充电\n取消充电上限 / 关闭充电限制 — 取消限制\n充电档位 3 / 充电档位自动 — 手动档位 / 自动\n充电状态 — 充电模块详细状态\n帮助 / help — 回复指令说明");
        help.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        help.setTextColor(Color.parseColor("#4B5563"));
        help.setLineSpacing(dp(2), 1f);
        root.addView(help);

        addLabel(root, "最近日志");
        tvLog = new TextView(this);
        tvLog.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tvLog.setTypeface(Typeface.MONOSPACE);
        tvLog.setTextColor(Color.parseColor("#374151"));
        tvLog.setBackgroundColor(Color.WHITE);
        tvLog.setPadding(dp(10), dp(8), dp(10), dp(8));
        tvLog.setLineSpacing(dp(1), 1f);
        root.addView(tvLog);

        btnStart.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startGuard();
            }
        });
        btnStop.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stopGuard();
            }
        });
        btnCheck.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                checkNow();
            }
        });
        btnMail.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                checkMailNow();
            }
        });
        btnTest.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                testMail();
            }
        });
        btnLog.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showLog();
            }
        });
        return sv;
    }

    private void addLabel(LinearLayout root, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setTextColor(Color.parseColor("#374151"));
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(0, dp(14), 0, dp(6));
        root.addView(tv);
    }

    private EditText addEdit(LinearLayout root, String hint, int inputType) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setInputType(inputType);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        et.setTextColor(Color.parseColor("#111827"));
        et.setHintTextColor(Color.parseColor("#9CA3AF"));
        et.setBackgroundColor(Color.WHITE);
        et.setPadding(dp(10), dp(8), dp(10), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        root.addView(et, lp);
        return et;
    }

    private CheckBox addCheck(LinearLayout root, String text) {
        CheckBox cb = new CheckBox(this);
        cb.setText(text);
        cb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        cb.setTextColor(Color.parseColor("#111827"));
        root.addView(cb);
        return cb;
    }

    private LinearLayout addRow(LinearLayout root) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        root.addView(row, lp);
        return row;
    }

    private Button addButton(LinearLayout row, String text, boolean primary) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        if (primary) {
            b.setTextColor(Color.WHITE);
            b.setBackgroundColor(Color.parseColor("#2BB673"));
        } else {
            b.setTextColor(Color.parseColor("#12261F"));
            b.setBackgroundColor(Color.parseColor("#E5E7EB"));
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(3), 0, dp(3), 0);
        row.addView(b, lp);
        return b;
    }

    private void loadFields() {
        etEmail.setText(prefs.email());
        etCode.setText(prefs.code());
        etAllow.setText(prefs.allowFrom());
        etInterval.setText(String.valueOf(prefs.intervalMin()));
        cbCustomInterval.setChecked(prefs.customInterval());
        etIntervalSec.setText(String.valueOf(prefs.intervalSec()));
        applyIntervalUi(prefs.customInterval());
        // 锁屏密码绝不回填明文，只提示是否已设置
        etPin.setText("");
        etPin.setHint(prefs.hasPin() ? "已设置（" + prefs.pin().length() + " 位，留空表示不修改）" : "未设置，请输入锁屏密码（仅数字）");
        cbRepair.setChecked(prefs.autoRepair());
        cbAlert.setChecked(prefs.alertMail());
        cbReply.setChecked(prefs.replyMail());
    }

    private void saveFields() {
        prefs.setEmail(etEmail.getText().toString().trim());
        prefs.setCode(etCode.getText().toString().trim());
        prefs.setAllowFrom(etAllow.getText().toString().trim());
        int m = 3;
        try {
            m = Integer.parseInt(etInterval.getText().toString().trim());
        } catch (Exception ignored) {
        }
        if (m < 1) m = 1;
        prefs.setIntervalMin(m);
        boolean custom = cbCustomInterval.isChecked();
        prefs.setCustomInterval(custom);
        int sec = 10;
        try {
            sec = Integer.parseInt(etIntervalSec.getText().toString().trim());
        } catch (Exception ignored) {
        }
        if (sec < 10) sec = 10;
        if (sec > 3600) sec = 3600;
        prefs.setIntervalSec(sec);
        applyIntervalUi(custom);
        String newPin = etPin.getText().toString().trim();
        if (!newPin.isEmpty()) {
            if (newPin.matches("[0-9]{4,12}")) {
                prefs.setPin(newPin);
            } else {
                Toast.makeText(this, "锁屏密码只能为 4-12 位数字，未修改", Toast.LENGTH_SHORT).show();
            }
        }
        etPin.setText("");
        etPin.setHint(prefs.hasPin() ? "已设置（" + prefs.pin().length() + " 位，留空表示不修改）" : "未设置，请输入锁屏密码（仅数字）");
        prefs.setAutoRepair(cbRepair.isChecked());
        prefs.setAlertMail(cbAlert.isChecked());
        prefs.setReplyMail(cbReply.isChecked());
    }

    private void applyIntervalUi(boolean custom) {
        etIntervalSec.setEnabled(custom);
        etIntervalSec.setTextColor(Color.parseColor(custom ? "#111827" : "#9CA3AF"));
        etInterval.setEnabled(!custom);
        etInterval.setTextColor(Color.parseColor(custom ? "#9CA3AF" : "#111827"));
    }

    private void startGuard() {
        saveFields();
        new Thread(new Runnable() {
            @Override
            public void run() {
                Root.exec("dumpsys deviceidle whitelist +com.xiao.guard; " +
                        "cmd appops set com.xiao.guard RUN_ANY_IN_BACKGROUND allow; " +
                        "cmd appops set com.xiao.guard SCHEDULE_EXACT_ALARM allow; " +
                        "pm grant com.xiao.guard android.permission.POST_NOTIFICATIONS 2>/dev/null; " +
                        "echo ok");
            }
        }).start();
        Intent i = new Intent(this, GuardService.class).setAction(GuardService.ACTION_START);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
        else startService(i);
        Toast.makeText(this, "魈守护已启动", Toast.LENGTH_SHORT).show();
        handler.postDelayed(refresher, 800);
    }

    private void stopGuard() {
        prefs.setRunning(false);
        stopService(new Intent(this, GuardService.class));
        Toast.makeText(this, "魈守护已停止", Toast.LENGTH_SHORT).show();
    }

    private void checkNow() {
        Toast.makeText(this, "正在体检…", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                final Health h = Health.check();
                prefs.setLastCheck(System.currentTimeMillis());
                prefs.setLastStatus(h.summary());
                rootOk = h.rootOk;
                if (!h.ok()) prefs.addLog("手动体检: " + h.problemsText());
            }
        }).start();
    }

    private void checkMailNow() {
        saveFields();
        if (prefs.email().isEmpty() || prefs.code().isEmpty()) {
            Toast.makeText(this, "请先填写邮箱账号和授权码", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent i = new Intent(this, GuardService.class).setAction(GuardService.ACTION_CHECK_MAIL);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
        else startService(i);
        Toast.makeText(this, "正在检查邮箱…", Toast.LENGTH_SHORT).show();
    }

    private void testMail() {
        saveFields();
        final String email = prefs.email();
        final String code = prefs.code();
        if (email.isEmpty() || code.isEmpty()) {
            Toast.makeText(this, "请先填写邮箱账号和授权码", Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(this, "正在发送测试邮件…", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                String m;
                try {
                    Smtp.send(email, code, email, "【魈守护】测试邮件",
                            "这是一封来自魈守护的测试邮件。\n\n收到这封邮件说明邮箱账号与授权码配置正确，魈守护可以正常发信。\n\n时间: " +
                                    new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(new Date()));
                    m = "测试邮件已发送到 " + email;
                    prefs.addLog("测试发信成功: " + email);
                } catch (Exception e) {
                    m = "发送失败: " + e.getMessage();
                    prefs.addLog("测试发信失败: " + e.getMessage());
                }
                final String msg = m;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show();
                    }
                });
            }
        }).start();
    }

    private void showLog() {
        new AlertDialog.Builder(this)
                .setTitle("魈守护日志")
                .setMessage(prefs.log().isEmpty() ? "暂无日志" : prefs.log())
                .setPositiveButton("关闭", null)
                .show();
    }

    private void refreshUi() {
        boolean alive = GuardService.alive;
        StringBuilder sb = new StringBuilder();
        sb.append("守护服务: ").append(alive ? "运行中" : (prefs.running() ? "已停止（待唤醒）" : "已停止")).append('\n');
        sb.append("Root 权限: ").append(rootOk ? "已授权" : "未授权/未检测").append('\n');
        sb.append("邮箱账号: ").append(prefs.email().isEmpty() ? "未配置" : prefs.email()).append('\n');
        sb.append("检查间隔: ").append(prefs.customInterval()
                ? (prefs.intervalSec() + " 秒（自定义）")
                : (prefs.intervalMin() + " 分钟")).append('\n');
        sb.append("最近体检: ").append(fmt(prefs.lastCheck())).append('\n');
        sb.append("转发器状态: ").append(prefs.lastStatus().replace('\n', ' ')).append('\n');
        sb.append("邮箱检查: ").append(fmt(prefs.lastMailCheck())).append(" · ").append(prefs.lastMailResult());
        tvStatus.setText(sb.toString());
        String log = prefs.log();
        if (log.length() > 1600) log = log.substring(0, 1600) + "\n…";
        tvLog.setText(log.isEmpty() ? "暂无日志" : log);
    }

    private static String fmt(long t) {
        if (t <= 0) return "从未";
        return new SimpleDateFormat("MM-dd HH:mm:ss", Locale.CHINA).format(new Date(t));
    }

    @Override
    protected void onResume() {
        super.onResume();
        new Thread(new Runnable() {
            @Override
            public void run() {
                rootOk = Root.available();
            }
        }).start();
        handler.post(refresher);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(refresher);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        applyIntentExtras(intent);
    }
}
