package app.puretok.core;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Fast, cached configuration for PureTok.
 * Hot-path checks read volatile booleans so SensorGuard/TelemetryGuard/PowerGuard
 * add near-zero CPU & allocation overhead.
 */
public final class PureConfig {

    public static final String PREFS_NAME = "puretok_prefs";

    public static final String KEY_TELEMETRY = "block_telemetry";
    public static final String KEY_SENSORS = "block_sensors";
    public static final String KEY_SENSORS_CAMERA = "allow_sensors_camera";
    public static final String KEY_POWER_SAVER = "power_saver";
    public static final String KEY_REGION_ON = "region_spoof";
    public static final String KEY_REGION_ISO = "region_iso";
    public static final String KEY_REGION_MCCMNC = "region_mccmnc";
    public static final String KEY_REGION_CARRIER = "region_carrier";
    public static final String KEY_UNLOCK_FEATURES = "unlock_features";
    public static final String KEY_REMOVE_ADS = "remove_ads";
    public static final String KEY_NO_WATERMARK = "no_watermark";
    public static final String KEY_POLL_PEEK = "poll_peek";
    public static final String KEY_AUTO_UPDATE = "auto_update_on_launch";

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
    private static volatile boolean regionSpoof = true;
    private static volatile String regionIso = "nl";
    private static volatile String regionMccMnc = "20408";
    private static volatile String regionCarrier = "KPN";
    private static volatile boolean unlockFeatures = true;
    private static volatile boolean removeAds = true;
    private static volatile boolean noWatermark = true;
    private static volatile boolean pollPeek = true;
    private static volatile boolean autoUpdateOnLaunch = true;

    private PureConfig() {}

    public static void init(Context context) {
        if (context == null) return;
        appContext = context.getApplicationContext();
        reload();
    }

    public static Context context() {
        return appContext;
    }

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
        regionSpoof = p.getBoolean(KEY_REGION_ON, true);
        regionIso = p.getString(KEY_REGION_ISO, "nl");
        regionMccMnc = p.getString(KEY_REGION_MCCMNC, "20408");
        regionCarrier = p.getString(KEY_REGION_CARRIER, "KPN");
        unlockFeatures = p.getBoolean(KEY_UNLOCK_FEATURES, true);
        removeAds = p.getBoolean(KEY_REMOVE_ADS, true);
        noWatermark = p.getBoolean(KEY_NO_WATERMARK, true);
        pollPeek = p.getBoolean(KEY_POLL_PEEK, true);
        autoUpdateOnLaunch = p.getBoolean(KEY_AUTO_UPDATE, true);
    }

    public static void setBool(String key, boolean val) {
        SharedPreferences p = prefs();
        if (p != null) {
            p.edit().putBoolean(key, val).apply();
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

    public static boolean isTelemetryBlocked() { return telemetryBlocked; }
    public static boolean isSensorsBlocked() { return sensorsBlocked; }
    public static boolean isSensorsAllowedInCamera() { return allowSensorsInCamera; }
    public static boolean isPowerSaver() { return powerSaver; }
    public static boolean isRegionSpoof() { return regionSpoof; }
    public static String regionIso() { return regionIso; }
    public static String regionMccMnc() { return regionMccMnc; }
    public static String regionCarrier() { return regionCarrier; }
    public static boolean isUnlockFeatures() { return unlockFeatures; }
    public static boolean isRemoveAds() { return removeAds; }
    public static boolean isNoWatermark() { return noWatermark; }
    public static boolean isPollPeek() { return pollPeek; }
    public static boolean isAutoUpdateOnLaunch() { return autoUpdateOnLaunch; }
}
