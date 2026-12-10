package app.puretok.core;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

import app.puretok.ui.PureSettingsActivity;

/**
 * Renders a native "PureTok" row inside TikTok's Compose Settings & Privacy list
 * by reusing TikTok's own cloned cell composable (LX/1KY1;->puretok).
 * Falls back cleanly to PureProvider's top-right pill if anything changes across builds.
 */
public final class PureSettingsRow {

    private static final String CELL_CLS = "X.1KY1";
    private static final String STATE_CLS = "X.0pIb";
    private static final String CLONED_METHOD = "puretok";
    private static final String KEY_TRIED = "native_settings_row_tried";

    private static volatile Object cachedState;
    private static volatile Method cachedCell;
    private static volatile Object kotlinUnit;
    private static volatile boolean broken;
    private static volatile boolean drawn;
    private static volatile boolean counted;

    private PureSettingsRow() {}

    public static void resetDrawn() {
        drawn = false;
    }

    public static boolean isDrawn() {
        return drawn && !broken;
    }

    public static String title() {
        return "PureTok";
    }

    public static Object onClick(final Context context) {
        try {
            Class<?> fn0 = Class.forName("kotlin.jvm.functions.Function0");
            return Proxy.newProxyInstance(fn0.getClassLoader(), new Class<?>[]{fn0}, new InvocationHandler() {
                @Override
                public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
                    if ("invoke".equals(method.getName())) {
                        Context c = context != null ? context : PureConfig.context();
                        if (c != null) {
                            Intent i = new Intent(c, PureSettingsActivity.class);
                            if (!(c instanceof android.app.Activity)) {
                                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            }
                            c.startActivity(i);
                        }
                        return unit();
                    }
                    return null;
                }
            });
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    public static Object again(final Object state, final boolean first, final boolean last, final int changed) {
        try {
            Class<?> fn2 = Class.forName("kotlin.jvm.functions.Function2");
            return Proxy.newProxyInstance(fn2.getClassLoader(), new Class<?>[]{fn2}, new InvocationHandler() {
                @Override
                public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
                    if ("invoke".equals(method.getName()) && args != null && args.length >= 2) {
                        cell().invoke(null, state, Boolean.valueOf(first), Boolean.valueOf(last), args[0], Integer.valueOf(changed | 1));
                        return unit();
                    }
                    return null;
                }
            });
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    public static boolean draw(boolean first, boolean last, Object vm, Object composer) {
        if (broken || composer == null) return first;
        try {
            if (!counted) {
                counted = true;
                if (!mayTry()) {
                    broken = true;
                    return first;
                }
            }
            Object state = state();
            Method cell = cell();
            cell.invoke(null, state, Boolean.valueOf(first), Boolean.FALSE, composer, Integer.valueOf(0));
            if (!drawn) {
                drawn = true;
                Diary.log("UI", "Native Settings row active");
            }
            return false;
        } catch (InvocationTargetException ite) {
            throw new RuntimeException(ite.getCause());
        } catch (Throwable t) {
            broken = true;
            Diary.log("UI", "Native Settings row fallback: " + t.getMessage());
            return first;
        }
    }

    private static boolean mayTry() {
        final SharedPreferences prefs = PureConfig.prefs();
        if (prefs == null) return true;
        if (prefs.getBoolean(KEY_TRIED, false)) return false;
        prefs.edit().putBoolean(KEY_TRIED, true).apply();
        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override
            public void run() {
                prefs.edit().remove(KEY_TRIED).apply();
            }
        }, 1200);
        return true;
    }

    private static Object state() throws Exception {
        Object s = cachedState;
        if (s != null) return s;
        Class<?> cls = Class.forName(STATE_CLS);
        Constructor<?>[] ctors = cls.getDeclaredConstructors();
        if (ctors.length == 0) throw new IllegalStateException("No ctor on " + STATE_CLS);
        Constructor<?> c = ctors[0];
        c.setAccessible(true);
        Class<?>[] pts = c.getParameterTypes();
        Object[] args = new Object[pts.length];
        s = c.newInstance(args);
        cachedState = s;
        return s;
    }

    private static Method cell() throws Exception {
        Method m = cachedCell;
        if (m != null) return m;
        Class<?> cls = Class.forName(CELL_CLS);
        for (Method cand : cls.getDeclaredMethods()) {
            if (CLONED_METHOD.equals(cand.getName())) {
                cand.setAccessible(true);
                cachedCell = cand;
                return cand;
            }
        }
        throw new NoSuchMethodException(CELL_CLS + "." + CLONED_METHOD);
    }

    private static Object unit() {
        Object u = kotlinUnit;
        if (u != null) return u;
        try {
            Class<?> uc = Class.forName("kotlin.Unit");
            Field f = uc.getField("INSTANCE");
            u = f.get(null);
            kotlinUnit = u;
            return u;
        } catch (Throwable ignored) {
            return null;
        }
    }
}
