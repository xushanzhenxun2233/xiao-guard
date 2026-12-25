package com.xiao.simunlock;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Properties;

/** 魈·SIM自动解锁 设置界面：开关、卡1/卡2 PIN、卡槽模式、默认卡槽（PIN 加密保存且不回显明文） */
public class SettingsActivity extends Activity {

    private CheckBox cbEnabled;
    private EditText etPin1, etPin2;
    private Spinner spMode, spDefaultSlot;
    private TextView tvStatus;
    /** 当前已保存的 PIN（内存中，仅用于“留空不修改”与状态提示，不显示到界面） */
    private String curPin1 = "", curPin2 = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("魈·SIM自动解锁 设置");

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(40, 40, 40, 40);
        setContentView(root);

        cbEnabled = new CheckBox(this);
        cbEnabled.setText("开机自动输入 SIM PIN（每次开机最多尝试 1 次）");
        root.addView(cbEnabled);

        tvStatus = new TextView(this);
        tvStatus.setTextColor(0xFF666666);
        tvStatus.setTextSize(13);
        root.addView(tvStatus);

        root.addView(label("SIM 卡 1 PIN"));
        etPin1 = pinInput();
        root.addView(etPin1);

        root.addView(label("SIM 卡 2 PIN（预留，没插第二张卡可留空）"));
        etPin2 = pinInput();
        root.addView(etPin2);

        root.addView(label("卡槽选择模式"));
        spMode = new Spinner(this);
        spMode.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item,
                new String[]{"自动识别（按实际卡槽）", "强制使用 SIM 卡 1", "强制使用 SIM 卡 2"}));
        root.addView(spMode);

        root.addView(label("无法识别卡槽时的默认卡槽"));
        spDefaultSlot = new Spinner(this);
        spDefaultSlot.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item,
                new String[]{"SIM 卡 1", "SIM 卡 2"}));
        root.addView(spDefaultSlot);

        Button btnSave = new Button(this);
        btnSave.setText("保存设置");
        root.addView(btnSave, lp());

        TextView tip = new TextView(this);
        tip.setTextColor(0xFF888888);
        tip.setTextSize(12);
        tip.setText("安全策略：每次开机只提交一次 PIN，失败立即停止，不会反复尝试导致 SIM 卡锁死。\n"
                + "PIN 以密文保存在模块自己的设备加密存储中，界面不回显明文；已设置的 PIN 留空表示不修改，重新输入则覆盖。");
        root.addView(tip, lp());

        btnSave.setOnClickListener(new android.view.View.OnClickListener() {
            @Override
            public void onClick(android.view.View v) {
                save();
            }
        });
        load();
    }

    private TextView label(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(14);
        t.setPadding(0, 24, 0, 8);
        return t;
    }

    private EditText pinInput() {
        EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        e.setSingleLine(true);
        // 不保存输入状态、不参与自动填充/联想，避免明文被系统记住
        e.setSaveEnabled(false);
        e.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        e.setHint("输入 PIN 码");
        return e;
    }

    private LinearLayout.LayoutParams lp() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = 24;
        return p;
    }

    private static String maskInfo(String pin) {
        return pin == null || pin.isEmpty() ? "未设置" : "已设置（" + pin.length() + " 位）";
    }

    private void load() {
        Properties p = Config.loadFromContext(this);
        curPin1 = p.getProperty("pin1", "");
        curPin2 = p.getProperty("pin2", "");
        cbEnabled.setChecked("1".equals(p.getProperty("enabled", "1")));
        // 绝不把已保存的 PIN 回填到输入框（避免明文显示/被系统 dump 出来）
        etPin1.setText("");
        etPin2.setText("");
        etPin1.setHint(curPin1.isEmpty() ? "未设置，请输入 PIN 码" : "已设置，留空表示不修改（输入新 PIN 可覆盖）");
        etPin2.setHint(curPin2.isEmpty() ? "未设置，可留空" : "已设置，留空表示不修改（输入新 PIN 可覆盖）");
        String mode = p.getProperty("mode", "auto");
        spMode.setSelection("slot2".equals(mode) ? 2 : ("slot1".equals(mode) ? 1 : 0));
        spDefaultSlot.setSelection("1".equals(p.getProperty("default_slot", "0")) ? 1 : 0);
        tvStatus.setText("本次开机已尝试：" + (Config.triedThisBoot(this) ? "是（共 1 次，重启后才会重新尝试）" : "否")
                + "  |  模式：" + mode
                + "\nSIM 卡1 PIN：" + maskInfo(curPin1) + "  |  SIM 卡2 PIN：" + maskInfo(curPin2));
    }

    private void save() {
        String enabled = cbEnabled.isChecked() ? "1" : "0";
        String in1 = etPin1.getText().toString().trim();
        String in2 = etPin2.getText().toString().trim();
        if (!in1.isEmpty() && !in1.matches("[0-9]{4,8}")) {
            Toast.makeText(this, "SIM 卡1 PIN 只能为 4-8 位数字", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!in2.isEmpty() && !in2.matches("[0-9]{4,8}")) {
            Toast.makeText(this, "SIM 卡2 PIN 只能为 4-8 位数字", Toast.LENGTH_SHORT).show();
            return;
        }
        // 留空 = 保持原值；输入新值 = 覆盖
        String pin1 = in1.isEmpty() ? curPin1 : in1;
        String pin2 = in2.isEmpty() ? curPin2 : in2;
        int m = spMode.getSelectedItemPosition();
        String mode = m == 1 ? "slot1" : (m == 2 ? "slot2" : "auto");
        String defSlot = spDefaultSlot.getSelectedItemPosition() == 1 ? "1" : "0";
        boolean ok = Config.save(this, enabled, pin1, pin2, mode, defSlot);
        if (ok) {
            try {
                sendBroadcast(new Intent(Config.REFRESH_ACTION).setPackage("com.android.systemui"));
            } catch (Throwable ignored) {
            }
        }
        Toast.makeText(this, ok ? "已保存配置（PIN 已加密存储）" : "保存失败", Toast.LENGTH_SHORT).show();
        load();
    }
}
