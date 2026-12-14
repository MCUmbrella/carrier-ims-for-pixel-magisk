/*
 * Ported from ryfineZ/carrier-ims-for-pixel (Apache-2.0), replacing the
 * Shizuku based instrumentation with direct uid 0 binder calls.
 */
package com.turboims.engine;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;

/**
 * Root implementation of the privileged operations of carrier-ims-for-pixel.
 *
 * The original app performs these binder calls through Shizuku. Running as uid 0
 * from a Magisk / KernelSU boot script, the same calls can be issued directly,
 * so this engine talks to the system services with reflection only (no compile
 * time dependency on any hidden API).
 */
public final class Engine {

	/* android.telephony.CarrierConfigManager */
	private static final String KEY_CARRIER_NAME_OVERRIDE_BOOL = "carrier_name_override_bool";
	private static final String KEY_CARRIER_NAME_STRING = "carrier_name_string";
	private static final String KEY_CARRIER_CONFIG_VERSION_STRING = "carrier_config_version_string";
	private static final String KEY_SIM_COUNTRY_ISO_OVERRIDE_STRING = "sim_country_iso_override_string";
	private static final String KEY_CARRIER_VOLTE_AVAILABLE_BOOL = "carrier_volte_available_bool";
	private static final String KEY_EDITABLE_ENHANCED_4G_LTE_BOOL = "editable_enhanced_4g_lte_bool";
	private static final String KEY_HIDE_ENHANCED_4G_LTE_BOOL = "hide_enhanced_4g_lte_bool";
	private static final String KEY_HIDE_LTE_PLUS_DATA_ICON_BOOL = "hide_lte_plus_data_icon_bool";
	private static final String KEY_SHOW_4G_FOR_LTE_DATA_ICON_BOOL = "show_4g_for_lte_data_icon_bool";
	private static final String KEY_CARRIER_VT_AVAILABLE_BOOL = "carrier_vt_available_bool";
	private static final String KEY_CARRIER_SUPPORTS_SS_OVER_UT_BOOL = "carrier_supports_ss_over_ut_bool";
	private static final String KEY_CARRIER_CROSS_SIM_IMS_AVAILABLE_BOOL = "carrier_cross_sim_ims_available_bool";
	private static final String KEY_ENABLE_CROSS_SIM_CALLING_ON_OPPORTUNISTIC_DATA_BOOL = "enable_cross_sim_calling_on_opportunistic_data_bool";
	private static final String KEY_CARRIER_WFC_IMS_AVAILABLE_BOOL = "carrier_wfc_ims_available_bool";
	private static final String KEY_CARRIER_WFC_SUPPORTS_WIFI_ONLY_BOOL = "carrier_wfc_supports_wifi_only_bool";
	private static final String KEY_EDITABLE_WFC_MODE_BOOL = "editable_wfc_mode_bool";
	private static final String KEY_EDITABLE_WFC_ROAMING_MODE_BOOL = "editable_wfc_roaming_mode_bool";
	private static final String KEY_SHOW_WIFI_CALLING_ICON_IN_STATUS_BAR_BOOL = "show_wifi_calling_icon_in_status_bar_bool";
	private static final String KEY_WFC_SPN_FORMAT_IDX_INT = "wfc_spn_format_idx_int";
	private static final String KEY_VONR_ENABLED_BOOL = "vonr_enabled_bool";
	private static final String KEY_VONR_SETTING_VISIBILITY_BOOL = "vonr_setting_visibility_bool";
	private static final String KEY_CARRIER_NR_AVAILABILITIES_INT_ARRAY = "carrier_nr_availabilities_int_array";
	private static final String KEY_5G_NR_SSRSRP_THRESHOLDS_INT_ARRAY = "5g_nr_ssrsrp_thresholds_int_array";
	private static final String KEY_NR_ADVANCED_THRESHOLD_BANDWIDTH_KHZ = "nr_advanced_threshold_bandwidth_khz_int";
	private static final String KEY_INCLUDE_LTE_FOR_NR_ADVANCED_THRESHOLD_BANDWIDTH = "include_lte_for_nr_advanced_threshold_bandwidth_bool";
	private static final String KEY_ADDITIONAL_NR_ADVANCED_BANDS = "additional_nr_advanced_bands_int_array";
	private static final String KEY_5G_ICON_CONFIGURATION = "5g_icon_configuration_string";
	private static final String KEY_NR_ADVANCED_CAPABLE_PCO_ID = "nr_advanced_capable_pco_id_int";

