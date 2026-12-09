package app.puretok.core;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.ss.android.ugc.aweme.base.model.UrlModel;
import com.ss.android.ugc.aweme.feed.model.Aweme;
import com.ss.android.ugc.aweme.music.model.Music;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Strips tracking query parameters from copied TikTok links and provides
 * quick "Clean link" + "Audio only" actions when the Share sheet opens.
 */
public final class ShareGuard {

    private static final String BAR_TAG = "puretok_share_bar";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Pattern URL_RX = Pattern.compile("https?://[^\\s\"'<>]+");
    private static final Set<String> TRACKING_PARAMS = new HashSet<String>(Arrays.asList(
            "_r", "_t", "u_code", "share_app_id", "share_item_id", "share_link_id",
            "checksum", "enable_checksum", "sec_user_id", "tt_from", "sender_device",
            "is_from_webapp", "social_sharing", "preview_pb", "timestamp", "user_id",
            "sharer_biz", "ug_btm", "refer", "source"
    ));

    private ShareGuard() {}

    public static void onSetPrimaryClip(ClipboardManager cm, ClipData clip) {
        if (cm == null) return;
        if (PureConfig.isCleanLinks() && clip != null && clip.getItemCount() > 0) {
            try {
                ClipData.Item item = clip.getItemAt(0);
                CharSequence text = item == null ? null : item.getText();
                if (text != null) {
                    String orig = text.toString();
                    String cleaned = cleanUrlsInText(orig);
                    if (!cleaned.equals(orig)) {
                        CharSequence label = clip.getDescription() != null ? clip.getDescription().getLabel() : "PureTok";
                        cm.setPrimaryClip(ClipData.newPlainText(label, cleaned));
                        return;
                    }
                }
            } catch (Throwable ignored) {}
        }
        cm.setPrimaryClip(clip);
    }

