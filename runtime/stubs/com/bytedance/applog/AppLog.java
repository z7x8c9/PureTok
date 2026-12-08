package com.bytedance.applog;
import android.os.Bundle;
import org.json.JSONObject;
public class AppLog {
    public static void onEventV3(String event) {}
    public static void onEventV3(String event, JSONObject params) {}
    public static void onEventV3(String event, Bundle params) {}
    public static void onEvent(String cat, String tag, String lbl, long v, long ev, JSONObject params) {}
    public static void flush() {}
    public static void flushAsync() {}
}