	private static final int CARRIER_NR_AVAILABILITY_NSA = 1;
	private static final int CARRIER_NR_AVAILABILITY_SA = 2;

	/* Values taken from ImsModifier.kt */
	private static final int NR_ADVANCED_THRESHOLD_KHZ_FOR_5GA = 110_000;
	private static final String NR_ICON_CONFIGURATION_5GA = "connected_mmwave:5G_Plus,connected:5G,connected_rrc_idle:5G,not_restricted_rrc_idle:5G,not_restricted_rrc_con:5G";
	private static final int[] NR_ADVANCED_BANDS_FOR_CHINA = {1, 3, 8, 28, 41, 78, 79};
	private static final int[] FIVE_G_THRESHOLDS = {-128, -118, -108, -98};

	private static final String SERVICE_CARRIER_CONFIG = "carrier_config";
	private static final String SERVICE_ISUB = "isub";
	private static final String SERVICE_PHONE = "phone";

	private static final String IFACE_CARRIER_CONFIG = "com.android.internal.telephony.ICarrierConfigLoader";
	private static final String IFACE_ISUB = "com.android.internal.telephony.ISub";
	private static final String IFACE_TELEPHONY = "com.android.internal.telephony.ITelephony";

	private static final String CACHE_DIR_DEFAULT = "/data/adb/carrier_ims";

	private Engine() {
	}

	public static void main(String[] args) {
		exemptHiddenApis();
		if (args.length == 0) {
			usage();
			System.exit(2);
			return;
		}
		String command = args[0];
		Map<String, String> opts = parseOptions(args, 1);
		boolean ok;
		try {
			switch (command) {
				case "apply":
					ok = apply(opts);
					break;
				case "reset":
					ok = reset(opts);
					break;
				case "reset-ims":
					ok = resetIms(opts);
					break;
				case "status":
					ok = status(opts);
					break;
				case "dump":
					ok = dump(opts);
					break;
				default:
					log("unknown command: " + command);
					usage();
					System.exit(2);
					return;
			}
		} catch (Throwable t) {
			log("FATAL: " + describe(t));
			t.printStackTrace(System.out);
			ok = false;
		}
		System.exit(ok ? 0 : 1);
	}

	private static void usage() {
		log("usage:");
		log("  apply     [--sub=all|ID[,ID]] [--volte=0|1] [--vowifi=0|1] [--vt=0|1] [--vonr=0|1]");
		log("            [--cross-sim=0|1] [--ut=0|1] [--5g=0|1] [--5g-threshold=0|1]");
		log("            [--5g-plus=0|1] [--show-4g=0|1] [--name=TEXT] [--iso=XX] [--tiktok=0|1]");
		log("            [--mcc=460] [--mnc=01] [--persist=0|1] [--cache=/data/adb/carrier_ims]");
		log("  reset     [--sub=all|ID[,ID]] [--persist=0|1]");
		log("  reset-ims [--sub=all|ID[,ID]]");
		log("  status");
		log("  dump      [--sub=ID]");
	}

	// ========================================
	//     Commands
	// ========================================

	/**
	 * app_process 进程不是系统应用，需要先解除 hidden API 限制，才能反射调用
	 * com.android.internal.* 下的系统服务接口。
	 */
	private static void exemptHiddenApis() {
		try {
			Class<?> vmRuntime = Class.forName("dalvik.system.VMRuntime");
			Object runtime = vmRuntime.getMethod("getRuntime").invoke(null);
			vmRuntime.getMethod("setHiddenApiExemptions", String[].class)
					.invoke(runtime, (Object) new String[]{"L"});
		} catch (Throwable t) {
			log("WARN: cannot install hidden API exemptions: " + describe(t));
		}
	}

