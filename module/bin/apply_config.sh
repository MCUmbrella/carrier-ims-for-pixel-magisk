#!/system/bin/sh
# 由 service.sh / action.sh 调用：读取配置并执行 apply
MODDIR=${0%/*}/..
CACHE_DIR=/data/adb/carrier_ims
CONF="$CACHE_DIR/config.conf"
[ -f "$CONF" ] || CONF="$MODDIR/config.conf"
. "$CONF"

SUBS=${SUBS:-all}
PERSISTENT=${PERSISTENT:-1}

mkdir -p "$CACHE_DIR"

set -- apply "--sub=$SUBS" "--persist=$PERSISTENT" "--cache=$CACHE_DIR"

if [ "${VOLTE:-1}" = "1" ]; then set -- "$@" --volte=1; else set -- "$@" --volte=0; fi
if [ "${VOWIFI:-1}" = "1" ]; then set -- "$@" --vowifi=1; else set -- "$@" --vowifi=0; fi
if [ "${VT:-1}" = "1" ]; then set -- "$@" --vt=1; else set -- "$@" --vt=0; fi
if [ "${VONR:-1}" = "1" ]; then set -- "$@" --vonr=1; else set -- "$@" --vonr=0; fi
if [ "${CROSS_SIM:-1}" = "1" ]; then set -- "$@" --cross-sim=1; else set -- "$@" --cross-sim=0; fi
if [ "${UT:-1}" = "1" ]; then set -- "$@" --ut=1; else set -- "$@" --ut=0; fi
if [ "${FIVE_G_NR:-1}" = "1" ]; then set -- "$@" --5g=1; else set -- "$@" --5g=0; fi
if [ "${FIVE_G_THRESHOLD:-1}" = "1" ]; then set -- "$@" --5g-threshold=1; else set -- "$@" --5g-threshold=0; fi
if [ "${FIVE_G_PLUS_ICON:-1}" = "1" ]; then set -- "$@" --5g-plus=1; else set -- "$@" --5g-plus=0; fi
if [ "${SHOW_4G_FOR_LTE:-0}" = "1" ]; then set -- "$@" --show-4g=1; else set -- "$@" --show-4g=0; fi
if [ "${TIKTOK_FIX:-0}" = "1" ]; then set -- "$@" --tiktok=1; else set -- "$@" --tiktok=0; fi

[ -n "${CARRIER_NAME:-}" ] && set -- "$@" "--name=$CARRIER_NAME"
[ -n "${COUNTRY_ISO:-}" ] && set -- "$@" "--iso=$COUNTRY_ISO"
[ -n "${MCC_OVERRIDE:-}" ] && set -- "$@" "--mcc=$MCC_OVERRIDE"
[ -n "${MNC_HINT:-}" ] && set -- "$@" "--mnc=$MNC_HINT"

"$MODDIR/bin/carrierims" "$@"
rc=$?

if [ "${CAPTIVE_PORTAL_FIX:-0}" = "1" ]; then
  settings put global captive_portal_http_url "http://connectivitycheck.gstatic.cn/generate_204"
  settings put global captive_portal_https_url "https://www.google.cn/generate_204"
  echo "captive portal: CN urls applied"
fi

exit $rc
