package app.puretok.plugin;

import android.app.Activity;
import android.content.Context;

import java.util.List;

/**
 * Base class for PureTok DEX plugins.
 * Subclasses must have a public no-arg constructor and be referenced in manifest.json "entry".
 */
public abstract class PurePlugin {

    public static final int API_VERSION = 1;

    private PluginContext ctx;

    /** Internal: attached by PureTok PluginManager before onStart. */
    public final void attachContext(PluginContext ctx) {
        this.ctx = ctx;
    }

    protected final PluginContext puretok() {
        return ctx;
    }

    /** Called in PureProvider before Application.onCreate. */
    public void onStart(Context context) {}

    /** Called when plugin is disabled by the user. */
    public void onStop() {}

    public void onActivityCreated(Activity activity) {}

    public void onActivityResumed(Activity activity) {}

    public void onActivityPaused(Activity activity) {}

    public void onScreen(Activity activity, String className) {}

    /** Filter/override region properties: sim_country, network_country, sim_operator, network_operator, etc. */
    public String onRegion(String key, String value) {
        return value;
    }

    /** Return false to block a sensor registration/lookup (e.g. Sensor.TYPE_ACCELEROMETER). */
    public boolean onSensorRequest(int sensorType, String method) {
        return true;
    }

    /** Return false to drop a telemetry/analytics event before it leaves the client. */
    public boolean onTelemetryEvent(String source, String eventName) {
        return true;
    }

    /** Override or inspect an AB/experiment flag. Return null to keep PureTok/TikTok value. */
    public Object onExperiment(String key, Object currentValue) {
        return null;
    }

    /** Inspect or filter feed Aweme items before rendering. */
    public List<?> onFeed(List<?> items) {
        return items;
    }
}
