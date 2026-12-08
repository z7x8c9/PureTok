package app.puretok.plugin;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;

/**
 * Runtime context passed to every PureTok DEX plugin.
 */
public interface PluginContext {
    Context context();

    String id();

    File folder();

    SharedPreferences prefs();

    void log(String message);

    void toast(String message);

    void showDialog(String title, String message);

    void addSettingsAction(String title, String subtitle, Runnable action);

    void runBackground(String taskName, Runnable task);

    Activity currentActivity();
}
