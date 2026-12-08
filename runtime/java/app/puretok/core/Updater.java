package app.puretok.core;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * PureTok in-app updater via GitHub Releases.
 * Runs ONLY when the user enters the app (once per process) or taps "Check for updates".
 * Zero background services, alarms, or periodic polling.
 */
public final class Updater {

    private static final String AUTHORITY = "com.zhiliaoapp.musically.puretok";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final AtomicBoolean CHECKED_ON_LAUNCH = new AtomicBoolean(false);
    private static final AtomicBoolean BUSY = new AtomicBoolean(false);

    private Updater() {}

    public static File updateFile(Context context) {
        File dir = new File(context.getFilesDir(), "puretok-updates");
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, "update.apk");
    }

    /** Called once per app launch when an Activity resumes; no background polling. */
    public static void checkOnLaunch(Activity activity) {
        if (activity == null || !PureConfig.isAutoUpdateOnLaunch()) return;
        if (!CHECKED_ON_LAUNCH.compareAndSet(false, true)) return;
        fetchAndHandle(activity, false);
    }

    /** Called from PureSettingsActivity when the user taps "Check for updates". */
    public static void checkManual(Activity activity) {
        if (activity == null) return;
        Toast.makeText(activity, "Проверка обновлений...", Toast.LENGTH_SHORT).show();
        fetchAndHandle(activity, true);
    }

    private static void fetchAndHandle(final Activity activity, final boolean manual) {
        if (!BUSY.compareAndSet(false, true)) {
            if (manual) toast(activity, "Проверка уже выполняется");
            return;
        }
        final Context appCtx = activity.getApplicationContext();
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String api = "https://api.github.com/repos/" + BuildInfo.GITHUB_REPO + "/releases/latest";
                    HttpURLConnection conn = (HttpURLConnection) new URL(api).openConnection();
                    conn.setConnectTimeout(6000);
                    conn.setReadTimeout(8000);
                    conn.setRequestProperty("Accept", "application/vnd.github+json");
                    conn.setRequestProperty("User-Agent", "PureTok/" + BuildInfo.VERSION_NAME);

                    int code = conn.getResponseCode();
                    if (code == 404) {
                        Diary.log("Updater", "No releases published yet (404)");
                        if (manual) toast(appCtx, "На GitHub ещё нет опубликованных релизов");
                        return;
                    }
                    if (code != 200) {
                        Diary.log("Updater", "HTTP " + code);
                        if (manual) toast(appCtx, "Ошибка проверки: HTTP " + code);
                        return;
                    }
                    String bodyStr = readUtf8(conn.getInputStream());
                    JSONObject rel = new JSONObject(bodyStr);
                    String tag = rel.optString("tag_name", "").trim();
                    String remoteVer = tag.startsWith("v") || tag.startsWith("V") ? tag.substring(1) : tag;
                    String notes = rel.optString("body", "").trim();

                    String apkUrl = null;
                    long apkSize = 0;
                    JSONArray assets = rel.optJSONArray("assets");
                    if (assets != null) {
                        for (int i = 0; i < assets.length(); i++) {
                            JSONObject a = assets.getJSONObject(i);
                            String name = a.optString("name", "");
                            if (name.endsWith(".apk")) {
                                apkUrl = a.optString("browser_download_url", null);
                                apkSize = a.optLong("size", 0);
                                break;
                            }
                        }
                    }

                    if (remoteVer.isEmpty() || compareVersions(remoteVer, BuildInfo.VERSION_NAME) <= 0) {
                        Diary.log("Updater", "Up to date (" + BuildInfo.VERSION_NAME + ")");
                        if (manual) toast(appCtx, "Установлена последняя версия (" + BuildInfo.VERSION_NAME + ")");
                        return;
                    }
                    if (apkUrl == null) {
                        Diary.log("Updater", "Release " + remoteVer + " has no .apk asset");
                        if (manual) toast(appCtx, "Найдена v" + remoteVer + ", но APK не приложен к релизу");
                        return;
                    }

                    final String fVer = remoteVer;
                    final String fUrl = apkUrl;
                    final long fSize = apkSize;
                    final String fNotes = notes;
                    MAIN.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!activity.isFinishing()) {
                                showUpdateDialog(activity, fVer, fSize, fNotes, fUrl);
                            }
                        }
                    });
                } catch (Throwable e) {
                    Diary.log("Updater", "Check failed: " + e.getMessage());
                    if (manual) toast(appCtx, "Не удалось проверить обновления: " + e.getMessage());
                } finally {
                    BUSY.set(false);
                }
            }
        }, "puretok-update-check");
        t.setDaemon(true);
        t.start();
    }

    private static void showUpdateDialog(final Activity activity, final String version, long size, String notes, final String url) {
        StringBuilder msg = new StringBuilder();
        msg.append("Текущая версия: ").append(BuildInfo.VERSION_NAME).append('\n');
        msg.append("Новая версия: ").append(version);
        if (size > 0) {
            msg.append(" (").append(String.format("%.1f МБ", size / 1048576.0)).append(')');
        }
        if (!notes.isEmpty()) {
            msg.append("\n\n").append(notes);
        }
        new AlertDialog.Builder(activity)
                .setTitle("Доступно обновление PureTok")
                .setMessage(msg.toString())
                .setPositiveButton("Скачать и установить", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        downloadAndInstall(activity, url, version);
                    }
                })
                .setNegativeButton("Позже", null)
                .show();
    }

    private static void downloadAndInstall(final Activity activity, final String url, final String version) {
        if (!BUSY.compareAndSet(false, true)) {
            toast(activity, "Загрузка уже идёт");
            return;
        }
        toast(activity, "Скачивание PureTok " + version + "...");
        final Context appCtx = activity.getApplicationContext();
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                File out = updateFile(appCtx);
                File tmp = new File(out.getParentFile(), "update.apk.part");
                try {
                    HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
                    conn.setConnectTimeout(10000);
                    conn.setReadTimeout(30000);
                    conn.setInstanceFollowRedirects(true);
                    conn.setRequestProperty("User-Agent", "PureTok/" + BuildInfo.VERSION_NAME);
                    int code = conn.getResponseCode();
                    if (code != 200) throw new IllegalStateException("HTTP " + code);

                    InputStream in = conn.getInputStream();
                    FileOutputStream fos = new FileOutputStream(tmp);
                    byte[] buf = new byte[16384];
                    int n;
                    long total = 0;
                    boolean checkedMagic = false;
                    try {
                        while ((n = in.read(buf)) != -1) {
                            if (!checkedMagic && n >= 2) {
                                if (buf[0] != 0x50 || buf[1] != 0x4B) {
                                    throw new IllegalStateException("Файл не является APK");
                                }
                                checkedMagic = true;
                            }
                            fos.write(buf, 0, n);
                            total += n;
                        }
                    } finally {
                        in.close();
                        fos.close();
                    }
                    if (total < 1024 || !tmp.renameTo(out)) {
                        throw new IllegalStateException("Ошибка сохранения APK");
                    }
                    Diary.log("Updater", "Downloaded " + version + " (" + total + " bytes)");
                    MAIN.post(new Runnable() {
                        @Override
                        public void run() {
                            launchInstaller(activity);
                        }
                    });
                } catch (Throwable e) {
                    if (tmp.exists()) tmp.delete();
                    Diary.log("Updater", "Download failed: " + e.getMessage());
                    toast(appCtx, "Ошибка скачивания: " + e.getMessage());
                } finally {
                    BUSY.set(false);
                }
            }
        }, "puretok-update-dl");
        t.setDaemon(true);
        t.start();
    }

    private static void launchInstaller(Activity activity) {
        if (Build.VERSION.SDK_INT >= 26 && !activity.getPackageManager().canRequestPackageInstalls()) {
            toast(activity, "Разрешите установку пакетов для PureTok и повторите");
            Intent perm = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + activity.getPackageName()));
            perm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(perm);
            return;
        }
        Uri contentUri = Uri.parse("content://" + AUTHORITY + "/update.apk");
        Intent install = new Intent(Intent.ACTION_VIEW);
        install.setDataAndType(contentUri, "application/vnd.android.package-archive");
        install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            activity.startActivity(install);
        } catch (Throwable e) {
            Diary.log("Updater", "Installer failed: " + e);
            toast(activity, "Не удалось открыть установщик");
        }
    }

    /** Semver-like numeric comparison: returns >0 if a > b, <0 if a < b, 0 if equal. */
    public static int compareVersions(String a, String b) {
        String[] pa = a.split("[^0-9]+");
        String[] pb = b.split("[^0-9]+");
        int len = Math.max(pa.length, pb.length);
        for (int i = 0; i < len; i++) {
            int va = i < pa.length && !pa[i].isEmpty() ? parseIntSafe(pa[i]) : 0;
            int vb = i < pb.length && !pb[i].isEmpty() ? parseIntSafe(pb[i]) : 0;
            if (va != vb) return va > vb ? 1 : -1;
        }
        return 0;
    }

    private static int parseIntSafe(String s) {
        try { return Integer.parseInt(s); } catch (Throwable ignored) { return 0; }
    }

    private static String readUtf8(InputStream in) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        try {
            while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
        } finally {
            in.close();
        }
        return new String(bos.toByteArray(), "UTF-8");
    }

    private static void toast(final Context c, final String msg) {
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(c.getApplicationContext(), msg, Toast.LENGTH_LONG).show();
            }
        });
    }
}
