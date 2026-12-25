package com.xiao.guard;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Battery {
    public static final String CL = "/data/adb/modules/chargelimit/bin/chargelimit";

    public static String json() {
        Root.Result r = Root.exec("sh " + CL + " json 2>/dev/null");
        return r.out == null ? "" : r.out.trim();
    }

    public static String statusText() {
        Root.Result r = Root.exec("sh " + CL + " status 2>&1 | head -25");
        return r.out == null ? "" : r.out.trim();
    }

    public static String get(String json, String key) {
        if (json == null) return "";
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*(?:\"([^\"]*)\"|(-?[0-9.]+)|(true|false))").matcher(json);
        if (m.find()) {
            if (m.group(1) != null) return m.group(1);
            if (m.group(2) != null) return m.group(2);
            return m.group(3);
        }
        return "";
    }

    public static String report() {
        String j = json();
        if (j.isEmpty() || !j.startsWith("{")) {
            return fallback();
        }
        StringBuilder sb = new StringBuilder();
        String cap = get(j, "cap");
        String status = get(j, "status");
        String charging = get(j, "charging");
        String temp = get(j, "temp");
        String power = get(j, "power");
        String proto = get(j, "proto");
        String enabled = get(j, "enabled");
        String limitW = get(j, "limit_w");
        String level = get(j, "level");
        String socLimit = get(j, "soc_limit");
        String soh = get(j, "soh");
        String cycles = get(j, "cycle_count");
        String fcc = get(j, "fcc");
        String design = get(j, "design_cap");
        String eta = get(j, "eta_100_min");
        String etaAt = get(j, "eta_100_at");
        String presets = get(j, "presets");

        sb.append("手机电量: ").append(cap).append("%\n");
        sb.append("充电状态: ").append(statusText(status, charging)).append('\n');
        sb.append("电池温度: ").append(temp).append("℃\n");
        sb.append("电池功率: ").append(power).append("W\n");
        sb.append("充电协议: ").append(proto).append('\n');
        if ("1".equals(enabled)) {
            sb.append("功率限制: 开启 · 目标 ").append(limitW).append("W（档位 ").append(level).append("）\n");
        } else {
            sb.append("功率限制: 已关闭（原厂满速）\n");
        }
        sb.append("充电上限: ").append("0".equals(socLimit) || socLimit.isEmpty() ? "关闭" : socLimit + "%").append('\n');
        if ("1".equals(charging) && !eta.isEmpty() && !"0".equals(eta)) {
            sb.append("预计充满: 约 ").append(eta).append(" 分钟");
            if (!etaAt.isEmpty()) sb.append("（").append(etaAt).append("）");
            sb.append('\n');
        }
        if (!soh.isEmpty()) {
            sb.append("电池健康: SOH ").append(soh).append("% · 循环 ").append(cycles).append(" 次 · ")
                    .append(fcc).append("/").append(design).append("mAh\n");
        }
        if (!presets.isEmpty()) {
            sb.append("可用功率预设: ").append(presets).append("W\n");
        }
        return sb.toString().trim();
    }

    public static String reportStatus(String status) {
        return statusText(status, "");
    }

    private static String statusText(String status, String charging) {
        String s = status == null ? "" : status;
        if (s.equalsIgnoreCase("Charging")) return "充电中";
        if (s.equalsIgnoreCase("Discharging")) return "未充电（放电中）";
        if (s.equalsIgnoreCase("Full")) return "已充满（未在充电）";
        if (s.equalsIgnoreCase("Not charging")) return "未充电";
        if (s.isEmpty() || s.equalsIgnoreCase("Unknown")) {
            return "1".equals(charging) ? "充电中" : "未充电";
        }
        return s;
    }

    private static String fallback() {
        Root.Result r = Root.exec(
                "echo '#CAP'; cat /sys/class/power_supply/battery/capacity 2>/dev/null; " +
                "echo '#STATUS'; cat /sys/class/power_supply/battery/status 2>/dev/null; " +
                "echo '#TEMP'; cat /sys/class/power_supply/battery/temp 2>/dev/null; " +
                "echo '#CUR'; cat /sys/class/power_supply/battery/current_now 2>/dev/null; " +
                "echo '#VOL'; cat /sys/class/power_supply/battery/voltage_now 2>/dev/null");
        String out = r.out == null ? "" : r.out;
        String cap = sec(out, "#CAP");
        String st = sec(out, "#STATUS");
        String temp = sec(out, "#TEMP");
        String cur = sec(out, "#CUR");
        String vol = sec(out, "#VOL");
        StringBuilder sb = new StringBuilder();
        sb.append("手机电量: ").append(cap).append("%\n");
        sb.append("充电状态: ").append(statusText(st, "")).append('\n');
        try {
            sb.append("电池温度: ").append(String.format(java.util.Locale.US, "%.1f", Double.parseDouble(temp) / 10.0)).append("℃\n");
        } catch (Exception ignored) {
        }
        try {
            double c = Math.abs(Double.parseDouble(cur));
            double v = Double.parseDouble(vol);
            sb.append("电池电流: ").append(String.format(java.util.Locale.US, "%.0f", c / 1000.0)).append("mA\n");
            sb.append("电池电压: ").append(String.format(java.util.Locale.US, "%.2f", v / 1000000.0)).append("V\n");
        } catch (Exception ignored) {
        }
        return sb.toString().trim();
    }

    private static String sec(String out, String tag) {
        int i = out.indexOf(tag);
        if (i < 0) return "";
        int s = out.indexOf('\n', i);
        if (s < 0) return "";
        s++;
        int e = out.indexOf("\n#", s);
        String v = e < 0 ? out.substring(s) : out.substring(s, e);
        return v.trim();
    }
}
