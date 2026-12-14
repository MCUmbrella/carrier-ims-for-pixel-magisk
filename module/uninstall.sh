#!/system/bin/sh
# 卸载时清理：撤销 CarrierConfig 覆盖、CarrierTestOverride、网络验证地址与缓存
MODDIR=${0%/*}
CACHE_DIR=/data/adb/carrier_ims

if [ -x "$MODDIR/bin/carrierims" ]; then
  "$MODDIR/bin/carrierims" reset --sub=all
  "$MODDIR/bin/carrierims" reset-ims --sub=all
fi

settings delete global captive_portal_http_url >/dev/null 2>&1
settings delete global captive_portal_https_url >/dev/null 2>&1

rm -rf "$CACHE_DIR"