	private static boolean apply(Map<String, String> o) throws Exception {
		int[] subIds = targetSubIds(o.get("sub"));
		if (subIds.length == 0) {
			log("no active subscription, skip apply");
			return false;
		}
		boolean persistent = bool(o.get("persist"), true);
		String explicitIso = o.get("iso");
		String carrierName = o.get("name");
		String mcc = normalizeMcc(o.get("mcc"));
		boolean wantMccOverride = mcc != null;
		String mncHint = normalizeMnc(o.get("mnc"));
		boolean tiktok = bool(o.get("tiktok"), false);
		String cacheDir = o.containsKey("cache") ? o.get("cache") : CACHE_DIR_DEFAULT;

		Object loader = serviceInterface(IFACE_CARRIER_CONFIG, SERVICE_CARRIER_CONFIG);
		if (loader == null) {
			log("ERROR: carrier_config service unavailable");
			return false;
		}

		boolean allOk = true;
		for (int subId : subIds) {
			// TikTok 修复开启时，随机数字 ISO 优先于手动配置的 ISO（与原 App 行为一致）
			String iso = null;
			if (tiktok) {
				iso = resolveTikTokIso(subId, cacheDir);
			} else {
				clearTikTokIsoCache(subId, cacheDir);
			}
			if (iso == null || iso.isEmpty()) {
				iso = explicitIso;
			}
			Object bundle = buildConfigBundle(o, iso, carrierName);
			boolean applied;
			try {
				overrideConfig(loader, subId, bundle, persistent);
				log("subId=" + subId + ": carrier config applied (persistent=" + persistent + ")");
				applied = true;
			} catch (Throwable t) {
				if (persistent) {
					log("subId=" + subId + ": persistent override failed (" + describe(t)
							+ "), retrying without persistence");
					try {
						overrideConfig(loader, subId, bundle, false);
						log("subId=" + subId + ": carrier config applied (non-persistent)");
						applied = true;
					} catch (Throwable inner) {
						log("subId=" + subId + ": overrideConfig failed: " + describe(inner));
						applied = false;
					}
				} else {
					log("subId=" + subId + ": overrideConfig failed: " + describe(t));
					applied = false;
				}
			}
			if (!applied) {
				allOk = false;
			}

			if (wantMccOverride) {
				try {
					String mnc = mncHint != null ? mncHint : resolveSimMnc(subId);
					if (mnc == null) {
						throw new IllegalStateException("cannot resolve MNC for subId=" + subId);
					}
					setCarrierTestOverride(subId, mcc + mnc);
					log("subId=" + subId + ": carrier test override " + mcc + mnc);
				} catch (Throwable t) {
					log("subId=" + subId + ": carrier test override failed: " + describe(t));
					allOk = false;
				}
			}
		}
		return allOk;
	}

	private static boolean reset(Map<String, String> o) throws Exception {
		int[] subIds = targetSubIds(o.get("sub"));
		if (subIds.length == 0) {
			log("no active subscription, skip reset");
			return false;
		}
		Object loader = serviceInterface(IFACE_CARRIER_CONFIG, SERVICE_CARRIER_CONFIG);
		if (loader == null) {
			log("ERROR: carrier_config service unavailable");
			return false;
		}
		boolean allOk = true;
		for (int subId : subIds) {
			try {
				overrideConfig(loader, subId, null, true);
				overrideConfig(loader, subId, null, false);
				log("subId=" + subId + ": carrier config overrides cleared");
			} catch (Throwable t) {
				log("subId=" + subId + ": clear override failed: " + describe(t));
				allOk = false;
			}
			try {
				clearCarrierTestOverride(subId);
				log("subId=" + subId + ": carrier test override cleared");
			} catch (Throwable t) {
				log("subId=" + subId + ": clear carrier test override failed: " + describe(t));
			}
		}
		return allOk;
	}

	private static boolean resetIms(Map<String, String> o) throws Exception {
		int[] subIds = targetSubIds(o.get("sub"));
		if (subIds.length == 0) {
			log("no active subscription, skip IMS reset");
			return false;
		}
		Object isub = serviceInterface(IFACE_ISUB, SERVICE_ISUB);
		Object phone = serviceInterface(IFACE_TELEPHONY, SERVICE_PHONE);
		if (isub == null || phone == null) {
			log("ERROR: telephony services unavailable");
			return false;
		}
		boolean allOk = true;
		for (int subId : subIds) {
			try {
				Object slotResult = invoke(isub, "getSlotIndex", subId);
				int slotIndex = slotResult instanceof Integer ? (Integer) slotResult : subId;
				invoke(phone, "resetIms", slotIndex);
				log("subId=" + subId + ": IMS reset requested (slot=" + slotIndex + ")");
			} catch (Throwable t) {
				log("subId=" + subId + ": resetIms failed: " + describe(t));
				allOk = false;
			}
		}
		return allOk;
	}

