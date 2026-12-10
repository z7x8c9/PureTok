package app.puretok.core;

import android.content.Context;
import android.os.Bundle;

import com.appsflyer.AppsFlyerConversionListener;
import com.appsflyer.AppsFlyerLib;
import com.appsflyer.attribution.AppsFlyerRequestListener;

import org.json.JSONObject;

import java.util.Map;

/**
 * Neutralizes TikTok analytics & attribution SDKs (AppLog, BDTracker, AppsFlyer, SDKMonitor).
 */
public final class TelemetryGuard {

    private TelemetryGuard() {}

    public static boolean allowEvent(String source, String eventName) {
        if (PureConfig.isTelemetryBlocked()) return false;
        return PluginManager.dispatchTelemetry(source, eventName);
    }

    // ---- com.ss.android.common.applog.AppLog ----

    public static void oldAppLogOnEvent(Context ctx, String category, String tag, String label, long value, long extValue, boolean instant, JSONObject extJson) {
        if (!allowEvent("AppLog", tag)) return;
        com.ss.android.common.applog.AppLog.onEvent(ctx, category, tag, label, value, extValue, instant, extJson);
    }

    public static void oldAppLogOnEvent2(Context ctx, String tag) {
        if (!allowEvent("AppLog", tag)) return;
        com.ss.android.common.applog.AppLog.onEvent(ctx, tag);
    }

    public static void oldAppLogFlush() {
        // Events are dropped in onEvent; allow flush so pending device_register completes
        com.ss.android.common.applog.AppLog.flush();
    }

    public static void oldAppLogActiveUser(Context ctx) {
        // Keep activeUser allowed so initial device_id/install_id registration succeeds;
        // NetGuard still blocks /service/2/app_log telemetry batches.
        com.ss.android.common.applog.AppLog.activeUser(ctx);
    }

    // ---- com.bytedance.applog.AppLog ----

    public static void bdAppLogOnEventV3(String event) {
        if (!allowEvent("BDAppLog", event)) return;
        com.bytedance.applog.AppLog.onEventV3(event);
    }

    public static void bdAppLogOnEventV3(String event, JSONObject params) {
        if (!allowEvent("BDAppLog", event)) return;
        com.bytedance.applog.AppLog.onEventV3(event, params);
    }

    public static void bdAppLogOnEventV3(String event, Bundle params) {
        if (!allowEvent("BDAppLog", event)) return;
        com.bytedance.applog.AppLog.onEventV3(event, params);
    }

    public static void bdAppLogOnEvent(String category, String tag, String label, long value, long extValue, JSONObject params) {
        if (!allowEvent("BDAppLog", tag)) return;
        com.bytedance.applog.AppLog.onEvent(category, tag, label, value, extValue, params);
    }

    public static void bdAppLogFlush() {
        com.bytedance.applog.AppLog.flush();
    }

    public static void bdAppLogFlushAsync() {
        com.bytedance.applog.AppLog.flushAsync();
    }

    // ---- com.appsflyer.AppsFlyerLib ----

    public static AppsFlyerLib afInit(AppsFlyerLib lib, String key, AppsFlyerConversionListener listener, Context ctx) {
        if (PureConfig.isTelemetryBlocked()) {
            if (lib != null && ctx != null) lib.stop(true, ctx);
            return lib;
        }
        return lib == null ? null : lib.init(key, listener, ctx);
    }

    public static void afLogEvent(AppsFlyerLib lib, Context ctx, String event, Map<String, Object> values) {
        if (!allowEvent("AppsFlyer", event) || lib == null) return;
        lib.logEvent(ctx, event, values);
    }

    public static void afLogEvent(AppsFlyerLib lib, Context ctx, String event, Map<String, Object> values, AppsFlyerRequestListener listener) {
        if (!allowEvent("AppsFlyer", event) || lib == null) return;
        lib.logEvent(ctx, event, values, listener);
    }

    public static void afLogSession(AppsFlyerLib lib, Context ctx) {
        if (PureConfig.isTelemetryBlocked() || lib == null) return;
        lib.logSession(ctx);
    }

    public static void afLogLocation(AppsFlyerLib lib, Context ctx, double lat, double lon) {
        if (PureConfig.isTelemetryBlocked() || lib == null) return;
        lib.logLocation(ctx, lat, lon);
    }

    // ---- com.bytedance.framwork.core.sdkmonitor.SDKMonitorUtils ----

    public static void sdkMonitorInternal(JSONObject json) {
        if (PureConfig.isTelemetryBlocked()) return;
        com.bytedance.framwork.core.sdkmonitor.SDKMonitorUtils.monitorInternalEventToAllAid(json);
    }
}
