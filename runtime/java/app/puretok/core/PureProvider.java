package app.puretok.core;

import android.app.Activity;
import android.app.Application;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.lang.reflect.Method;

import app.puretok.ui.PureSettingsActivity;

/**
 * Startup entry point instantiated by Android before Application.onCreate().
 * Adds a non-intrusive PureTok button in the top bar of SettingContainerActivity
 * without altering the host view hierarchy or breaking Compose scrolling.
 */
public final class PureProvider extends ContentProvider {

    private static final String SETTINGS_ACTIVITY = "com.ss.android.ugc.aweme.setting.ui.SettingContainerActivity";
    private static final String ENTRY_TAG = "puretok_settings_entry";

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
                PureSettingsRow.resetDrawn();
                attachSettingsEntry(activity);
            }
        }

        @Override public void onActivityStarted(Activity activity) {}

        @Override
        public void onActivityResumed(Activity activity) {
            PluginManager.setTopActivity(activity);
            ShareGuard.dismissOnActivity(activity);
            String cls = activity.getClass().getName();
            String lower = cls.toLowerCase();
            boolean camera = lower.contains("record") || lower.contains("camera") || lower.contains("shoot");
            SensorGuard.setCameraScreen(camera);
            PluginManager.dispatchActivityResumed(activity);
            Updater.checkOnLaunch(activity);
            if (SETTINGS_ACTIVITY.equals(cls)) {
                attachSettingsEntry(activity);
            }
        }

        @Override
        public void onActivityPaused(Activity activity) {
            ShareGuard.dismissOnActivity(activity);
            PluginManager.dispatchActivityPaused(activity);
        }

        @Override public void onActivityStopped(Activity activity) {}
        @Override public void onActivitySaveInstanceState(Activity activity, Bundle outState) {}
        @Override public void onActivityDestroyed(Activity activity) {}
    }

    private static int getStatusBarHeight(Activity activity) {
        if (Build.VERSION.SDK_INT >= 23) {
            try {
                WindowInsets insets = activity.getWindow().getDecorView().getRootWindowInsets();
                if (insets != null) {
                    int top = insets.getSystemWindowInsetTop();
                    if (top > 0) return top;
                }
            } catch (Throwable ignored) {}
        }
        int resId = activity.getResources().getIdentifier("status_bar_height", "dimen", "android");
        if (resId > 0) {
            int h = activity.getResources().getDimensionPixelSize(resId);
            if (h > 0) return h;
        }
        return (int) (28 * activity.getResources().getDisplayMetrics().density);
    }

    private static void attachSettingsEntry(final Activity activity) {
        final View decor = activity.getWindow().getDecorView();
        if (decor.findViewWithTag(ENTRY_TAG) != null) return;

        decor.post(new Runnable() {
            @Override
            public void run() {
                ViewGroup content = activity.findViewById(android.R.id.content);
                if (content == null || content.findViewWithTag(ENTRY_TAG) != null) return;

                float d = activity.getResources().getDisplayMetrics().density;
                boolean night = (activity.getResources().getConfiguration().uiMode
                        & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;

                TextView btn = new TextView(activity);
                btn.setTag(ENTRY_TAG);
                btn.setText("PureTok  ›");
                btn.setTextSize(14);
                btn.setTypeface(null, android.graphics.Typeface.BOLD);
                btn.setTextColor(night ? 0xFFF2F2F7 : 0xFF161823);

                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(16 * d);
                bg.setColor(night ? 0xFF262629 : 0xFFFFFFFF);
                btn.setBackground(bg);
                btn.setPadding((int) (14 * d), (int) (7 * d), (int) (12 * d), (int) (7 * d));
                if (Build.VERSION.SDK_INT >= 21) {
                    btn.setElevation(2 * d);
                }

                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.gravity = Gravity.TOP | Gravity.END;
                lp.topMargin = getStatusBarHeight(activity) + (int) (10 * d);
                lp.rightMargin = (int) (16 * d);

                btn.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        activity.startActivity(new Intent(activity, PureSettingsActivity.class));
                    }
                });

                // Add as overlay child without touching TikTok's root ComposeView or scroll state
                content.addView(btn, lp);
                updateEntryVisibility(activity, content, btn);
                content.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
                    @Override
                    public void onGlobalLayout() {
                        updateEntryVisibility(activity, content, btn);
                    }
                });
            }
        });
    }

    private static void updateEntryVisibility(Activity activity, ViewGroup content, View btn) {
        int vis = (!PureSettingsRow.isDrawn()
                && (hasRootSettingsTitle(content) || isComposeRootSettings(activity, content)))
                ? View.VISIBLE : View.GONE;
        if (btn.getVisibility() != vis) {
            btn.setVisibility(vis);
        }
    }

    private static boolean hasRootSettingsTitle(View v) {
        if (v instanceof TextView && !(ENTRY_TAG.equals(v.getTag()))) {
            if (v.getVisibility() == View.VISIBLE && isRootTitleText(((TextView) v).getText())) {
                return true;
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                if (hasRootSettingsTitle(vg.getChildAt(i))) return true;
            }
        }
        return false;
    }

    /**
     * Legacy XML screens expose the root title as a TextView; TikTok 48.1.3+ renders root
     * Settings in ComposeView inside SettingContainerActivity (sub-pages open TikTokHostActivity).
     */
    private static boolean isComposeRootSettings(Activity activity, ViewGroup content) {
        View compose = findComposeView(content);
        if (compose == null) return false;
        try {
            Class<?> fmCls = Class.forName("androidx.fragment.app.FragmentManager");
            Method findFrag = fmCls.getMethod("findFragment", View.class);
            Object frag = findFrag.invoke(null, compose);
            if (frag != null) {
                Object tagObj = frag.getClass().getMethod("getTag").invoke(frag);
                if (tagObj != null) {
                    String tag = tagObj.toString();
                    if (!tag.isEmpty() && !tag.endsWith("-ROOT")) return false;
                }
            }
        } catch (Throwable ignored) {}
        return true;
    }

    private static View findComposeView(View v) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v.getClass().getName().contains("ComposeView")) return v;
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View found = findComposeView(vg.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private static boolean isRootTitleText(CharSequence cs) {
        if (cs == null) return false;
        String s = cs.toString().trim();
        return "Настройки и конфиденциальность".equals(s)
                || "Settings and privacy".equals(s)
                || "Параметры и конфиденциальность".equals(s);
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