	private static boolean status(Map<String, String> o) throws Exception {
		int[] subIds;
		try {
			subIds = activeSubIds();
		} catch (Throwable t) {
			log("no active subscription: " + describe(t));
			return false;
		}
		Object isub = serviceInterface(IFACE_ISUB, SERVICE_ISUB);
		Object phone = serviceInterface(IFACE_TELEPHONY, SERVICE_PHONE);
		if (subIds.length == 0) {
			log("no active subscription");
			return false;
		}
		for (int subId : subIds) {
			StringBuilder line = new StringBuilder("subId=" + subId);
			try {
				Object slot = invoke(isub, "getSlotIndex", subId);
				line.append(" slot=").append(slot);
			} catch (Throwable ignored) {
			}
			try {
				Object registered = invoke(phone, "isImsRegistered", subId);
				line.append(" imsRegistered=").append(registered);
			} catch (Throwable t) {
				line.append(" imsRegistered=<").append(describe(t)).append('>');
			}
			try {
				Object mcc = simInfoInt(subId, "getMcc");
				Object mnc = simInfoInt(subId, "getMnc");
				line.append(" mcc=").append(mcc).append(" mnc=").append(mnc);
			} catch (Throwable ignored) {
			}
			log(line.toString());
		}
		return true;
	}

	private static boolean dump(Map<String, String> o) throws Exception {
		Object loader = serviceInterface(IFACE_CARRIER_CONFIG, SERVICE_CARRIER_CONFIG);
		if (loader == null) {
			log("ERROR: carrier_config service unavailable");
			return false;
		}
		int[] subIds = targetSubIds(o.get("sub"));
		for (int subId : subIds) {
			Object config = getConfigForSubId(loader, subId);
			log("---- carrier config for subId=" + subId + " ----");
			if (config == null) {
				log("(null)");
				continue;
			}
			Object keySetObject = invoke(config, "keySet");
			if (!(keySetObject instanceof Set)) {
				log("(unable to enumerate keys)");
				continue;
			}
			@SuppressWarnings("unchecked")
			Set<String> keys = (Set<String>) keySetObject;
			TreeMap<String, Object> sorted = new TreeMap<>();
			for (String key : keys) {
				try {
					sorted.put(key, invoke(config, "get", key));
				} catch (Throwable ignored) {
				}
			}
			for (Map.Entry<String, Object> entry : sorted.entrySet()) {
				System.out.println(entry.getKey() + "=" + stringify(entry.getValue()));
			}
		}
		return true;
	}

	// ========================================
	//     Carrier config
	// ========================================

