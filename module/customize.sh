#!/system/bin/sh
# Magisk / KernelSU 安装钩子（由模块安装器执行）
if ! command -v ui_print >/dev/null 2>&1; then
  ui_print() { echo "$1"; }
fi

chmod 0755 "$MODPATH/bin/carrierims" 2>/dev/null
chmod 0755 "$MODPATH/bin/apply_config.sh" 2>/dev/null
chmod 0755 "$MODPATH/service.sh" 2>/dev/null
chmod 0755 "$MODPATH/action.sh" 2>/dev/null
chmod 0755 "$MODPATH/uninstall.sh" 2>/dev/null
chmod 0644 "$MODPATH/bin/engine.dex" 2>/dev/null

mkdir -p /data/adb/carrier_ims
if [ ! -f /data/adb/carrier_ims/config.conf ]; then
  cp -f "$MODPATH/config.conf" /data/adb/carrier_ims/config.conf
fi

ui_print "- 配置文件: /data/adb/carrier_ims/config.conf"
ui_print "- 重启后自动应用，或在管理器中点模块“操作”按钮立即应用"
