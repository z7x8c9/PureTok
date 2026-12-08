package com.appsflyer;
import android.content.Context;
import com.appsflyer.attribution.AppsFlyerRequestListener;
import java.util.Map;
public class AppsFlyerLib {
    public AppsFlyerLib init(String key, AppsFlyerConversionListener listener, Context ctx) { return this; }
    public void logEvent(Context ctx, String event, Map<String, Object> values) {}
    public void logEvent(Context ctx, String event, Map<String, Object> values, AppsFlyerRequestListener listener) {}
    public void logSession(Context ctx) {}
    public void logLocation(Context ctx, double lat, double lon) {}
    public void stop(boolean stop, Context ctx) {}
}