	private static Object buildConfigBundle(Map<String, String> o, String iso, String carrierName)
			throws Exception {
		Object pb = newPersistableBundle();

		if (carrierName != null && !carrierName.trim().isEmpty()) {
			pbPutBoolean(pb, KEY_CARRIER_NAME_OVERRIDE_BOOL, true);
			pbPutString(pb, KEY_CARRIER_NAME_STRING, carrierName);
			pbPutString(pb, KEY_CARRIER_CONFIG_VERSION_STRING, ":3");
		}

		if (iso != null && !iso.trim().isEmpty()) {
			pbPutString(pb, KEY_SIM_COUNTRY_ISO_OVERRIDE_STRING, iso.trim());
		}

		if (bool(o.get("volte"), true)) {
			pbPutBoolean(pb, KEY_CARRIER_VOLTE_AVAILABLE_BOOL, true);
			pbPutBoolean(pb, KEY_EDITABLE_ENHANCED_4G_LTE_BOOL, true);
			pbPutBoolean(pb, KEY_HIDE_ENHANCED_4G_LTE_BOOL, false);
			pbPutBoolean(pb, KEY_HIDE_LTE_PLUS_DATA_ICON_BOOL, false);
		}

		if (bool(o.get("show-4g"), false)) {
			pbPutBoolean(pb, KEY_SHOW_4G_FOR_LTE_DATA_ICON_BOOL, true);
		}

		if (bool(o.get("vt"), true)) {
			pbPutBoolean(pb, KEY_CARRIER_VT_AVAILABLE_BOOL, true);
		}

		if (bool(o.get("ut"), true)) {
			pbPutBoolean(pb, KEY_CARRIER_SUPPORTS_SS_OVER_UT_BOOL, true);
		}

		if (bool(o.get("cross-sim"), true)) {
			pbPutBoolean(pb, KEY_CARRIER_CROSS_SIM_IMS_AVAILABLE_BOOL, true);
			pbPutBoolean(pb, KEY_ENABLE_CROSS_SIM_CALLING_ON_OPPORTUNISTIC_DATA_BOOL, true);
		}

		if (bool(o.get("vowifi"), true)) {
			pbPutBoolean(pb, KEY_CARRIER_WFC_IMS_AVAILABLE_BOOL, true);
			pbPutBoolean(pb, KEY_CARRIER_WFC_SUPPORTS_WIFI_ONLY_BOOL, true);
			pbPutBoolean(pb, KEY_EDITABLE_WFC_MODE_BOOL, true);
			pbPutBoolean(pb, KEY_EDITABLE_WFC_ROAMING_MODE_BOOL, true);
			pbPutBoolean(pb, KEY_SHOW_WIFI_CALLING_ICON_IN_STATUS_BAR_BOOL, true);
			pbPutInt(pb, KEY_WFC_SPN_FORMAT_IDX_INT, 6);
		}

		if (bool(o.get("vonr"), true)) {
			pbPutBoolean(pb, KEY_VONR_ENABLED_BOOL, true);
			pbPutBoolean(pb, KEY_VONR_SETTING_VISIBILITY_BOOL, true);
		}

		if (bool(o.get("5g"), true)) {
			pbPutIntArray(pb, KEY_CARRIER_NR_AVAILABILITIES_INT_ARRAY,
					new int[]{CARRIER_NR_AVAILABILITY_NSA, CARRIER_NR_AVAILABILITY_SA});
			if (bool(o.get("5g-plus"), true)) {
				pbPutInt(pb, KEY_NR_ADVANCED_THRESHOLD_BANDWIDTH_KHZ, NR_ADVANCED_THRESHOLD_KHZ_FOR_5GA);
				pbPutBoolean(pb, KEY_INCLUDE_LTE_FOR_NR_ADVANCED_THRESHOLD_BANDWIDTH, false);
				pbPutIntArray(pb, KEY_ADDITIONAL_NR_ADVANCED_BANDS, NR_ADVANCED_BANDS_FOR_CHINA);
				pbPutString(pb, KEY_5G_ICON_CONFIGURATION, NR_ICON_CONFIGURATION_5GA);
				pbPutInt(pb, KEY_NR_ADVANCED_CAPABLE_PCO_ID, 0);
			}
			if (bool(o.get("5g-threshold"), true)) {
				pbPutIntArray(pb, KEY_5G_NR_SSRSRP_THRESHOLDS_INT_ARRAY, FIVE_G_THRESHOLDS);
			}
		}
		return pb;
	}

	private static void overrideConfig(Object loader, int subId, Object bundle, boolean persistent)
			throws Exception {
		Method method = null;
		for (Method m : loader.getClass().getMethods()) {
			if (!m.getName().equals("overrideConfig")) {
				continue;
			}
			Class<?>[] types = m.getParameterTypes();
			if (types.length == 3
					&& types[0] == int.class
					&& types[2] == boolean.class) {
				method = m;
				break;
			}
			if (types.length == 2 && types[0] == int.class) {
				method = m;
			}
		}
		if (method == null) {
			throw new NoSuchMethodException("overrideConfig");
		}
		if (method.getParameterCount() == 3) {
			invokeRaw(method, loader, subId, bundle, persistent);
		} else {
			invokeRaw(method, loader, subId, bundle);
		}
	}

	private static Object getConfigForSubId(Object loader, int subId) throws Exception {
		Method one = findMethod(loader.getClass(), "getConfigForSubId", 1);
		if (one != null) {
			return invokeRaw(one, loader, subId);
		}
		Method two = findMethod(loader.getClass(), "getConfigForSubId", 2);
		if (two != null) {
			return invokeRaw(two, loader, subId, null);
		}
		throw new NoSuchMethodException("getConfigForSubId");
	}

	// ========================================
	//     Subscription / SIM information
	// ========================================

