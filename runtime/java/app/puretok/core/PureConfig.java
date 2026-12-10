package app.puretok.core;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Fast, cached configuration for PureTok.
 * Hot-path checks read volatile fields so guards add near-zero CPU & allocation overhead.
 */
public final class PureConfig {

    public static final String PREFS_NAME = "puretok_prefs";

    public static final String KEY_TELEMETRY = "block_telemetry";
    public static final String KEY_SENSORS = "block_sensors";
    public static final String KEY_SENSORS_CAMERA = "allow_sensors_camera";
    public static final String KEY_POWER_SAVER = "power_saver";
    public static final String KEY_FORCE_H264 = "force_h264";
    public static final String KEY_REDUCE_ANIMATIONS = "reduce_animations";
    public static final String KEY_REGION_ON = "region_spoof";
    public static final String KEY_REGION_ISO = "region_iso";
    public static final String KEY_REGION_MCCMNC = "region_mccmnc";
    public static final String KEY_REGION_CARRIER = "region_carrier";
    public static final String KEY_UNLOCK_FEATURES = "unlock_features";
    public static final String KEY_REMOVE_ADS = "remove_ads";
    public static final String KEY_HIDE_LIVE = "hide_live";
    public static final String KEY_HIDE_SHOP = "hide_shop";
    public static final String KEY_STOP_WORDS = "stop_words";
    public static final String KEY_NO_WATERMARK = "no_watermark";
    public static final String KEY_POLL_PEEK = "poll_peek";
    public static final String KEY_CLEAN_LINKS = "clean_links";
    public static final String KEY_SHARE_BAR = "share_audio_bar";
    public static final String KEY_AUTO_UPDATE = "auto_update_on_launch";
    public static final String KEY_WIFI_FIX = "wifi_network_fix";
    public static final String KEY_BG_PLAY = "exp_background_play";
    public static final String KEY_PINCH_CLEAR = "exp_pinch_clear";
    public static final String KEY_OFFLINE_MODE = "exp_offline_mode";
    public static final String KEY_HD_UPLOAD = "exp_hd_upload";

    public static final String[][] REGIONS = {
            {"US", "310260", "T-Mobile", "United States"},
            {"GB", "23415", "Vodafone UK", "United Kingdom"},
            {"DE", "26201", "Telekom.de", "Germany"},
            {"FR", "20801", "Orange F", "France"},
            {"NL", "20408", "KPN", "Netherlands"},
            {"JP", "44010", "NTT DOCOMO", "Japan"},
            {"KR", "45005", "SK Telecom", "South Korea"},
            {"CA", "302720", "Rogers", "Canada"},
            {"PL", "26001", "Plus", "Poland"},
            {"TR", "28601", "Turkcell", "Turkey"},
            {"BR", "72405", "Claro BR", "Brazil"},
            {"KZ", "40101", "Beeline KZ", "Kazakhstan"},
            {"UA", "25501", "Vodafone UA", "Ukraine"},
            {"AE", "42402", "Etisalat", "UAE"},
    };

    private static volatile Context appContext;
    private static volatile boolean telemetryBlocked = true;
    private static volatile boolean sensorsBlocked = true;
    private static volatile boolean allowSensorsInCamera = true;
    private static volatile boolean powerSaver = true;
    private static volatile boolean forceH264 = false;
    private static volatile boolean reduceAnimations = false;
    private static volatile boolean regionSpoof = false;
    private static volatile String regionIso = "nl";
    private static volatile String regionMccMnc = "20408";
    private static volatile String regionCarrier = "KPN";
    private static volatile boolean unlockFeatures = true;
    private static volatile boolean removeAds = true;
    private static volatile boolean hideLive = false;
    private static volatile boolean hideShop = false;
    private static volatile String stopWordsRaw = "";
    private static volatile String[] stopWords = new String[0];
    private static volatile boolean noWatermark = true;
    private static volatile boolean pollPeek = true;
    private static volatile boolean cleanLinks = true;
    private static volatile boolean shareBar = true;
    private static volatile boolean autoUpdateOnLaunch = true;
    private static volatile boolean wifiFix = true;
    private static volatile boolean backgroundPlay = true;
    private static volatile boolean pinchClear = true;
    private static volatile boolean offlineMode = true;
    private static volatile boolean hdUpload = true;

