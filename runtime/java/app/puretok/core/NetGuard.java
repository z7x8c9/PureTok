package app.puretok.core;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.Proxy;
import java.net.URI;
import java.net.URL;
import java.net.URLConnection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Network-layer telemetry blocker for java.net.URL and Retrofit SsHttpCall.
 * Only drops analytics, SDKMonitor/Slardar and third-party attribution hosts;
 * core feed, CDN and anti-bot/login endpoints stay untouched.
 */
public final class NetGuard {

    private static final String[] BYTEDANCE_ROOTS = {
            "tiktokv.com", "tiktok.com", "byteoversea.com",
            "isnssdk.com", "snssdk.com", "tiktokv.eu", "tiktokv.us"
    };

    private static final String[] BYTEDANCE_TELEMETRY_PREFIXES = {
            "log", "log-", "rtlog", "mon", "mon-", "monitor", "mcs", "mcs-",
            "analytics", "slardar"
    };

    private static final String[] BLOCKED_THIRD_PARTY = {
            "app-measurement.com",
            "appsflyer.com",
            "appsflyersdk.com",
            "sentry.io",
            "adjust.com",
            "branch.io",
            "firebaselogging.googleapis.com",
            "firebaselogging-pa.googleapis.com"
    };

    private static final String[] BLOCKED_PATHS = {
            "/service/2/app_log",
            "/monitor/collect/"
    };

    private static final Set<String> LOGGED_HOSTS = Collections.synchronizedSet(new HashSet<String>());

    private NetGuard() {}

    public static URLConnection openConnection(URL url) throws IOException {
        if (url != null && PureConfig.isTelemetryBlocked()) {
            checkUrl(url.toString());
        }
        return url.openConnection();
    }

    public static URLConnection openConnection(URL url, Proxy proxy) throws IOException {
        if (url != null && PureConfig.isTelemetryBlocked()) {
            checkUrl(url.toString());
        }
        return url.openConnection(proxy);
    }

    public static void checkRetrofitCall(Object ssHttpCall) throws IOException {
        if (ssHttpCall == null || !PureConfig.isTelemetryBlocked()) return;
        String url = extractRetrofitUrl(ssHttpCall);
        if (url != null) {
            checkUrl(url);
        }
    }

    public static boolean isBlockedUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isEmpty()) return false;
        String host;
        String path;
        try {
            URI u = URI.create(rawUrl.trim());
            host = u.getHost();
            path = u.getPath();
        } catch (Throwable ignored) {
            return false;
        }
        if (host == null || host.isEmpty()) return false;
        String h = host.toLowerCase(Locale.ROOT);

        for (String domain : BLOCKED_THIRD_PARTY) {
            if (h.equals(domain) || h.endsWith("." + domain)) {
                return true;
            }
        }

        for (String root : BYTEDANCE_ROOTS) {
            if (h.equals(root) || h.endsWith("." + root)) {
                String p = path == null ? "" : path.toLowerCase(Locale.ROOT);
                // Keep device registration, dsign, app alert check, auth and feed endpoints working
                if (p.startsWith("/service/2/device_register")
                        || p.startsWith("/service/2/device_update")
                        || p.startsWith("/service/2/dsign")
                        || p.startsWith("/service/2/app_alert_check")
                        || p.startsWith("/passport/")
                        || p.startsWith("/aweme/")
                        || p.startsWith("/tiktok/")) {
                    return false;
                }
                String sub = h.equals(root) ? "" : h.substring(0, h.length() - root.length() - 1);
                for (String prefix : BYTEDANCE_TELEMETRY_PREFIXES) {
                    if (sub.equals(prefix)
                            || (prefix.endsWith("-") ? sub.startsWith(prefix) : isPrefixLabel(sub, prefix))) {
                        return true;
                    }
                }
                for (String bp : BLOCKED_PATHS) {
                    if (p.startsWith(bp)) return true;
                }
                break;
            }
        }
        return false;
    }

    private static boolean isPrefixLabel(String sub, String prefix) {
        if (!sub.startsWith(prefix)) return false;
        if (sub.length() == prefix.length()) return true;
        char next = sub.charAt(prefix.length());
        return next == '.' || next == '-' || (next >= '0' && next <= '9');
    }

    private static void checkUrl(String rawUrl) throws IOException {
        if (!isBlockedUrl(rawUrl)) return;
        String desc = hostAndPathOf(rawUrl);
        if (LOGGED_HOSTS.size() < 96 && LOGGED_HOSTS.add(desc)) {
            Diary.log("Net", "Blocked: " + desc);
        }
        throw new IOException("Blocked by PureTok: " + desc);
    }

    private static String hostAndPathOf(String rawUrl) {
        try {
            URI u = URI.create(rawUrl.trim());
            String h = u.getHost();
            String p = u.getPath();
            String full = (h == null ? rawUrl : h) + (p == null ? "" : p);
            return full.length() > 120 ? full.substring(0, 120) : full;
        } catch (Throwable t) {
            return rawUrl;
        }
    }

    private static String extractRetrofitUrl(Object call) {
        Object req = readField(call, "delayRequest");
        if (req == null) req = readField(call, "originalRequest");
        if (req == null) {
            try {
                Method m = call.getClass().getMethod("request");
                req = m.invoke(call);
            } catch (Throwable ignored) {}
        }
        if (req == null) return null;
        Object u = readField(req, "url");
        return u instanceof String ? (String) u : null;
    }

    private static Object readField(Object obj, String name) {
        try {
            Field f = obj.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(obj);
        } catch (Throwable ignored) {
            return null;
        }
    }
}