	private static int[] targetSubIds(String spec) throws Exception {
		if (spec == null || spec.trim().isEmpty() || "all".equalsIgnoreCase(spec.trim())) {
			return activeSubIds();
		}
		List<Integer> ids = new ArrayList<>();
		for (String part : spec.split(",")) {
			String trimmed = part.trim();
			if (!trimmed.isEmpty()) {
				ids.add(Integer.parseInt(trimmed));
			}
		}
		int[] result = new int[ids.size()];
		for (int i = 0; i < result.length; i++) {
			result[i] = ids.get(i);
		}
		return result;
	}

	private static int[] activeSubIds() throws Exception {
		Object isub = serviceInterface(IFACE_ISUB, SERVICE_ISUB);
		if (isub == null) {
			throw new IllegalStateException("isub service unavailable");
		}
		Method method = findMethod(isub.getClass(), "getActiveSubIdList", 1);
		if (method != null) {
			Object result = invokeRaw(method, isub, false);
			if (result instanceof int[]) {
				return (int[]) result;
			}
		}
		method = findMethod(isub.getClass(), "getActiveSubscriptionIdList", 0);
		if (method != null) {
			Object result = invokeRaw(method, isub);
			if (result instanceof int[]) {
				return (int[]) result;
			}
		}
		throw new IllegalStateException("cannot enumerate active subscriptions");
	}

	private static Object getSubscriptionInfoList() throws Exception {
		Object isub = serviceInterface(IFACE_ISUB, SERVICE_ISUB);
		if (isub == null) {
			return null;
		}
		Method method = findMethod(isub.getClass(), "getActiveSubscriptionInfoList", 3);
		if (method != null) {
			return invokeRaw(method, isub, null, null, true);
		}
		method = findMethod(isub.getClass(), "getActiveSubscriptionInfoList", 1);
		if (method != null) {
			return invokeRaw(method, isub, (Object) null);
		}
		return null;
	}

	private static Object findSubscriptionInfo(int subId) throws Exception {
		Object listObject = getSubscriptionInfoList();
		if (!(listObject instanceof List)) {
			return null;
		}
		for (Object info : (List<?>) listObject) {
			Object id = invoke(info, "getSubscriptionId");
			if (id instanceof Integer && (Integer) id == subId) {
				return info;
			}
		}
		return null;
	}

	private static String simMcc(int subId) {
		String value = simInfoString(subId, "getMccString");
		if (value != null && value.matches("\\d{3}")) {
			return value;
		}
		Object intValue = simInfoInt(subId, "getMcc");
		if (intValue instanceof Integer) {
			int mcc = (Integer) intValue;
			if (mcc >= 0 && mcc <= 999) {
				return String.format(Locale.US, "%03d", mcc);
			}
		}
		return null;
	}

	private static String resolveSimMnc(int subId) {
		String value = simInfoString(subId, "getMncString");
		if (value != null && value.matches("\\d{2,3}")) {
			return value;
		}
		Object intValue = simInfoInt(subId, "getMnc");
		if (intValue instanceof Integer) {
			int mnc = (Integer) intValue;
			if (mnc >= 0 && mnc <= 999) {
				return String.format(Locale.US, "%02d", mnc);
			}
		}
		return null;
	}

	private static String simInfoString(int subId, String methodName) {
		try {
			Object info = findSubscriptionInfo(subId);
			if (info == null) {
				return null;
			}
			Object value = invoke(info, methodName);
			return value instanceof String ? ((String) value).trim() : null;
		} catch (Throwable t) {
			return null;
		}
	}

	private static Object simInfoInt(int subId, String methodName) {
		try {
			Object info = findSubscriptionInfo(subId);
			if (info == null) {
				return null;
			}
			return invoke(info, methodName);
		} catch (Throwable t) {
			return null;
		}
	}

	// ========================================
	//     Carrier test override (MCC/MNC)
	// ========================================

