---
name: puretok-plugin
description: >-
  Create, build, and debug DEX plugins (.ptp) for the PureTok Android mod
  without Android Studio. Use when the user asks to write a PureTok plugin,
  add custom feed/region/sensor/telemetry/experiment hooks, or package a .ptp
  plugin bundle.
---

# PureTok DEX Plugin Creator

PureTok loads user-written DEX plugins (`.ptp` or `.zip`) via `DexClassLoader`
inside the app process without root or Xposed.

## Safety & Architecture Rules

- **No sandbox:** A plugin runs inside the `com.zhiliaoapp.musically` process
  with full access to its context, files, and session. Keep plugins clean,
  lightweight, and power-efficient (avoid busy polling or heavy allocations on
  hot paths).
- **Never bundle SDK classes inside the plugin DEX:** `PurePlugin` and
  `PluginContext` already live in the modded APK. Compiling against `sdk/src`
  and omitting those classes from the plugin `classes.dex` is handled
  automatically by `python -m patcher.plugin`.
- **Android 6+ (`minSdk 23`, Java 8):** Use Java 8 language features only; do
  not use `java.util.Optional`/streams or newer APIs unless guarded by
  `Build.VERSION.SDK_INT`.
- **Do not declare Android manifest components** (`Activity`, `Service`,
  `BroadcastReceiver`): plugins are loaded dynamically after APK installation.
  For UI, use `puretok().addSettingsAction(...)`, `puretok().showDialog(...)`,
  `puretok().toast(...)`, or attach views inside `onScreen(Activity, String)`.

## Required Directory Layout

```text
<plugin-folder>/
├── manifest.json       (required, <= 64 KiB)
├── icon.png            (optional, <= 1 MiB)
└── java/
    └── <package>/<ClassName>.java
```

### `manifest.json` Schema

```json
{
  "id": "author.myplugin",
  "name": "My Plugin",
  "version": "1.0",
  "author": "AuthorName",
  "description": "Short description of what the plugin does.",
  "entry": "author.myplugin.MyPlugin",
  "min_api": 1
}
```

- `id`: unique plugin identifier (`[A-Za-z0-9._-]+`). Updating a plugin keeps
  the same `id`.
- `entry`: fully-qualified public class name extending
  `app.puretok.plugin.PurePlugin` with a public no-argument constructor.
- `min_api`: `1` (matches `PurePlugin.API_VERSION`).

## Plugin API (`app.puretok.plugin.PurePlugin`)

Override only the hooks you need:

| Hook | When called & contract |
|---|---|
| `void onStart(Context context)` | In `PureProvider.onCreate()` before `Application.onCreate()`. Register `addSettingsAction(...)` here. |
| `void onStop()` | When the user toggles the plugin off in PureTok Settings. |
| `void onActivityCreated(Activity)` | Any Activity is created. |
| `void onActivityResumed(Activity)` | Any Activity comes to foreground. |
| `void onActivityPaused(Activity)` | Any Activity pauses. |
| `void onScreen(Activity, String className)` | Activity resumed; `className` is e.g. `com.ss.android.ugc.aweme.main.MainActivity`. |
| `String onRegion(String key, String value)` | Intercepts `sim_country`, `network_country`, `sim_operator`, `network_operator`, `sim_operator_name`, `network_operator_name`. Return `value` to leave untouched. |
| `boolean onSensorRequest(int sensorType, String method)` | Return `false` to block a sensor lookup/listener (hot path — keep O(1), zero allocations). |
| `boolean onTelemetryEvent(String source, String eventName)` | Return `false` to drop an event from `AppLog`, `BDAppLog`, or `AppsFlyer`. |
| `Object onExperiment(String key, Object currentValue)` | Override a TikTok AB/Settings flag. Return `null` to keep default/PureTok value. |
| `List<?> onFeed(List<?> items)` | Filter or reorder feed `Aweme` items before UI binding (inspect via reflection). |

### `PluginContext` (`puretok()`)

- `puretok().context()` — application `Context` (safe to retain).
- `puretok().id()` / `puretok().folder()` / `puretok().prefs()` — plugin ID,
  unpacked read-only folder, and isolated `SharedPreferences`.
- `puretok().log(String)` — appends to PureTok's in-app diagnostic diary.
- `puretok().toast(String)` / `puretok().showDialog(String title, String msg)` —
  main-thread safe UI helpers.
- `puretok().addSettingsAction(String title, String subtitle, Runnable action)` —
  adds a clickable row under **Действия плагинов** inside PureTok Settings.
- `puretok().runBackground(String taskName, Runnable task)` — runs off the main
  thread with crash logging.
- `puretok().currentActivity()` — current top `Activity` or `null`.

## Packaging & Installing

Build the `.ptp` archive from the repository root (`c:\All\Projects\tikmod`):

```powershell
python -m patcher.plugin path/to/plugin-folder
```

This compiles `java/` against `android.jar` and `sdk/src` (omitting SDK classes
from the output DEX), runs `d8 --min-api 23`, and produces `<id>.ptp`.

To install on device:
1. Open **PureTok → Настройки и конфиденциальность → PureTok**.
2. Tap **Установить плагин (.ptp / .zip)** and select the `.ptp` file.
3. Toggle the plugin switch ON (long-press the row to uninstall).
4. Check **Журнал PureTok** at the bottom of PureTok Settings for `puretok().log(...)` output or exceptions.
