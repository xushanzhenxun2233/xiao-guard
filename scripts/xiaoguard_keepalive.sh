#!/system/bin/sh
# 魈守护进程存活兜底（Magisk /data/adb/service.d，root 权限）
# 背景：ColorOS 会在 BOOT_COMPLETED 拦截自启，也可能在内存紧张时杀掉后台进程；
#       本脚本每 30 秒检查一次，进程不存在即以 root 拉起前台服务。
# 防冻结说明：ColorOS HANS/OFreezer 熄屏约 10 秒会把后台进程冻进 do_freezer_trap，
#       root 广播/start-foreground-service 无法解冻，只有系统闹钟可以。
#       真正的防冻结由 App 内 8 秒精确闹钟（ACTION_KEEPALIVE）完成，本脚本不重复消耗资源。
# 日志：/data/local/tmp/xiaoguard_keepalive.log（自动截断）

LOG=/data/local/tmp/xiaoguard_keepalive.log
PIDFILE=/data/local/tmp/xiaoguard_keepalive.pid
PREFS=/data/user_de/0/com.xiao.guard/shared_prefs/guard.xml
PKG=com.xiao.guard
SVC=com.xiao.guard/.GuardService
A_START=com.xiao.guard.action.START

log() { echo "$(date '+%m-%d %H:%M:%S') $*" >> "$LOG"; }
trim_log() {
    n=$(wc -l < "$LOG" 2>/dev/null || echo 0)
    if [ "$n" -gt 200 ]; then
        tail -100 "$LOG" > "$LOG.tmp" 2>/dev/null && mv "$LOG.tmp" "$LOG" 2>/dev/null
    fi
}

# 单实例（pidfile 在 /data/local/tmp，重启后按 /proc 校验，避免残留锁）
if [ -f "$PIDFILE" ]; then
    old=$(cat "$PIDFILE" 2>/dev/null)
    if [ -n "$old" ] && [ -d "/proc/$old" ]; then
        grep -q "xiaoguard_keepalive" "/proc/$old/cmdline" 2>/dev/null && exit 0
    fi
fi
echo $$ > "$PIDFILE"

# 1) 等系统启动完成与 CE 存储可用
i=0
while [ "$(getprop sys.boot_completed)" != "1" ] && [ $i -lt 90 ]; do
    sleep 2
    i=$((i + 1))
done
i=0
while [ "$(getprop sys.user.0.ce_available)" != "true" ] && [ $i -lt 150 ]; do
    sleep 2
    i=$((i + 1))
done

# 2) 补一份 ColorOS 免冻结白名单与电池白名单（部分 ColorOS 版本读取，重启后生效；无效也不影响主方案）
cur=$(settings get secure no_frozen 2>/dev/null)
case "$cur" in
    *com.xiao.guard*) ;;
    *) settings put secure no_frozen "$cur,com.xiao.guard,cn.ppps.forwarder" 2>/dev/null ;;
esac
dumpsys deviceidle whitelist "+com.xiao.guard" "+cn.ppps.forwarder" >/dev/null 2>&1

log "watchdog started pid=$$"

# 3) 主循环：只在进程消失时拉起
i=0
while true; do
    p=$(pidof "$PKG" 2>/dev/null)
    if [ -z "$p" ]; then
        am start-foreground-service -n "$SVC" -a "$A_START" >/dev/null 2>&1
        log "guard not running, restarted"
    fi
    i=$((i + 1))
    sleep 30
    [ $((i % 10)) -eq 0 ] && trim_log
done
