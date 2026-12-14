#!/system/bin/sh
MODDIR=${0%/*}
CACHE_DIR=/data/adb/carrier_ims
CONF="$CACHE_DIR/config.conf"
[ -f "$CONF" ] || CONF="$MODDIR/config.conf"

echo "Carrier IMS for Pixel (Root)"
echo "config: $CONF"
echo "----------------------------------------"
if sh "$MODDIR/bin/apply_config.sh"; then
  echo "----------------------------------------"
  echo "应用配置: 成功"
else
  echo "----------------------------------------"
  echo "应用配置: 失败（详情见 $CACHE_DIR/module.log）"
fi
echo ""
echo "当前 IMS 状态："
"$MODDIR/bin/carrierims" status