    private PureConfig() {}

    public static void init(Context context) {
        if (context == null) return;
        appContext = context.getApplicationContext();
        reload();
    }

    public static Context context() { return appContext; }

    public static SharedPreferences prefs() {
        Context c = appContext;
        return c == null ? null : c.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static void reload() {
        SharedPreferences p = prefs();
        if (p == null) return;
        telemetryBlocked = p.getBoolean(KEY_TELEMETRY, true);
        sensorsBlocked = p.getBoolean(KEY_SENSORS, true);
        allowSensorsInCamera = p.getBoolean(KEY_SENSORS_CAMERA, true);
        powerSaver = p.getBoolean(KEY_POWER_SAVER, true);
        forceH264 = p.getBoolean(KEY_FORCE_H264, false);
        reduceAnimations = p.getBoolean(KEY_REDUCE_ANIMATIONS, false);
        regionSpoof = p.getBoolean(KEY_REGION_ON, false);
        regionIso = p.getString(KEY_REGION_ISO, "nl");
        regionMccMnc = p.getString(KEY_REGION_MCCMNC, "20408");
        regionCarrier = p.getString(KEY_REGION_CARRIER, "KPN");
        unlockFeatures = p.getBoolean(KEY_UNLOCK_FEATURES, true);
        removeAds = p.getBoolean(KEY_REMOVE_ADS, true);
        hideLive = p.getBoolean(KEY_HIDE_LIVE, false);
        hideShop = p.getBoolean(KEY_HIDE_SHOP, false);
        stopWordsRaw = p.getString(KEY_STOP_WORDS, "");
        stopWords = parseWords(stopWordsRaw);
        noWatermark = p.getBoolean(KEY_NO_WATERMARK, true);
        pollPeek = p.getBoolean(KEY_POLL_PEEK, true);
        cleanLinks = p.getBoolean(KEY_CLEAN_LINKS, true);
        shareBar = p.getBoolean(KEY_SHARE_BAR, true);
        autoUpdateOnLaunch = p.getBoolean(KEY_AUTO_UPDATE, true);
        wifiFix = p.getBoolean(KEY_WIFI_FIX, true);
        backgroundPlay = p.getBoolean(KEY_BG_PLAY, true);
        pinchClear = p.getBoolean(KEY_PINCH_CLEAR, true);
        offlineMode = p.getBoolean(KEY_OFFLINE_MODE, true);
        hdUpload = p.getBoolean(KEY_HD_UPLOAD, true);
    }

    private static String[] parseWords(String raw) {
        if (raw == null || raw.trim().isEmpty()) return new String[0];
        String[] parts = raw.split("[,;\n]+");
        List<String> out = new ArrayList<String>();
        for (String s : parts) {
            String t = s.trim().toLowerCase();
            if (!t.isEmpty()) out.add(t);
        }
        return out.toArray(new String[0]);
    }

    public static void setBool(String key, boolean val) {
        SharedPreferences p = prefs();
        if (p != null) {
            p.edit().putBoolean(key, val).apply();
            reload();
        }
    }

    public static void setStopWords(String raw) {
        SharedPreferences p = prefs();
        if (p != null) {
            p.edit().putString(KEY_STOP_WORDS, raw == null ? "" : raw.trim()).apply();
            reload();
        }
    }

    public static void setRegion(String iso, String mccmnc, String carrier) {
        SharedPreferences p = prefs();
        if (p != null) {
            p.edit()
                    .putString(KEY_REGION_ISO, iso.toLowerCase())
                    .putString(KEY_REGION_MCCMNC, mccmnc)
                    .putString(KEY_REGION_CARRIER, carrier)
                    .apply();
            reload();
        }
    }

    public static String exportJson() throws Exception {
        JSONObject out = new JSONObject();
        out.put("schema", 1);
        out.put(KEY_TELEMETRY, telemetryBlocked);
        out.put(KEY_SENSORS, sensorsBlocked);
        out.put(KEY_SENSORS_CAMERA, allowSensorsInCamera);
        out.put(KEY_POWER_SAVER, powerSaver);
        out.put(KEY_FORCE_H264, forceH264);
        out.put(KEY_REDUCE_ANIMATIONS, reduceAnimations);
        out.put(KEY_REGION_ON, regionSpoof);
        out.put(KEY_REGION_ISO, regionIso);
        out.put(KEY_REGION_MCCMNC, regionMccMnc);
        out.put(KEY_REGION_CARRIER, regionCarrier);
        out.put(KEY_UNLOCK_FEATURES, unlockFeatures);
        out.put(KEY_REMOVE_ADS, removeAds);
        out.put(KEY_HIDE_LIVE, hideLive);
        out.put(KEY_HIDE_SHOP, hideShop);
        out.put(KEY_STOP_WORDS, stopWordsRaw);
        out.put(KEY_NO_WATERMARK, noWatermark);
        out.put(KEY_POLL_PEEK, pollPeek);
        out.put(KEY_CLEAN_LINKS, cleanLinks);
        out.put(KEY_SHARE_BAR, shareBar);
        out.put(KEY_AUTO_UPDATE, autoUpdateOnLaunch);
        out.put(KEY_WIFI_FIX, wifiFix);
        out.put(KEY_BG_PLAY, backgroundPlay);
        out.put(KEY_PINCH_CLEAR, pinchClear);
        out.put(KEY_OFFLINE_MODE, offlineMode);
        out.put(KEY_HD_UPLOAD, hdUpload);
        return out.toString(2);
    }

    public static int importJson(String raw) throws Exception {
        SharedPreferences p = prefs();
        if (p == null) throw new IllegalStateException("Preferences unavailable");
        JSONObject j = new JSONObject(raw);
        SharedPreferences.Editor ed = p.edit();
        int count = 0;
        Iterator<String> keys = j.keys();
        while (keys.hasNext()) {
            String k = keys.next();
            if ("schema".equals(k)) continue;
            Object v = j.get(k);
            if (v instanceof Boolean) {
                ed.putBoolean(k, ((Boolean) v).booleanValue());
                count++;
            } else if (v instanceof String) {
                ed.putString(k, (String) v);
                count++;
            }
        }
        ed.apply();
        reload();
        return count;
    }

    public static boolean isTelemetryBlocked() { return telemetryBlocked; }
    public static boolean isSensorsBlocked() { return sensorsBlocked; }
    public static boolean isSensorsAllowedInCamera() { return allowSensorsInCamera; }
    public static boolean isPowerSaver() { return powerSaver; }
    public static boolean isForceH264() { return forceH264; }
    public static boolean isReduceAnimations() { return reduceAnimations; }
    public static boolean isRegionSpoof() { return regionSpoof; }
    public static String regionIso() { return regionIso; }
    public static String regionMccMnc() { return regionMccMnc; }
    public static String regionCarrier() { return regionCarrier; }
    public static boolean isUnlockFeatures() { return unlockFeatures; }
    public static boolean isRemoveAds() { return removeAds; }
    public static boolean isHideLive() { return hideLive; }
    public static boolean isHideShop() { return hideShop; }
    public static String stopWordsRaw() { return stopWordsRaw; }
    public static String[] stopWords() { return stopWords; }
    public static boolean isNoWatermark() { return noWatermark; }
    public static boolean isPollPeek() { return pollPeek; }
    public static boolean isCleanLinks() { return cleanLinks; }
    public static boolean isShareBar() { return shareBar; }
    public static boolean isAutoUpdateOnLaunch() { return autoUpdateOnLaunch; }
    public static boolean isWifiFix() { return wifiFix; }
    public static boolean isBackgroundPlay() { return backgroundPlay; }
    public static boolean isPinchClear() { return pinchClear; }
    public static boolean isOfflineMode() { return offlineMode; }
    public static boolean isHdUpload() { return hdUpload; }
}