	private static void setCarrierTestOverride(int subId, String mccmnc) throws Exception {
		Object phone = serviceInterface(IFACE_TELEPHONY, SERVICE_PHONE);
		if (phone == null) {
			throw new IllegalStateException("phone service unavailable");
		}
		Method method = null;
		for (Method m : phone.getClass().getMethods()) {
			if (m.getName().equals("setCarrierTestOverride") && m.getParameterTypes()[0] == int.class) {
				method = m;
				break;
			}
		}
		if (method == null) {
			throw new NoSuchMethodException("setCarrierTestOverride");
		}
		Class<?>[] types = method.getParameterTypes();
		Object[] args = new Object[types.length];
		args[0] = subId;
		args[1] = mccmnc;
		for (int i = 2; i < args.length; i++) {
			// carrierPrivilegeRules / apn stay null; the rest are empty test values.
			args[i] = i >= 8 ? null : "";
		}
		invokeRaw(method, phone, args);
	}

	private static void clearCarrierTestOverride(int subId) throws Exception {
		Object phone = serviceInterface(IFACE_TELEPHONY, SERVICE_PHONE);
		if (phone == null) {
			throw new IllegalStateException("phone service unavailable");
		}
		Method clear = findMethod(phone.getClass(), "clearCarrierTestOverride", 1);
		if (clear != null) {
			invokeRaw(clear, phone, subId);
			return;
		}
		// Old builds have no clear API: re-apply the current MCC/MNC instead.
		String mcc = simMcc(subId);
		String mnc = resolveSimMnc(subId);
		if (mcc == null || mnc == null) {
			throw new IllegalStateException("no clear API and unable to read current MCC/MNC");
		}
		setCarrierTestOverride(subId, mcc + mnc);
	}

	// ========================================
	//     TikTok ISO workaround
	// ========================================

	private static String resolveTikTokIso(int subId, String cacheDir) {
		// Only domestic (MCC 460) SIMs get the random numeric ISO, like the app.
		if (!"460".equals(simMcc(subId))) {
			clearTikTokIsoCache(subId, cacheDir);
			return null;
		}
		File cache = new File(cacheDir, "tiktok_iso_" + subId);
		String existing = readFile(cache);
		if (existing != null) {
			String digits = existing.replaceAll("[^0-9]", "");
			if (digits.length() == 3) {
				return digits;
			}
		}
		String generated = String.format(Locale.US, "%03d", new Random().nextInt(999) + 1);
		writeFile(cache, generated);
		return generated;
	}

	private static void clearTikTokIsoCache(int subId, String cacheDir) {
		File cache = new File(cacheDir, "tiktok_iso_" + subId);
		if (cache.exists() && !cache.delete()) {
			log("WARN: cannot delete " + cache);
		}
	}

	private static String readFile(File file) {
		if (!file.isFile()) {
			return null;
		}
		try (FileInputStream in = new FileInputStream(file)) {
			byte[] buffer = new byte[(int) Math.min(file.length(), 32)];
			int read = in.read(buffer);
			return read > 0 ? new String(buffer, 0, read, StandardCharsets.UTF_8).trim() : null;
		} catch (IOException t) {
			return null;
		}
	}