    public static String cleanUrlsInText(String text) {
        if (text == null || !text.contains("tiktok.com")) return text;
        Matcher m = URL_RX.matcher(text);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String raw = m.group();
            m.appendReplacement(sb, Matcher.quoteReplacement(cleanSingleUrl(raw)));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    public static String cleanSingleUrl(String url) {
        if (url == null || !url.contains("tiktok.com")) return url;
        int q = url.indexOf('?');
        if (q == -1) return url;
        String base = url.substring(0, q);
        String query = url.substring(q + 1);
        int fragIdx = query.indexOf('#');
        String frag = "";
        if (fragIdx != -1) {
            frag = query.substring(fragIdx);
            query = query.substring(0, fragIdx);
        }
        String[] pairs = query.split("&");
        StringBuilder kept = new StringBuilder();
        for (String pair : pairs) {
            if (pair.isEmpty()) continue;
            int eq = pair.indexOf('=');
            String k = (eq == -1 ? pair : pair.substring(0, eq)).toLowerCase();
            if (TRACKING_PARAMS.contains(k) || k.startsWith("utm_") || k.startsWith("share_")) {
                continue;
            }
            if (kept.length() > 0) kept.append('&');
            kept.append(pair);
        }
        if (kept.length() == 0) return base + frag;
        return base + "?" + kept + frag;
    }

    /** Called when AwemeSharePackage is constructed for a video's Share sheet. */
    public static void onSharePackage(final Object pkg) {
        if (pkg == null || !PureConfig.isShareBar()) return;
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                try {
                    Method m = pkg.getClass().getMethod("LJJI");
                    Object res = m.invoke(pkg);
                    if (res instanceof Aweme) {
                        showShareBar((Aweme) res);
                    }
                } catch (Throwable e) {
                    Diary.log("Share", "Failed to read AwemeSharePackage: " + e.getMessage());
                }
            }
        });
    }

    private static void showShareBar(final Aweme aweme) {
        final Activity activity = PluginManager.topActivityRef();
        if (activity == null || activity.isFinishing()) return;

        final ViewGroup content = activity.findViewById(android.R.id.content);
        if (content == null) return;

        View existing = content.findViewWithTag(BAR_TAG);
        if (existing != null) content.removeView(existing);

        final String rawShareUrl = aweme.getShareUrl();
        final String fallbackUrl = aweme.getAid() != null ? "https://www.tiktok.com/@tiktok/video/" + aweme.getAid() : null;
        final String cleanLink = cleanSingleUrl(rawShareUrl != null && !rawShareUrl.isEmpty() ? rawShareUrl : fallbackUrl);

        final Music music = aweme.getMusic();
        final String audioUrl = firstPlayUrl(music);
        final String audioTitle = safeFileTitle(music, aweme.getAid());

        if (cleanLink == null && audioUrl == null) return;

        float d = activity.getResources().getDisplayMetrics().density;
        boolean night = (activity.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;

        LinearLayout bar = new LinearLayout(activity);
        bar.setTag(BAR_TAG);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);

        if (cleanLink != null) {
            bar.addView(makeChip(activity, d, night, "Чистая ссылка", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("PureTok", cleanLink));
                    Toast.makeText(activity, "Чистая ссылка скопирована", Toast.LENGTH_SHORT).show();
                    dismissBar(content, bar);
                }
            }));
        }
        if (audioUrl != null) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = (int) (8 * d);
            TextView chip = makeChip(activity, d, night, "Только аудио", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dismissBar(content, bar);
                    downloadAudio(activity.getApplicationContext(), audioUrl, audioTitle);
                }
            });
            bar.addView(chip, lp);
        }
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        closeLp.leftMargin = (int) (8 * d);
        bar.addView(makeChip(activity, d, night, "×", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissBar(content, bar);
            }
        }), closeLp);

        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        flp.topMargin = statusBarHeight(activity) + (int) (12 * d);
        content.addView(bar, flp);

        MAIN.postDelayed(new Runnable() {
            @Override
            public void run() {
                dismissBar(content, bar);
            }
        }, 9000);
    }

    private static void dismissBar(ViewGroup content, View bar) {
        if (bar.getParent() == content) {
            content.removeView(bar);
        }
    }

    private static TextView makeChip(Activity a, float d, boolean night, String text, View.OnClickListener click) {
        TextView tv = new TextView(a);
        tv.setText(text);
        tv.setTextSize(13);
        tv.setTypeface(null, android.graphics.Typeface.BOLD);
        tv.setTextColor(night ? 0xFFF5F5F7 : 0xFF161823);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(16 * d);
        bg.setColor(night ? 0xE6262629 : 0xF2FFFFFF);
        bg.setStroke((int) d, night ? 0x33FFFFFF : 0x22000000);
        tv.setBackground(bg);
        tv.setPadding((int) (12 * d), (int) (7 * d), (int) (12 * d), (int) (7 * d));
        if (Build.VERSION.SDK_INT >= 21) tv.setElevation(4 * d);
        tv.setOnClickListener(click);
        return tv;
    }

    private static int statusBarHeight(Activity activity) {
        if (Build.VERSION.SDK_INT >= 23) {
            try {
                WindowInsets insets = activity.getWindow().getDecorView().getRootWindowInsets();
                if (insets != null && insets.getSystemWindowInsetTop() > 0) {
                    return insets.getSystemWindowInsetTop();
                }
            } catch (Throwable ignored) {}
        }
        int id = activity.getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? activity.getResources().getDimensionPixelSize(id) : (int) (28 * activity.getResources().getDisplayMetrics().density);
    }

    private static String firstPlayUrl(Music music) {
        if (music == null) return null;
        UrlModel u = music.getPlayUrl();
        if (u == null || u.getUrlList() == null || u.getUrlList().isEmpty()) {
            u = music.getReuseAudioPlayUrl();
        }
        if (u == null || u.getUrlList() == null) return null;
        for (String s : u.getUrlList()) {
            if (s != null && s.startsWith("http")) return s;
        }
        return null;
    }

    private static String safeFileTitle(Music music, String aid) {
        String name = music != null && music.getMusicName() != null ? music.getMusicName() : "audio";
        String clean = name.replaceAll("[^A-Za-z0-9._-]+", "_");
        if (clean.length() > 36) clean = clean.substring(0, 36);
        return clean + "_" + (aid == null ? System.currentTimeMillis() : aid) + ".mp3";
    }

    private static void downloadAudio(final Context ctx, final String url, final String fileName) {
        toast(ctx, "Скачивание аудио...");
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
                    conn.setConnectTimeout(8000);
                    conn.setReadTimeout(20000);
                    conn.setInstanceFollowRedirects(true);
                    if (conn.getResponseCode() != 200) {
                        throw new IllegalStateException("HTTP " + conn.getResponseCode());
                    }
                    InputStream in = conn.getInputStream();
                    try {
                        saveAudioToMusic(ctx, in, fileName);
                    } finally {
                        in.close();
                    }
                    toast(ctx, "Аудио сохранено в Music/PureTok");
                } catch (Throwable e) {
                    Diary.log("Share", "Audio download failed: " + e.getMessage());
                    toast(ctx, "Ошибка сохранения аудио: " + e.getMessage());
                }
            }
        }, "puretok-audio-dl");
        t.setDaemon(true);
        t.start();
    }

    private static void saveAudioToMusic(Context ctx, InputStream in, String fileName) throws Exception {
        byte[] buf = new byte[16384];
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Audio.Media.DISPLAY_NAME, fileName);
            cv.put(MediaStore.Audio.Media.MIME_TYPE, "audio/mpeg");
            cv.put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/PureTok");
            Uri uri = ctx.getContentResolver().insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cv);
            if (uri == null) throw new IllegalStateException("MediaStore insert failed");
            OutputStream out = ctx.getContentResolver().openOutputStream(uri);
            if (out == null) throw new IllegalStateException("Cannot open output stream");
            try {
                int n;
                while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            } finally {
                out.close();
            }
        } else {
            File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "PureTok");
            if (!dir.exists()) dir.mkdirs();
            File dst = new File(dir, fileName);
            FileOutputStream fos = new FileOutputStream(dst);
            try {
                int n;
                while ((n = in.read(buf)) != -1) fos.write(buf, 0, n);
            } finally {
                fos.close();
            }
            MediaScannerConnection.scanFile(ctx, new String[]{dst.getAbsolutePath()}, null, null);
        }
    }

    private static void toast(final Context c, final String msg) {
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(c.getApplicationContext(), msg, Toast.LENGTH_SHORT).show();
            }
        });
    }
}
