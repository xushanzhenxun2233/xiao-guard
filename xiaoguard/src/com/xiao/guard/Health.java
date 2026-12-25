package com.xiao.guard;

import java.util.ArrayList;
import java.util.List;

public class Health {
    public static final String TARGET = "cn.ppps.forwarder";

    public boolean rootOk;
    public boolean processAlive;
    public boolean fgService;
    public boolean listenerBound;
    public boolean listenerAllowed;
    public boolean smsGranted;
    public boolean notifGranted;
    public boolean whitelisted;
    public final List<String> problems = new ArrayList<String>();

    public boolean ok() { return problems.isEmpty(); }

    public String problemsText() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < problems.size(); i++) {
            if (i > 0) sb.append("；");
            sb.append(problems.get(i));
        }
        return sb.toString();
    }

    public String summary() {
        StringBuilder sb = new StringBuilder();
        sb.append("转发器进程: ").append(processAlive ? "正常" : "未运行").append('\n');
        sb.append("前台服务: ").append(fgService ? "运行中" : "未运行").append('\n');
        sb.append("通知监听连接: ").append(listenerBound ? "已连接" : "未连接").append('\n');
        sb.append("通知监听授权: ").append(listenerAllowed ? "已授权" : "未授权").append('\n');
        sb.append("短信权限: ").append(smsGranted ? "已授予" : "缺失").append('\n');
        sb.append("通知权限: ").append(notifGranted ? "已授予" : "缺失").append('\n');
        sb.append("电池优化白名单: ").append(whitelisted ? "已加入" : "未加入").append('\n');
        sb.append("结论: ").append(ok() ? "全部正常" : "异常 → " + problemsText());
        return sb.toString();
    }

    public String shortLine() {
        return ok() ? "全部正常" : problemsText();
    }

    public static Health check() {
        Health h = new Health();
        String cmd =
            "echo '#ROOT'; id\n" +
            "echo '#PID'; pidof cn.ppps.forwarder\n" +
            "echo '#SVC'; dumpsys activity services cn.ppps.forwarder 2>/dev/null\n" +
            "echo '#LST'; settings get secure enabled_notification_listeners\n" +
            "echo '#PKG'; dumpsys package cn.ppps.forwarder 2>/dev/null | grep -E 'RECEIVE_SMS|POST_NOTIFICATIONS'\n" +
            "echo '#WL'; dumpsys deviceidle whitelist 2>/dev/null | grep cn.ppps.forwarder\n";
        Root.Result r = Root.exec(cmd);
        String out = r.out == null ? "" : r.out;
        h.rootOk = out.contains("uid=0");
        if (!h.rootOk) {
            h.problems.add("未获取到 root 权限");
            return h;
        }
        String pid = section(out, "#PID");
        String svc = section(out, "#SVC");
        String lst = section(out, "#LST");
        String pkg = section(out, "#PKG");
        String wl = section(out, "#WL");

        h.processAlive = !pid.trim().isEmpty() && pid.trim().matches("[0-9 ]+");

        h.fgService = false;
        int idx = svc.indexOf(".service.ForegroundService");
        if (idx >= 0) {
            int next = svc.indexOf("ServiceRecord{", idx);
            String block = next > 0 ? svc.substring(idx, next) : svc.substring(idx);
            h.fgService = block.contains("isForeground=true");
        }
        h.listenerBound = svc.contains(".service.NotificationService");
        h.listenerAllowed = lst.contains("cn.ppps.forwarder/cn.ppps.forwarder.service.NotificationService");
        h.smsGranted = pkg.contains("android.permission.RECEIVE_SMS: granted=true");
        h.notifGranted = pkg.contains("android.permission.POST_NOTIFICATIONS: granted=true");
        h.whitelisted = wl.contains("cn.ppps.forwarder");

        if (!h.processAlive) h.problems.add("转发器进程未运行");
        if (!h.fgService) h.problems.add("前台服务未运行");
        if (!h.listenerBound) h.problems.add("通知监听未连接");
        if (!h.listenerAllowed) h.problems.add("通知监听未授权");
        if (!h.smsGranted) h.problems.add("短信权限缺失");
        if (!h.notifGranted) h.problems.add("通知权限缺失");
        if (!h.whitelisted) h.problems.add("未加入电池优化白名单");
        return h;
    }

    private static String section(String out, String tag) {
        int i = out.indexOf(tag);
        if (i < 0) return "";
        int start = out.indexOf('\n', i);
        if (start < 0) return "";
        start++;
        int end = out.indexOf("\n#", start);
        return end < 0 ? out.substring(start) : out.substring(start, end);
    }
}
