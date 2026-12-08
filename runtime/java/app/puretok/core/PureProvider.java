package app.puretok.core;

import android.app.Activity;
import android.app.Application;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.puretok.ui.PureSettingsActivity;

/**
 * Startup entry point instantiated by Android before Application.onCreate().
 * Keeps original TikTok UI intact, injects only the PureTok row inside SettingContainerActivity,
 * and tracks camera screens for SensorGuard.
 */
public final class PureProvider extends ContentProvider {

    private static final String SETTINGS_ACTIVITY = "com.ss.android.ugc.aweme.setting.ui.SettingContainerActivity";
    private static final String ROW_TAG = "puretok_settings_row";

    @Override
    public boolean onCreate() {
        Context ctx = getContext();
        if (ctx == null) return true;

        PureConfig.init(ctx);
        PluginManager.init(ctx);
        Diary.log("Core", "PureTok initialized");

        Context app = ctx.getApplicationContext();
        if (app instanceof Application) {
            ((Application) app).registerActivityLifecycleCallbacks(new LifecycleHook());
        }
        return true;
    }

    private static final class LifecycleHook implements Application.ActivityLifecycleCallbacks {
        @Override
        public void onActivityCreated(Activity activity, Bundle savedInstanceState) {
            PluginManager.setTopActivity(activity);
            PluginManager.dispatchActivityCreated(activity);
            if (SETTINGS_ACTIVITY.equals(activity.getClass().getName())) {
                attachSettingsRow(activity);
            }
        }

        @Override
        public void onActivityStarted(Activity activity) {}

        @Override
        public void onActivityResumed(Activity activity) {
            PluginManager.setTopActivity(activity);
            String cls = activity.getClass().getName();
            String lower = cls.toLowerCase();
            boolean camera = lower.contains("record") || lower.contains("camera") || lower.contains("shoot");
            SensorGuard.setCameraScreen(camera);
            PluginManager.dispatchActivityResumed(activity);
            Updater.checkOnLaunch(activity);
            if (SETTINGS_ACTIVITY.equals(cls)) {
                attachSettingsRow(activity);
            }
        }

        @Override
        public void onActivityPaused(Activity activity) {
            PluginManager.dispatchActivityPaused(activity);
        }

        @Override
        public void onActivityStopped(Activity activity) {}

        @Override
        public void onActivitySaveInstanceState(Activity activity, Bundle outState) {}

        @Override
        public void onActivityDestroyed(Activity activity) {}
    }

    private static void attachSettingsRow(final Activity activity) {
        View decor = activity.getWindow().getDecorView();
        if (decor.findViewWithTag(ROW_TAG) != null) return;

        decor.post(new Runnable() {
            @Override
            public void run() {
                ViewGroup content = activity.findViewById(android.R.id.content);
                if (content == null || content.findViewWithTag(ROW_TAG) != null) return;
                if (content.getChildCount() == 0) return;

                // Wrap existing settings content cleanly in a vertical LinearLayout
                View original = content.getChildAt(0);
                content.removeView(original);

                LinearLayout wrapper = new LinearLayout(activity);
                wrapper.setOrientation(LinearLayout.VERTICAL);
                wrapper.setLayoutParams(new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

                View row = buildSettingsBanner(activity);
                wrapper.addView(row, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                wrapper.addView(original, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f));
                content.addView(wrapper);
            }
        });
    }

    private static View buildSettingsBanner(final Activity activity) {
        float d = activity.getResources().getDisplayMetrics().density;
        boolean night = (activity.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;

        LinearLayout outer = new LinearLayout(activity);
        outer.setTag(ROW_TAG);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setBackgroundColor(night ? 0xFF121212 : 0xFFF5F5F5);
        int hPad = (int) (16 * d);
        int topPad = (int) (10 * d);
        int botPad = (int) (6 * d);
        outer.setPadding(hPad, topPad, hPad, botPad);
        outer.setFitsSystemWindows(true);

        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        int cPad = (int) (14 * d);
        card.setPadding(cPad, cPad, cPad, cPad);

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(12 * d);
        bg.setColor(night ? 0xFF1E1E1E : Color.WHITE);
        bg.setStroke((int) (1 * d), night ? 0xFF2B3A35 : 0xFFD9EAE3);
        card.setBackground(bg);

        View dot = new View(activity);
        GradientDrawable dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);
        dotBg.setColor(0xFF10B981);
        dot.setBackground(dotBg);
        int dotSize = (int) (10 * d);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dotSize, dotSize);
        dotLp.rightMargin = (int) (12 * d);
        card.addView(dot, dotLp);

        LinearLayout texts = new LinearLayout(activity);
        texts.setOrientation(LinearLayout.VERTICAL);

        TextView title = new TextView(activity);
        title.setText("PureTok");
        title.setTextSize(15);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setTextColor(night ? Color.WHITE : 0xFF161823);
        texts.addView(title);

        TextView sub = new TextView(activity);
        sub.setText("Приватность, батарея, регион, функции и плагины");
        sub.setTextSize(12);
        sub.setTextColor(night ? 0xFFA0A0A8 : 0xFF6B7280);
        texts.addView(sub);

        card.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView arrow = new TextView(activity);
        arrow.setText("›");
        arrow.setTextSize(20);
        arrow.setTextColor(0xFF10B981);
        card.addView(arrow);

        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                activity.startActivity(new Intent(activity, PureSettingsActivity.class));
            }
        });

        outer.addView(card, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return outer;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws java.io.FileNotFoundException {
        Context ctx = getContext();
        if (ctx == null || uri == null || !"/update.apk".equals(uri.getPath()) || !"r".equals(mode)) {
            throw new SecurityException("Denied: " + uri);
        }
        java.io.File f = Updater.updateFile(ctx);
        if (!f.isFile()) throw new java.io.FileNotFoundException(f.getAbsolutePath());
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
