#!/system/bin/sh
# 魈守护开机自启兜底（Magisk service.d，root 权限）
# 背景：ColorOS 会在 BOOT_COMPLETED 阶段拦截部分应用（含魈守护）的后台启动，
#       导致 App 自己的 BootReceiver 启动不了守护服务。
# 方案：等系统启动完成且用户首次解锁（CE 存储可用）后，由 root 直接 start-foreground-service 拉起守护，
#       多次重试直到进程存活；与 App 自身的 BootReceiver 互不冲突（服务已存在时重复启动是幂等的）。
# 日志：/data/local/tmp/xiaoguard_boot.log

LOG=/data/local/tmp/xiaoguard_boot.log
PKG=com.xiao.guard
SVC=com.xiao.guard/.GuardService
ACT=com.xiao.guard.action.START

log() { echo "$(date '+%m-%d %H:%M:%S') $*" >> "$LOG"; }

# 1) 等系统启动完成（最多 3 分钟）
i=0
while [ "$(getprop sys.boot_completed)" != "1" ] && [ $i -lt 90 ]; do
    sleep 2
    i=$((i + 1))
done
log "boot_completed=$(getprop sys.boot_completed) after ${i}x2s"

# 2) 等用户首次解锁（CE 存储可用），最多 5 分钟；超时后也尝试启动（服务本身是 directBootAware）
i=0
while [ "$(getprop sys.user.0.ce_available)" != "true" ] && [ $i -lt 150 ]; do
    sleep 2
    i=$((i + 1))
done
log "ce_available=$(getprop sys.user.0.ce_available) after ${i}x2s"

# 3) 拉起守护前台服务（最多重试 8 次）
i=0
while [ $i -lt 8 ]; do
    p=$(pidof "$PKG" 2>/dev/null)
    if [ -n "$p" ]; then
        log "guard already running pid=$p"
        exit 0
    fi
    am start-foreground-service -n "$SVC" -a "$ACT" >/dev/null 2>&1
    sleep 3
    p=$(pidof "$PKG" 2>/dev/null)
    if [ -n "$p" ]; then
        log "guard started by root boot script pid=$p"
        exit 0
    fi
    i=$((i + 1))
done
log "guard start failed after $i retries"
exit 0
