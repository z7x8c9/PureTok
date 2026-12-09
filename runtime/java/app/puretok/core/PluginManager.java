package app.puretok.core;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import app.puretok.plugin.PluginContext;
import app.puretok.plugin.PurePlugin;
import dalvik.system.DexClassLoader;

/**
 * Loads and manages user-written DEX plugins (.ptp / .zip with manifest.json + classes.dex).
 */
public final class PluginManager {

    private static final String PREFS = "puretok_plugins";
    private static final int MAX_MANIFEST_BYTES = 64 * 1024;
    private static final int MAX_DEX_BYTES = 16 * 1024 * 1024;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService BG = Executors.newCachedThreadPool();

    public static final class PluginInfo {
        public final String id;
        public final String name;
        public final String version;
        public final String author;
        public final String description;
        public final String entry;
        public final int minApi;
        public final File dir;
        public boolean enabled;
        public String error;
        public PurePlugin instance;

        PluginInfo(String id, String name, String version, String author, String description,
                   String entry, int minApi, File dir, boolean enabled) {
            this.id = id;
            this.name = name;
            this.version = version;
            this.author = author;
            this.description = description;
            this.entry = entry;
            this.minApi = minApi;
            this.dir = dir;
            this.enabled = enabled;
        }
    }

    public static final class SettingsAction {
        public final String pluginName;
        public final String title;
        public final String subtitle;
        public final Runnable action;

        SettingsAction(String pluginName, String title, String subtitle, Runnable action) {
            this.pluginName = pluginName;
            this.title = title;
            this.subtitle = subtitle;
            this.action = action;
        }
    }

    private static final CopyOnWriteArrayList<PluginInfo> PLUGINS = new CopyOnWriteArrayList<PluginInfo>();
    private static final CopyOnWriteArrayList<SettingsAction> ACTIONS = new CopyOnWriteArrayList<SettingsAction>();
    private static volatile WeakReference<Activity> topActivity = new WeakReference<Activity>(null);

    private PluginManager() {}

    static void setTopActivity(Activity activity) {
        topActivity = new WeakReference<Activity>(activity);
    }

    static Activity topActivityRef() {
        return topActivity.get();
    }

    public static void init(Context context) {
        if (context == null) return;
        PLUGINS.clear();
        ACTIONS.clear();
        File root = pluginsRoot(context);
        File[] dirs = root.listFiles();
        if (dirs == null) return;

        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        List<PluginInfo> found = new ArrayList<PluginInfo>();
        for (File dir : dirs) {
            if (!dir.isDirectory()) continue;
            PluginInfo info = readManifestDir(dir, prefs);
            if (info != null) found.add(info);
        }
        Collections.sort(found, new Comparator<PluginInfo>() {
            @Override
            public int compare(PluginInfo a, PluginInfo b) {
                return a.name.compareToIgnoreCase(b.name);
            }
        });
        PLUGINS.addAll(found);
        for (PluginInfo p : PLUGINS) {
            if (p.enabled) startPlugin(context, p);
        }
    }

