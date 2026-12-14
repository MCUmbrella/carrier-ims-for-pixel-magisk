#!/system/bin/sh
MODDIR=${0%/*}
CACHE_DIR=/data/adb/carrier_ims
mkdir -p "$CACHE_DIR"
LOG="$CACHE_DIR/module.log"

[ -f "$LOG" ] && [ "$(wc -c < "$LOG" 2>/dev/null || echo 0)" -gt 262144 ] && mv -f "$LOG" "$LOG.old"

exec >>"$LOG" 2>&1
echo "===== $(date '+%Y-%m-%d %H:%M:%S') service start ====="

# 等待系统启动完成
i=0
while [ "$(getprop sys.boot_completed)" != "1" ] && [ $i -lt 300 ]; do
  sleep 2
  i=$((i+1))
done
sleep 8

CONF="$CACHE_DIR/config.conf"
[ -f "$CONF" ] || CONF="$MODDIR/config.conf"
. "$CONF"

if [ "${APPLY_ON_BOOT:-1}" != "1" ]; then
  echo "APPLY_ON_BOOT=0, skip"
  exit 0
fi

n=0
while [ $n -lt 6 ]; do
  n=$((n+1))
  echo "apply attempt $n"
  if sh "$MODDIR/bin/apply_config.sh"; then
    echo "apply OK"
    break
  fi
  echo "apply failed, retry in 20s"
  sleep 20
done

if [ "${RESET_IMS_ON_BOOT:-0}" = "1" ]; then
  echo "reset IMS"
  "$MODDIR/bin/carrierims" reset-ims --sub=all
fi
