> **Disclaimer: This is a vibe coding project.**  
> Code was written quickly with AI assistance for personal use. It works, but don’t expect production-level polish, extensive testing, or long-term maintenance.

本项目将 [ryfineZ/carrier-ims-for-pixel](https://github.com/ryfineZ/carrier-ims-for-pixel) 的核心功能汇总并迁移为 Magisk/KernelSU 适用的独立模块。

## 实现方式

原项目的核心是 Shizuku + `Instrumentation` 代理调用特权 API。模块改为**直接以 uid 0 运行 `app_process`**，通过 binder 反射调用同样的系统服务，因此不再需要 Shizuku：

| 原项目代码 | 模块中的实现 |
|---|---|
| `ImsModifier.buildBundle()` 的全部 CarrierConfig 键（VoLTE/VoWiFi/VT/VoNR/Cross-SIM/UT/5G NR/5G 阈值/5G+ 图标/4G 图标/名称/ISO） | [Engine.java](./engine/Engine.java) `buildConfigBundle()` |
| `ITelephony.setCarrierTestOverride`（MCC/MNC） | `setCarrierTestOverride()` |
| `ImsResetter`（`resetIms(slot)`，即“手动注册”） | `resetIms()` |
| `ImsModifier` 的 persistent 优先 + 失败降级 | `overrideConfig()` 持久化失败自动回退非持久化 |
| `CaptivePortalFixer`（国内验证地址） | `apply_config.sh` 里的 `settings put global ...` |
| TikTok 随机 3 位数字 ISO（仅 MCC 460） | `resolveTikTokIso()`，按 subId 缓存，重启保持一致 |
| `SimReader` / `ConfigReader` | `status` / `dump` 诊断命令 |

`service.sh` 开机等待 SIM 就绪后应用（失败重试 6 次）；`action.sh` 支持“操作”按钮立即应用；`uninstall.sh` 卸载时清除覆盖。

## 使用

- 刷入 zip，重启后自动生效
- 手动生效：在 Magisk/KernelSU 中点击模块“操作”，或执行 `/data/adb/modules/carrier_ims_for_pixel/bin/apply_config.sh`
- 配置：`/data/adb/carrier_ims/config.conf`
- 日志：`/data/adb/carrier_ims/module.log`
- 调试：执行 `/data/adb/modules/carrier_ims_for_pixel/bin/carrierims [status / dump]`

## 说明

- 适用 Android 13+（部分 5G+/VoNR 键在 Android 14+ 才生效），Pixel 系列机型效果最佳。
- 默认 `PERSISTENT=1`；若系统拒绝持久化会自动改为非持久化，并由开机脚本每次重新应用。
- 已用模拟框架测试 apply/reset/IMS 重置/状态/配置读取/TikTok 缓存及持久化回退逻辑，并成功编译 dex；Pixel 8 Pro 刷入后可用，其他机型需自行确认。