    private static File pluginsRoot(Context context) {
        File dir = new File(context.getFilesDir(), "puretok-plugins");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    private static PluginInfo readManifestDir(File dir, SharedPreferences prefs) {
        File manifestFile = new File(dir, "manifest.json");
        File dexFile = new File(dir, "classes.dex");
        if (!manifestFile.isFile() || !dexFile.isFile()) return null;
        try {
            byte[] raw = readFileBytes(manifestFile, MAX_MANIFEST_BYTES);
            JSONObject j = new JSONObject(new String(raw, "UTF-8"));
            String id = sanitizeId(j.getString("id"));
            String name = j.getString("name");
            String version = j.optString("version", "1.0");
            String author = j.optString("author", "unknown");
            String desc = j.optString("description", "");
            String entry = j.getString("entry");
            int minApi = j.optInt("min_api", 1);
            boolean enabled = prefs.getBoolean("on:" + id, false);
            return new PluginInfo(id, name, version, author, desc, entry, minApi, dir, enabled);
        } catch (Throwable e) {
            Diary.log("Plugins", "Bad manifest in " + dir.getName() + ": " + e.getMessage());
            return null;
        }
    }

    private static void startPlugin(final Context context, final PluginInfo info) {
        if (info.instance != null) return;
        if (info.minApi > PurePlugin.API_VERSION) {
            info.error = "Requires API " + info.minApi + " (current " + PurePlugin.API_VERSION + ")";
            Diary.log("Plugins", info.id + ": " + info.error);
            return;
        }
        try {
            File dex = new File(info.dir, "classes.dex");
            dex.setReadOnly();
            File optDir = new File(info.dir, "odex");
            if (!optDir.exists()) optDir.mkdirs();
            DexClassLoader loader = new DexClassLoader(
                    dex.getAbsolutePath(),
                    optDir.getAbsolutePath(),
                    null,
                    PluginManager.class.getClassLoader()
            );
            Class<?> cls = loader.loadClass(info.entry);
            Object obj = cls.getDeclaredConstructor().newInstance();
            if (!(obj instanceof PurePlugin)) {
                throw new IllegalStateException("Entry class must extend PurePlugin");
            }
            final PurePlugin plugin = (PurePlugin) obj;
            plugin.attachContext(new PluginContext() {
                @Override
                public Context context() {
                    return context.getApplicationContext();
                }

                @Override
                public String id() {
                    return info.id;
                }

                @Override
                public File folder() {
                    return info.dir;
                }

                @Override
                public SharedPreferences prefs() {
                    return context.getSharedPreferences("puretok_plugin_" + info.id, Context.MODE_PRIVATE);
                }

                @Override
                public void log(String message) {
                    Diary.log("Plugin:" + info.id, message);
                }

                @Override
                public void toast(final String message) {
                    MAIN.post(new Runnable() {
                        @Override
                        public void run() {
                            Toast.makeText(context.getApplicationContext(), message, Toast.LENGTH_SHORT).show();
                        }
                    });
                }

                @Override
                public void showDialog(final String title, final String message) {
                    MAIN.post(new Runnable() {
                        @Override
                        public void run() {
                            Activity a = topActivity.get();
                            if (a != null && !a.isFinishing()) {
                                new AlertDialog.Builder(a)
                                        .setTitle(title)
                                        .setMessage(message)
                                        .setPositiveButton("OK", null)
                                        .show();
                            }
                        }
                    });
                }

                @Override
                public void addSettingsAction(String title, String subtitle, Runnable action) {
                    ACTIONS.add(new SettingsAction(info.name, title, subtitle, action));
                }

                @Override
                public void runBackground(final String taskName, final Runnable task) {
                    BG.execute(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                task.run();
                            } catch (Throwable t) {
                                Diary.log("Plugin:" + info.id, "bg " + taskName + " failed: " + t);
                            }
                        }
                    });
                }

                @Override
                public Activity currentActivity() {
                    return topActivity.get();
                }
            });
            info.instance = plugin;
            info.error = null;
            plugin.onStart(context.getApplicationContext());
            Diary.log("Plugins", "Loaded " + info.id + " v" + info.version);
        } catch (Throwable t) {
            info.instance = null;
            info.error = t.toString();
            Diary.log("Plugins", "Load failed " + info.id + ": " + t);
        }
    }

    public static List<PluginInfo> list() {
        return new ArrayList<PluginInfo>(PLUGINS);
    }

    public static List<SettingsAction> actions() {
        return new ArrayList<SettingsAction>(ACTIONS);
    }

    public static void setEnabled(Context context, PluginInfo info, boolean enabled) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean("on:" + info.id, enabled).apply();
        info.enabled = enabled;
        if (enabled) {
            startPlugin(context, info);
        } else {
            PurePlugin inst = info.instance;
            info.instance = null;
            if (inst != null) {
                try {
                    inst.onStop();
                } catch (Throwable ignored) {}
            }
            for (int i = ACTIONS.size() - 1; i >= 0; i--) {
                if (ACTIONS.get(i).pluginName.equals(info.name)) {
                    ACTIONS.remove(i);
                }
            }
        }
    }

    public static void remove(Context context, PluginInfo info) {
        setEnabled(context, info, false);
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().remove("on:" + info.id).apply();
        deleteRecursive(info.dir);
        PLUGINS.remove(info);
    }

    public static PluginInfo installFromUri(Context context, Uri uri) throws Exception {
        byte[] manifestBytes = null;
        byte[] dexBytes = null;
        byte[] iconBytes = null;
        InputStream in = context.getContentResolver().openInputStream(uri);
        if (in == null) throw new IllegalStateException("Cannot open plugin file");
        try {
            ZipInputStream zin = new ZipInputStream(in);
            ZipEntry entry;
            while ((entry = zin.getNextEntry()) != null) {
                String name = entry.getName();
                if (entry.isDirectory() || name.contains("/") || name.contains("\\") || name.contains("..")) {
                    throw new IllegalArgumentException("Nested paths not allowed: " + name);
                }
                if ("manifest.json".equals(name)) {
                    manifestBytes = readStreamBounded(zin, MAX_MANIFEST_BYTES);
                } else if ("classes.dex".equals(name)) {
                    dexBytes = readStreamBounded(zin, MAX_DEX_BYTES);
                } else if ("icon.png".equals(name)) {
                    iconBytes = readStreamBounded(zin, 1024 * 1024);
                } else {
                    throw new IllegalArgumentException("Unexpected file in plugin: " + name);
                }
            }
        } finally {
            in.close();
        }
        if (manifestBytes == null || dexBytes == null) {
            throw new IllegalArgumentException("Plugin must contain manifest.json and classes.dex");
        }
        JSONObject j = new JSONObject(new String(manifestBytes, "UTF-8"));
        String id = sanitizeId(j.getString("id"));
        j.getString("name");
        j.getString("entry");

        File targetDir = new File(pluginsRoot(context), id);
        if (targetDir.exists()) deleteRecursive(targetDir);
        targetDir.mkdirs();

        writeBytes(new File(targetDir, "manifest.json"), manifestBytes);
        writeBytes(new File(targetDir, "classes.dex"), dexBytes);
        if (iconBytes != null) writeBytes(new File(targetDir, "icon.png"), iconBytes);

        init(context);
        for (PluginInfo p : PLUGINS) {
            if (p.id.equals(id)) return p;
        }
        throw new IllegalStateException("Installed plugin missing after reload");
    }

    // ---- Dispatchers ----

    private static void failPlugin(PluginInfo p, Throwable t) {
        Diary.log("Plugin:" + p.id, "Crashed & disabled: " + t);
        p.error = t.toString();
        p.instance = null;
    }

    static void dispatchActivityCreated(Activity a) {
        for (PluginInfo p : PLUGINS) {
            PurePlugin inst = p.instance;
            if (inst == null) continue;
            try { inst.onActivityCreated(a); } catch (Throwable t) { failPlugin(p, t); }
        }
    }

    static void dispatchActivityResumed(Activity a) {
        for (PluginInfo p : PLUGINS) {
            PurePlugin inst = p.instance;
            if (inst == null) continue;
            try {
                inst.onActivityResumed(a);
                inst.onScreen(a, a.getClass().getName());
            } catch (Throwable t) { failPlugin(p, t); }
        }
    }

    static void dispatchActivityPaused(Activity a) {
        for (PluginInfo p : PLUGINS) {
            PurePlugin inst = p.instance;
            if (inst == null) continue;
            try { inst.onActivityPaused(a); } catch (Throwable t) { failPlugin(p, t); }
        }
    }

    static String dispatchRegion(String key, String value) {
        String cur = value;
        for (PluginInfo p : PLUGINS) {
            PurePlugin inst = p.instance;
            if (inst == null) continue;
            try { cur = inst.onRegion(key, cur); } catch (Throwable t) { failPlugin(p, t); }
        }
        return cur;
    }

    static boolean dispatchSensorRequest(int sensorType, String method) {
        for (PluginInfo p : PLUGINS) {
            PurePlugin inst = p.instance;
            if (inst == null) continue;
            try {
                if (!inst.onSensorRequest(sensorType, method)) return false;
            } catch (Throwable t) { failPlugin(p, t); }
        }
        return true;
    }

    static boolean dispatchTelemetry(String source, String eventName) {
        for (PluginInfo p : PLUGINS) {
            PurePlugin inst = p.instance;
            if (inst == null) continue;
            try {
                if (!inst.onTelemetryEvent(source, eventName)) return false;
            } catch (Throwable t) { failPlugin(p, t); }
        }
        return true;
    }

    static Object dispatchExperiment(String key, Object current) {
        for (PluginInfo p : PLUGINS) {
            PurePlugin inst = p.instance;
            if (inst == null) continue;
            try {
                Object v = inst.onExperiment(key, current);
                if (v != null) return v;
            } catch (Throwable t) { failPlugin(p, t); }
        }
        return null;
    }

    static List<?> dispatchFeed(List<?> items) {
        List<?> cur = items;
        for (PluginInfo p : PLUGINS) {
            PurePlugin inst = p.instance;
            if (inst == null) continue;
            try {
                List<?> res = inst.onFeed(cur);
                if (res != null) cur = res;
            } catch (Throwable t) { failPlugin(p, t); }
        }
        return cur;
    }

    // ---- Utils ----

    private static String sanitizeId(String raw) {
        String s = raw.replaceAll("[^A-Za-z0-9._-]", "_");
        if (s.isEmpty() || ".".equals(s) || "..".equals(s)) {
            throw new IllegalArgumentException("Invalid plugin id");
        }
        return s;
    }

    private static byte[] readFileBytes(File f, int limit) throws Exception {
        InputStream in = new java.io.FileInputStream(f);
        try { return readStreamBounded(in, limit); } finally { in.close(); }
    }

    private static byte[] readStreamBounded(InputStream in, int limit) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int total = 0;
        int n;
        while ((n = in.read(buf)) != -1) {
            total += n;
            if (total > limit) throw new IllegalStateException("Entry exceeds size limit");
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    private static void writeBytes(File f, byte[] data) throws Exception {
        FileOutputStream fos = new FileOutputStream(f);
        try { fos.write(data); } finally { fos.close(); }
    }

    private static void deleteRecursive(File f) {
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children != null) {
                for (File c : children) deleteRecursive(c);
            }
        }
        f.delete();
    }
}