	private static void writeFile(File file, String value) {
		File parent = file.getParentFile();
		if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
			log("WARN: cannot create " + parent);
			return;
		}
		try (FileOutputStream out = new FileOutputStream(file)) {
			out.write(value.getBytes(StandardCharsets.UTF_8));
			out.flush();
		} catch (IOException t) {
			log("WARN: cannot write " + file + ": " + t);
		}
	}

	// ========================================
	//     PersistableBundle helpers
	// ========================================

	private static Class<?> persistableBundleClass() throws ClassNotFoundException {
		return Class.forName("android.os.PersistableBundle");
	}

	private static Object newPersistableBundle() throws Exception {
		return persistableBundleClass().getConstructor().newInstance();
	}

	private static void pbPutBoolean(Object pb, String key, boolean value) throws Exception {
		persistableBundleClass().getMethod("putBoolean", String.class, boolean.class)
				.invoke(pb, key, value);
	}

	private static void pbPutInt(Object pb, String key, int value) throws Exception {
		persistableBundleClass().getMethod("putInt", String.class, int.class).invoke(pb, key, value);
	}

	private static void pbPutString(Object pb, String key, String value) throws Exception {
		persistableBundleClass().getMethod("putString", String.class, String.class)
				.invoke(pb, key, value);
	}

	private static void pbPutIntArray(Object pb, String key, int[] value) throws Exception {
		persistableBundleClass().getMethod("putIntArray", String.class, int[].class)
				.invoke(pb, key, value);
	}

	// ========================================
	//     Binder / reflection helpers
	// ========================================

	private static Object serviceInterface(String iface, String serviceName) throws Exception {
		Object binder = getService(serviceName);
		if (binder == null) {
			return null;
		}
		Class<?> stub = Class.forName(iface + "$Stub");
		Method asInterface = stub.getMethod("asInterface", Class.forName("android.os.IBinder"));
		return asInterface.invoke(null, binder);
	}

	private static Object getService(String name) throws Exception {
		Class<?> serviceManager = Class.forName("android.os.ServiceManager");
		Method getService = serviceManager.getMethod("getService", String.class);
		return getService.invoke(null, name);
	}

	private static Method findMethod(Class<?> clazz, String name, int parameterCount) {
		for (Method method : clazz.getMethods()) {
			if (method.getName().equals(name) && method.getParameterCount() == parameterCount) {
				return method;
			}
		}
		return null;
	}

	private static Object invoke(Object target, String name, Object... args) throws Exception {
		Method method = null;
		for (Method candidate : target.getClass().getMethods()) {
			if (candidate.getName().equals(name)
					&& candidate.getParameterCount() == args.length) {
				method = candidate;
				break;
			}
		}
		if (method == null) {
			throw new NoSuchMethodException(name + "/" + args.length);
		}
		return invokeRaw(method, target, args);
	}

	private static Object invokeRaw(Method method, Object target, Object... args) throws Exception {
		try {
			method.setAccessible(true);
			return method.invoke(target, args);
		} catch (InvocationTargetException e) {
			Throwable cause = e.getTargetException();
			if (cause instanceof Exception) {
				throw (Exception) cause;
			}
			if (cause instanceof Error) {
				throw (Error) cause;
			}
			throw e;
		}
	}

	// ========================================
	//     Misc helpers
	// ========================================

	private static Map<String, String> parseOptions(String[] args, int start) {
		Map<String, String> options = new HashMap<>();
		for (int i = start; i < args.length; i++) {
			String arg = args[i];
			if (!arg.startsWith("--")) {
				continue;
			}
			int eq = arg.indexOf('=');
			if (eq < 0) {
				options.put(arg.substring(2), "");
			} else {
				options.put(arg.substring(2, eq), arg.substring(eq + 1));
			}
		}
		return options;
	}

	private static boolean bool(String raw, boolean defaultValue) {
		if (raw == null || raw.isEmpty()) {
			return defaultValue;
		}
		return "1".equals(raw) || "true".equalsIgnoreCase(raw) || "yes".equalsIgnoreCase(raw);
	}

	private static String normalizeMcc(String raw) {
		if (raw == null || raw.trim().isEmpty()) {
			return null;
		}
		String first = raw.trim();
		int dash = first.indexOf('-');
		if (dash >= 0) {
			first = first.substring(0, dash);
		}
		StringBuilder digits = new StringBuilder();
		for (char c : first.toCharArray()) {
			if (Character.isDigit(c) && digits.length() < 3) {
				digits.append(c);
			}
		}
		return digits.length() == 3 ? digits.toString() : null;
	}

	private static String normalizeMnc(String raw) {
		if (raw == null || raw.trim().isEmpty()) {
			return null;
		}
		StringBuilder digits = new StringBuilder();
		for (char c : raw.trim().toCharArray()) {
			if (Character.isDigit(c) && digits.length() < 3) {
				digits.append(c);
			}
		}
		int length = digits.length();
		return (length == 2 || length == 3) ? digits.toString() : null;
	}

	private static String stringify(Object value) {
		if (value == null) {
			return "null";
		}
		if (value instanceof int[]) {
			return Arrays.toString((int[]) value);
		}
		if (value instanceof long[]) {
			return Arrays.toString((long[]) value);
		}
		if (value instanceof boolean[]) {
			return Arrays.toString((boolean[]) value);
		}
		if (value instanceof double[]) {
			return Arrays.toString((double[]) value);
		}
		if (value instanceof Object[]) {
			return Arrays.toString((Object[]) value);
		}
		return String.valueOf(value);
	}

	private static String describe(Throwable t) {
		String message = t.getMessage();
		return t.getClass().getSimpleName() + (message == null ? "" : ": " + message);
	}

	private static void log(String message) {
		String time = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
		System.out.println("[" + time + "] " + message);
		System.out.flush();
	}
}
