package app.puretok.core;

import android.util.Log;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Lightweight in-memory ring buffer log for PureTok diagnostics (zero network, low memory).
 */
public final class Diary {

    private static final int CAP = 192;
    private static final String[] RING = new String[CAP];
    private static int head = 0;
    private static int count = 0;

    private Diary() {}

    public static synchronized void log(String tag, String message) {
        String ts = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
        String line = "[" + tag + "] " + message;
        Log.i("PureTok", line);
        RING[head] = ts + " " + line;
        head = (head + 1) % CAP;
        if (count < CAP) count++;
    }

    public static synchronized String dump() {
        StringBuilder sb = new StringBuilder();
        int start = (head - count + CAP) % CAP;
        for (int i = 0; i < count; i++) {
            sb.append(RING[(start + i) % CAP]).append('\n');
        }
        return sb.toString();
    }
}
