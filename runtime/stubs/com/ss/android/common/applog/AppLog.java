package com.ss.android.common.applog;
import android.content.Context;
import org.json.JSONObject;
public class AppLog {
    public static void onEvent(Context c, String cat, String tag, String lbl, long v, long ev, boolean inst, JSONObject ext) {}
    public static void onEvent(Context c, String tag) {}
    public static void flush() {}
    public static void activeUser(Context c) {}
}
