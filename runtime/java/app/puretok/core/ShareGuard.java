package app.puretok.core;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.DialogInterface;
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
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.ss.android.ugc.aweme.base.model.UrlModel;
import com.ss.android.ugc.aweme.feed.model.Aweme;
import com.ss.android.ugc.aweme.feed.model.AwemeStatistics;
import com.ss.android.ugc.aweme.feed.model.BitRate;
import com.ss.android.ugc.aweme.feed.model.Video;
import com.ss.android.ugc.aweme.music.model.Music;
import com.ss.android.ugc.aweme.profile.model.User;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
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

        float d = activity.getResources().getDisplayMetrics().density;
        boolean night = (activity.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;

        final HorizontalScrollView scroller = new HorizontalScrollView(activity);
        scroller.setTag(BAR_TAG);
        scroller.setHorizontalScrollBarEnabled(false);
        final Runnable[] dismissTask = new Runnable[1];
        if (Build.VERSION.SDK_INT >= 18) {
            final boolean[] sawFocusLoss = new boolean[]{ !content.hasWindowFocus() };
            final ViewTreeObserver.OnWindowFocusChangeListener[] focusRef =
                    new ViewTreeObserver.OnWindowFocusChangeListener[1];
            focusRef[0] = new ViewTreeObserver.OnWindowFocusChangeListener() {
                @Override
                public void onWindowFocusChanged(boolean hasFocus) {
                    if (!hasFocus) {
                        sawFocusLoss[0] = true;
                    } else if (sawFocusLoss[0]) {
                        MAIN.removeCallbacks(dismissTask[0]);
                        ViewTreeObserver vto = scroller.getViewTreeObserver();
                        if (vto.isAlive()) vto.removeOnWindowFocusChangeListener(this);
                        dismissBar(content, scroller);
                    }
                }
            };
            scroller.getViewTreeObserver().addOnWindowFocusChangeListener(focusRef[0]);
        }

        LinearLayout bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding((int) (8 * d), 0, (int) (8 * d), 0);

        boolean first = true;
        if (cleanLink != null) {
            addBarChip(bar, activity, d, night, "Чистая ссылка", !first, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("PureTok", cleanLink));
                    Toast.makeText(activity, "Чистая ссылка скопирована", Toast.LENGTH_SHORT).show();
                    dismissBar(content, scroller);
                }
            });
            first = false;
        }
        if (audioUrl != null) {
            addBarChip(bar, activity, d, night, "Только аудио", !first, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dismissBar(content, scroller);
                    downloadAudio(activity.getApplicationContext(), audioUrl, audioTitle);
                }
            });
            first = false;
        }
        addBarChip(bar, activity, d, night, "Статистика", !first, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissBar(content, scroller);
                showStatsDialog(activity, aweme);
            }
        });
        final String descText = aweme.getDesc();
        if (descText != null && !descText.trim().isEmpty()) {
            addBarChip(bar, activity, d, night, "Описание", true, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("PureTok Caption", descText.trim()));
                    Toast.makeText(activity, "Описание скопировано", Toast.LENGTH_SHORT).show();
                    dismissBar(content, scroller);
                }
            });
        }
        addBarChip(bar, activity, d, night, "×", true, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissBar(content, scroller);
            }
        });

        scroller.addView(bar);

        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        flp.topMargin = statusBarHeight(activity) + (int) (12 * d);
        content.addView(scroller, flp);

        dismissTask[0] = new Runnable() {
            @Override
            public void run() {
                dismissBar(content, scroller);
            }
        };
        MAIN.postDelayed(dismissTask[0], 3500);
    }

    public static void dismissOnActivity(Activity activity) {
        if (activity == null) return;
        ViewGroup content = activity.findViewById(android.R.id.content);
        if (content == null) return;
        View existing = content.findViewWithTag(BAR_TAG);
        if (existing != null) content.removeView(existing);
    }

    private static void addBarChip(LinearLayout bar, Activity a, float d, boolean night,
                                   String text, boolean withMargin, View.OnClickListener click) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (withMargin) lp.leftMargin = (int) (8 * d);
        bar.addView(makeChip(a, d, night, text, click), lp);
    }

    private static void showStatsDialog(final Activity activity, Aweme aweme) {
        final String text = buildStatsText(aweme);
        new AlertDialog.Builder(activity)
                .setTitle("Статистика видео")
                .setMessage(text)
                .setPositiveButton("Копировать", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("PureTok Stats", text));
                        Toast.makeText(activity, "Статистика скопирована", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Закрыть", null)
                .show();
    }

    public static String buildStatsText(Aweme aweme) {
        StringBuilder sb = new StringBuilder();
        User author = aweme.getAuthor();
        if (author != null) {
            String nick = nonEmpty(author.getNickname(), "—");
            String handle = author.getUniqueId();
            sb.append("Автор: ").append(nick);
            if (handle != null && !handle.isEmpty()) sb.append(" (@").append(handle).append(")");
            sb.append('\n');
            if (author.getRegion() != null && !author.getRegion().isEmpty()) {
                sb.append("Регион автора: ").append(author.getRegion()).append('\n');
            }
        }
        if (aweme.getRegion() != null && !aweme.getRegion().isEmpty()) {
            sb.append("Регион видео: ").append(aweme.getRegion()).append('\n');
        }
        if (aweme.getCreateTime() > 0L) {
            String dt = new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault())
                    .format(new Date(aweme.getCreateTime() * 1000L));
            sb.append("Опубликовано: ").append(dt).append('\n');
        }
        if (aweme.getAid() != null && !aweme.getAid().isEmpty()) {
            sb.append("ID: ").append(aweme.getAid()).append('\n');
        }

        Video video = aweme.getVideo();
        if (video != null) {
            sb.append('\n').append("Видеопоток:\n");
            BitRate best = pickPrimaryBitRate(video.getBitRate());
            int w = video.getWidth();
            int h = video.getHeight();
            if (best != null && best.getVideoWidth() > 0 && best.getVideoHeight() > 0) {
                w = best.getVideoWidth();
                h = best.getVideoHeight();
            }
            if (w > 0 && h > 0) sb.append("Разрешение: ").append(w).append("x").append(h).append('\n');
            if (video.getDuration() > 0) {
                sb.append(String.format(Locale.US, "Длительность: %.1f сек\n", video.getDuration() / 1000.0));
            }
            if (best != null) {
                sb.append("Кодек: ").append(best.isBytevc1() == 1 ? "ByteVC1 (HEVC)" : "H.264 (AVC)").append('\n');
                if (best.getBitRate() > 0) {
                    sb.append("Битрейт: ").append(best.getBitRate() / 1000).append(" kbps\n");
                }
                if (best.getFps() > 0) {
                    sb.append("FPS: ").append(best.getFps()).append('\n');
                }
                if (best.getGearName() != null && !best.getGearName().isEmpty()) {
                    sb.append("Профиль: ").append(best.getGearName()).append('\n');
                }
                if (best.getSize() > 0) {
                    sb.append(String.format(Locale.US, "Размер: %.2f МБ\n", best.getSize() / (1024.0 * 1024.0)));
                }
            }
        }

        AwemeStatistics st = aweme.getStatistics();
        if (st != null) {
            sb.append('\n').append("Счётчики:\n");
            sb.append("Просмотры: ").append(fmtCount(st.getPlayCount())).append('\n');
            sb.append("Лайки: ").append(fmtCount(st.getDiggCount())).append('\n');
            sb.append("Комментарии: ").append(fmtCount(st.getCommentCount())).append('\n');
            sb.append("Репосты: ").append(fmtCount(st.getShareCount())).append('\n');
            sb.append("Избранное: ").append(fmtCount(st.getCollectCount())).append('\n');
            sb.append("Скачивания: ").append(fmtCount(st.getDownloadCount())).append('\n');
        }
        return sb.toString().trim();
    }

    private static BitRate pickPrimaryBitRate(List<BitRate> rates) {
        if (rates == null || rates.isEmpty()) return null;
        BitRate best = rates.get(0);
        for (BitRate br : rates) {
            if (br != null && (best == null || br.getBitRate() > best.getBitRate())) {
                best = br;
            }
        }
        return best;
    }

    private static String fmtCount(long n) {
        DecimalFormatSymbols sym = new DecimalFormatSymbols(Locale.US);
        sym.setGroupingSeparator(' ');
        DecimalFormat df = new DecimalFormat("#,##0", sym);
        return df.format(n);
    }

    private static String nonEmpty(String s, String fallback) {
        return (s == null || s.isEmpty()) ? fallback : s;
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
