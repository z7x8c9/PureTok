package app.puretok.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

import app.puretok.core.BuildInfo;
import app.puretok.core.Diary;
import app.puretok.core.PluginManager;
import app.puretok.core.PureConfig;
import app.puretok.core.Updater;

/**
 * PureTok settings screen styled directly after TikTok's native Settings & Privacy UI.
 */
public final class PureSettingsActivity extends Activity {

    private static final int REQ_PICK_PLUGIN = 4813;
    private static final int REQ_EXPORT_CFG = 4814;
    private static final int REQ_IMPORT_CFG = 4815;

    private LinearLayout rootList;
    private boolean night;
    private float density;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        density = getResources().getDisplayMetrics().density;
        night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(bgScreen());
        scroll.setFitsSystemWindows(true);

        rootList = new LinearLayout(this);
        rootList.setOrientation(LinearLayout.VERTICAL);
        rootList.setPadding(dp(16), dp(8), dp(16), dp(32));
        scroll.addView(rootList, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);
        render();
    }

    private void render() {
        rootList.removeAllViews();

        // Top bar with back arrow (matches TikTok settings header)
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(0, dp(4), 0, dp(10));

        TextView back = new TextView(this);
        back.setText("←");
        back.setTextSize(22);
        back.setTextColor(textPrimary());
        back.setPadding(0, dp(4), dp(16), dp(4));
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        topBar.addView(back);
        rootList.addView(topBar);

        TextView title = new TextView(this);
        title.setText("PureTok");
        title.setTextSize(28);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setTextColor(textPrimary());
        title.setPadding(dp(2), 0, 0, dp(12));
        rootList.addView(title);

        // 1. Privacy & Sensors
        addSection("Приватность и датчики");
        LinearLayout privCard = addCard();
        addToggle(privCard, "Блокировка телеметрии",
                "Отключает AppLog, AppsFlyer, SDKMonitor и домены аналитики",
                PureConfig.KEY_TELEMETRY, PureConfig.isTelemetryBlocked());
        addToggle(privCard, "Блокировка датчиков",
                "Закрывает доступ к акселерометру, гироскопу и магнитометру",
                PureConfig.KEY_SENSORS, PureConfig.isSensorsBlocked());
        addToggle(privCard, "Датчики только в камере",
                "Разрешает сенсоры на экранах съёмки",
                PureConfig.KEY_SENSORS_CAMERA, PureConfig.isSensorsAllowedInCamera());

        // 2. Power
        addSection("Питание");
        LinearLayout powerCard = addCard();
        addToggle(powerCard, "Экономия заряда",
                "Ограничивает WakeLock, фоновые задачи и префетч",
                PureConfig.KEY_POWER_SAVER, PureConfig.isPowerSaver());
        addToggle(powerCard, "Принудительный H.264",
                "Отключает декодирование ByteVC1 для снижения нагрева",
                PureConfig.KEY_FORCE_H264, PureConfig.isForceH264());
        addToggle(powerCard, "Упростить анимации и Lottie",
                "Снижает частоту Lottie и тяжёлых анимаций в ленте",
                PureConfig.KEY_REDUCE_ANIMATIONS, PureConfig.isReduceAnimations());

        // 3. Region
        addSection("Регион");
        LinearLayout regCard = addCard();
        addToggle(regCard, "Подмена региона",
                "Меняет SIM и оператора без смены языка",
                PureConfig.KEY_REGION_ON, PureConfig.isRegionSpoof());
        addRow(regCard, "Страна",
                PureConfig.regionIso().toUpperCase() + " (" + PureConfig.regionCarrier() + ")",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { showRegionPicker(); }
                });

        // 4. Features
        addSection("Функции и лента");
        LinearLayout featCard = addCard();
        addToggle(featCard, "Скрытые функции",
                "Опросы, голосовые, стикеры и фото в комментариях, новые эмодзи, перемотка",
                PureConfig.KEY_UNLOCK_FEATURES, PureConfig.isUnlockFeatures());
        addToggle(featCard, "Результаты опросов сразу",
                "Показывает проценты в комментариях без голосования",
                PureConfig.KEY_POLL_PEEK, PureConfig.isPollPeek());
        addToggle(featCard, "Чистые ссылки",
                "Удаляет параметры отслеживания при копировании",
                PureConfig.KEY_CLEAN_LINKS, PureConfig.isCleanLinks());
        addToggle(featCard, "Кнопки в меню «Поделиться»",
                "Панель «Чистая ссылка», «Только аудио» и «Статистика»",
                PureConfig.KEY_SHARE_BAR, PureConfig.isShareBar());
        addToggle(featCard, "Скрыть рекламу",
                "Убирает рекламные ролики из ленты и сплеш",
                PureConfig.KEY_REMOVE_ADS, PureConfig.isRemoveAds());
        addToggle(featCard, "Скрыть LIVE в ленте",
                null,
                PureConfig.KEY_HIDE_LIVE, PureConfig.isHideLive());
        addToggle(featCard, "Скрыть товары и Shop",
                null,
                PureConfig.KEY_HIDE_SHOP, PureConfig.isHideShop());
        int swCount = PureConfig.stopWords().length;
        addRow(featCard, "Стоп-слова в ленте",
                swCount == 0 ? "Нет" : String.valueOf(swCount),
                new View.OnClickListener() {
                    @Override public void onClick(View v) { showStopWordsDialog(); }
                });
        addToggle(featCard, "Скачивание без водяного знака",
                null,
                PureConfig.KEY_NO_WATERMARK, PureConfig.isNoWatermark());

        // 5. Plugins
        addSection("Плагины");
        LinearLayout plugCard = addCard();
        addRow(plugCard, "Установить плагин",
                ".ptp или .zip",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { openPluginPicker(); }
                });

        List<PluginManager.PluginInfo> plugins = PluginManager.list();
        for (final PluginManager.PluginInfo p : plugins) {
            addPluginRow(plugCard, p);
        }

        List<PluginManager.SettingsAction> actions = PluginManager.actions();
        if (!actions.isEmpty()) {
            addSection("Действия плагинов");
            LinearLayout actCard = addCard();
            for (final PluginManager.SettingsAction act : actions) {
                addRow(actCard, act.title,
                        act.pluginName + (act.subtitle == null || act.subtitle.isEmpty() ? "" : ": " + act.subtitle),
                        new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                try {
                                    act.action.run();
                                } catch (Throwable t) {
                                    Diary.log("Action", "Failed: " + t);
                                }
                            }
                        });
            }
        }

        // 6. Updates
        addSection("Обновления");
        LinearLayout updCard = addCard();
        addToggle(updCard, "Проверять при запуске",
                "Один запрос при входе, без фоновой службы",
                PureConfig.KEY_AUTO_UPDATE, PureConfig.isAutoUpdateOnLaunch());
        addRow(updCard, "Проверить сейчас",
                "Версия " + BuildInfo.VERSION_NAME + " (TikTok " + BuildInfo.BASE_TIKTOK + ")",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { Updater.checkManual(PureSettingsActivity.this); }
                });

        // 7. Backup & Diagnostics
        addSection("Резервная копия и журнал");
        LinearLayout diagCard = addCard();
        addRow(diagCard, "Экспорт настроек",
                "JSON",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { exportSettings(); }
                });
        addRow(diagCard, "Импорт настроек",
                "JSON",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { importSettings(); }
                });
        addRow(diagCard, "Открыть лог PureTok",
                null,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { showDiaryDialog(); }
                });
    }

    private void showRegionPicker() {
        final String[][] list = PureConfig.REGIONS;
        String[] labels = new String[list.length];
        for (int i = 0; i < list.length; i++) {
            labels[i] = list[i][3] + " (" + list[i][0] + ")";
        }
        new AlertDialog.Builder(this)
                .setTitle("Регион")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        PureConfig.setRegion(list[which][0], list[which][1], list[which][2]);
                        render();
                        Toast.makeText(PureSettingsActivity.this,
                                "Выбрано: " + list[which][3] + ". Перезапустите приложение.",
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void showDiaryDialog() {
        final String dump = Diary.dump();
        new AlertDialog.Builder(this)
                .setTitle("Лог PureTok")
                .setMessage(dump.isEmpty() ? "Записей нет" : dump)
                .setPositiveButton("Копировать", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("PureTok Log", dump));
                        Toast.makeText(PureSettingsActivity.this, "Скопировано", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Закрыть", null)
                .show();
    }

    private void showStopWordsDialog() {
        final EditText input = new EditText(this);
        input.setHint("Слова через запятую или с новой строки");
        input.setText(PureConfig.stopWordsRaw());
        input.setMinLines(2);
        int pad = dp(16);
        input.setPadding(pad, dp(10), pad, dp(10));
        new AlertDialog.Builder(this)
                .setTitle("Стоп-слова в ленте")
                .setView(input)
                .setPositiveButton("Сохранить", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        PureConfig.setStopWords(input.getText().toString());
                        render();
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void exportSettings() {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/json");
        i.putExtra(Intent.EXTRA_TITLE, "puretok-settings.json");
        startActivityForResult(i, REQ_EXPORT_CFG);
    }

    private void importSettings() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        startActivityForResult(i, REQ_IMPORT_CFG);
    }

    private void openPluginPicker() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        startActivityForResult(i, REQ_PICK_PLUGIN);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (requestCode == REQ_PICK_PLUGIN) {
            try {
                PluginManager.PluginInfo p = PluginManager.installFromUri(this, uri);
                Toast.makeText(this, "Установлен: " + p.name, Toast.LENGTH_SHORT).show();
                render();
            } catch (Throwable e) {
                Diary.log("Plugins", "Install failed: " + e);
                Toast.makeText(this, "Ошибка: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        } else if (requestCode == REQ_EXPORT_CFG) {
            try {
                byte[] bytes = PureConfig.exportJson().getBytes("UTF-8");
                OutputStream os = getContentResolver().openOutputStream(uri);
                if (os == null) throw new IllegalStateException("Cannot write file");
                try { os.write(bytes); } finally { os.close(); }
                Toast.makeText(this, "Настройки сохранены", Toast.LENGTH_SHORT).show();
            } catch (Throwable e) {
                Diary.log("Config", "Export failed: " + e);
                Toast.makeText(this, "Ошибка экспорта: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        } else if (requestCode == REQ_IMPORT_CFG) {
            try {
                InputStream in = getContentResolver().openInputStream(uri);
                if (in == null) throw new IllegalStateException("Cannot read file");
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                try {
                    while ((n = in.read(buf)) != -1) {
                        if (bos.size() + n > 65536) throw new IllegalStateException("Файл слишком большой");
                        bos.write(buf, 0, n);
                    }
                } finally { in.close(); }
                int applied = PureConfig.importJson(new String(bos.toByteArray(), "UTF-8"));
                Toast.makeText(this, "Применено параметров: " + applied, Toast.LENGTH_SHORT).show();
                render();
            } catch (Throwable e) {
                Diary.log("Config", "Import failed: " + e);
                Toast.makeText(this, "Ошибка импорта: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        }
    }

    // ---- TikTok-matching theme tokens & layout helpers ----

    private int dp(int v) { return (int) (v * density + 0.5f); }
    private int bgScreen() { return night ? 0xFF000000 : 0xFFF5F5F5; }
    private int bgCard() { return night ? 0xFF161618 : Color.WHITE; }
    private int textPrimary() { return night ? 0xFFF5F5F7 : 0xFF161823; }
    private int textSecondary() { return night ? 0xFF8E8E93 : 0xFF73757C; }

    private void addSection(String title) {
        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextSize(13);
        tv.setTextColor(textSecondary());
        tv.setPadding(dp(4), dp(14), dp(4), dp(6));
        rootList.addView(tv);
    }

    private LinearLayout addCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(12));
        bg.setColor(bgCard());
        card.setBackground(bg);
        card.setPadding(0, dp(4), 0, dp(4));
        rootList.addView(card, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return card;
    }

    private void styleSwitch(Switch sw) {
        if (Build.VERSION.SDK_INT >= 23) {
            int[][] states = new int[][]{
                    new int[]{android.R.attr.state_checked},
                    new int[]{-android.R.attr.state_checked}
            };
            int[] tracks = new int[]{
                    0xFFFE2C55,
                    night ? 0xFF3A3A3C : 0xFFD1D5DB
            };
            sw.setTrackTintList(new ColorStateList(states, tracks));
            sw.setThumbTintList(ColorStateList.valueOf(Color.WHITE));
        }
    }

    private void addToggle(LinearLayout parent, String title, String sub, final String prefKey, boolean initial) {
        LinearLayout row = makeRow(parent);
        row.addView(makeTextCol(title, sub), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Switch sw = new Switch(this);
        sw.setChecked(initial);
        styleSwitch(sw);
        sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                PureConfig.setBool(prefKey, isChecked);
            }
        });
        row.addView(sw);
    }

    private void addPluginRow(LinearLayout parent, final PluginManager.PluginInfo p) {
        LinearLayout row = makeRow(parent);
        String sub = "v" + p.version + ", " + p.author
                + (p.error == null ? "" : " (ошибка: " + p.error + ")");
        row.addView(makeTextCol(p.name, sub), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Switch sw = new Switch(this);
        sw.setChecked(p.enabled);
        styleSwitch(sw);
        sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                PluginManager.setEnabled(PureSettingsActivity.this, p, isChecked);
                render();
            }
        });
        row.addView(sw);

        row.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                new AlertDialog.Builder(PureSettingsActivity.this)
                        .setTitle("Удалить " + p.name + "?")
                        .setPositiveButton("Удалить", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int w) {
                                PluginManager.remove(PureSettingsActivity.this, p);
                                render();
                            }
                        })
                        .setNegativeButton("Отмена", null)
                        .show();
                return true;
            }
        });
    }

    private void addRow(LinearLayout parent, String title, String value, View.OnClickListener click) {
        LinearLayout row = makeRow(parent);
        row.addView(makeTextCol(title, null), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (value != null && !value.isEmpty()) {
            TextView v = new TextView(this);
            v.setText(value);
            v.setTextSize(14);
            v.setTextColor(textSecondary());
            v.setPadding(0, 0, dp(8), 0);
            row.addView(v);
        }
        TextView arrow = new TextView(this);
        arrow.setText("›");
        arrow.setTextSize(19);
        arrow.setTextColor(textSecondary());
        row.addView(arrow);
        row.setOnClickListener(click);
    }

    private LinearLayout makeRow(LinearLayout parent) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(12), dp(16), dp(12));
        parent.addView(row);
        return row;
    }

    private LinearLayout makeTextCol(String title, String sub) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, 0, dp(10), 0);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(15);
        t.setTextColor(textPrimary());
        col.addView(t);
        if (sub != null && !sub.isEmpty()) {
            TextView s = new TextView(this);
            s.setText(sub);
            s.setTextSize(12);
            s.setTextColor(textSecondary());
            s.setPadding(0, dp(2), 0, 0);
            col.addView(s);
        }
        return col;
    }
}
