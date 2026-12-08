package app.puretok.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

import app.puretok.core.BuildInfo;
import app.puretok.core.Diary;
import app.puretok.core.PluginManager;
import app.puretok.core.PureConfig;
import app.puretok.core.Updater;

/**
 * Native PureTok settings & DEX plugin manager opened from TikTok's Settings screen.
 */
public final class PureSettingsActivity extends Activity {

    private static final int REQ_PICK_PLUGIN = 4813;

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
        scroll.setBackgroundColor(night ? 0xFF0E0F10 : 0xFFF5F5F7);
        scroll.setFitsSystemWindows(true);

        rootList = new LinearLayout(this);
        rootList.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        rootList.setPadding(pad, dp(14), pad, dp(28));
        scroll.addView(rootList, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);
        render();
    }

    private void render() {
        rootList.removeAllViews();

        // Header
        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.setPadding(0, dp(4), 0, dp(14));

        TextView back = new TextView(this);
        back.setText("←");
        back.setTextSize(22);
        back.setTextColor(textPrimary());
        back.setPadding(0, 0, dp(14), 0);
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        hdr.addView(back);

        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(this);
        title.setText("PureTok");
        title.setTextSize(20);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setTextColor(textPrimary());
        titleBox.addView(title);

        TextView ver = new TextView(this);
        ver.setText("v" + BuildInfo.VERSION_NAME + " • База " + BuildInfo.BASE_TIKTOK + " • GPL-3.0");
        ver.setTextSize(12);
        ver.setTextColor(0xFF10B981);
        titleBox.addView(ver);

        hdr.addView(titleBox);
        rootList.addView(hdr);

        // 1. Privacy & Telemetry
        addSection("Приватность и датчики");
        LinearLayout privCard = addCard();
        addToggle(privCard, "Вырезать телеметрию",
                "Глушит AppLog, BDTracker, AppsFlyer и SDKMonitor",
                PureConfig.KEY_TELEMETRY, PureConfig.isTelemetryBlocked());
        addToggle(privCard, "Блокировать датчики (акселерометр)",
                "Запрещает чтение акселерометра, гироскопа, магнитометра и шагомера",
                PureConfig.KEY_SENSORS, PureConfig.isSensorsBlocked());
        addToggle(privCard, "Разрешать датчики в камере",
                "Оставляет сенсоры только для экранов съёмки и AR-масок",
                PureConfig.KEY_SENSORS_CAMERA, PureConfig.isSensorsAllowedInCamera());

        // 2. Power efficiency
        addSection("Энергоэффективность");
        LinearLayout powerCard = addCard();
        addToggle(powerCard, "Энергосберегающий режим",
                "Ограничивает WakeLock, фоновые задачи и агрессивный префетч",
                PureConfig.KEY_POWER_SAVER, PureConfig.isPowerSaver());

        // 3. Region spoofing
        addSection("Регион (имитация SIM/сети)");
        LinearLayout regCard = addCard();
        addToggle(regCard, "Подменять регион",
                "Перехватывает TelephonyManager/SubscriptionManager без смены языка",
                PureConfig.KEY_REGION_ON, PureConfig.isRegionSpoof());
        addRow(regCard, "Выбранная страна: " + PureConfig.regionIso().toUpperCase(),
                PureConfig.regionCarrier() + " (" + PureConfig.regionMccMnc() + ")",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { showRegionPicker(); }
                });

        // 4. Unlocked features & Feed
        addSection("Функции и лента");
        LinearLayout featCard = addCard();
        addToggle(featCard, "Разблокировать скрытые функции",
                "Опросы в комментариях, голосовые, баннеры профиля, мультифото, PiP",
                PureConfig.KEY_UNLOCK_FEATURES, PureConfig.isUnlockFeatures());
        addToggle(featCard, "Результаты опросов без голосования",
                "Показывать статистику опросов в комментариях сразу",
                PureConfig.KEY_POLL_PEEK, PureConfig.isPollPeek());
        addToggle(featCard, "Убрать рекламу в ленте и сплеш",
                "Фильтрует рекламные Aweme и отключает сплеш-эксперименты",
                PureConfig.KEY_REMOVE_ADS, PureConfig.isRemoveAds());
        addToggle(featCard, "Скачивание видео без водяного знака",
                "Подменяет download URL на версию без логотипа",
                PureConfig.KEY_NO_WATERMARK, PureConfig.isNoWatermark());

        // 5. DEX Plugins
        addSection("DEX-плагины");
        LinearLayout plugCard = addCard();
        addRow(plugCard, "Установить плагин (.ptp / .zip)",
                "ZIP с manifest.json и classes.dex — без Android Studio",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { openPluginPicker(); }
                });

        List<PluginManager.PluginInfo> plugins = PluginManager.list();
        if (plugins.isEmpty()) {
            addInfoRow(plugCard, "Нет установленных плагинов",
                    "Установите .ptp пакет или создайте свой по ИИ-скиллу");
        } else {
            for (final PluginManager.PluginInfo p : plugins) {
                addPluginRow(plugCard, p);
            }
        }

        List<PluginManager.SettingsAction> actions = PluginManager.actions();
        if (!actions.isEmpty()) {
            addSection("Действия плагинов");
            LinearLayout actCard = addCard();
            for (final PluginManager.SettingsAction act : actions) {
                addRow(actCard, act.title + " (" + act.pluginName + ")",
                        act.subtitle == null ? "" : act.subtitle,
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

        // 6. Updates (only on app entry or manual check, zero background services)
        addSection("Обновления");
        LinearLayout updCard = addCard();
        addToggle(updCard, "Проверять при входе в приложение",
                "Один запрос при открытии, без фоновых служб и таймеров",
                PureConfig.KEY_AUTO_UPDATE, PureConfig.isAutoUpdateOnLaunch());
        addRow(updCard, "Проверить обновления",
                "Текущая версия: " + BuildInfo.VERSION_NAME + " (GitHub Releases)",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { Updater.checkManual(PureSettingsActivity.this); }
                });

        // 7. Diagnostics
        addSection("Диагностика");
        LinearLayout diagCard = addCard();
        addRow(diagCard, "Журнал PureTok",
                "Посмотреть или скопировать диагностику в буфер",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { showDiaryDialog(); }
                });
    }

    private void showRegionPicker() {
        final String[][] list = PureConfig.REGIONS;
        String[] labels = new String[list.length];
        for (int i = 0; i < list.length; i++) {
            labels[i] = list[i][3] + " (" + list[i][0] + " / " + list[i][2] + ")";
        }
        new AlertDialog.Builder(this)
                .setTitle("Выберите регион")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        PureConfig.setRegion(list[which][0], list[which][1], list[which][2]);
                        render();
                        Toast.makeText(PureSettingsActivity.this,
                                "Регион: " + list[which][3] + " (перезапустите для обновления ленты)",
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void showDiaryDialog() {
        final String dump = Diary.dump();
        new AlertDialog.Builder(this)
                .setTitle("Журнал PureTok")
                .setMessage(dump.isEmpty() ? "Записей пока нет" : dump)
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

    private void openPluginPicker() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        startActivityForResult(i, REQ_PICK_PLUGIN);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_PLUGIN && resultCode == RESULT_OK && data != null) {
            Uri uri = data.getData();
            if (uri != null) {
                try {
                    PluginManager.PluginInfo p = PluginManager.installFromUri(this, uri);
                    Toast.makeText(this, "Установлен: " + p.name + " (включите тумблер)", Toast.LENGTH_LONG).show();
                    render();
                } catch (Throwable e) {
                    Diary.log("Plugins", "Install failed: " + e);
                    Toast.makeText(this, "Ошибка установки: " + e.getMessage(), Toast.LENGTH_LONG).show();
                }
            }
        }
    }

    // ---- UI Helpers ----

    private int dp(int v) { return (int) (v * density + 0.5f); }
    private int textPrimary() { return night ? Color.WHITE : 0xFF161823; }
    private int textSecondary() { return night ? 0xFFA0A0A8 : 0xFF6B7280; }

    private void addSection(String title) {
        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextSize(13);
        tv.setTypeface(null, android.graphics.Typeface.BOLD);
        tv.setTextColor(0xFF10B981);
        tv.setPadding(dp(4), dp(14), dp(4), dp(6));
        rootList.addView(tv);
    }

    private LinearLayout addCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(12));
        bg.setColor(night ? 0xFF1A1B1E : Color.WHITE);
        card.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rootList.addView(card, lp);
        return card;
    }

    private void addToggle(LinearLayout parent, String title, String sub, final String prefKey, boolean initial) {
        LinearLayout row = makeRow(parent);
        LinearLayout texts = makeTextCol(row, title, sub);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Switch sw = new Switch(this);
        sw.setChecked(initial);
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
        String sub = "v" + p.version + " • " + p.author
                + (p.description.isEmpty() ? "" : "\n" + p.description)
                + (p.error == null ? "" : "\nОшибка: " + p.error);
        LinearLayout texts = makeTextCol(row, p.name, sub);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Switch sw = new Switch(this);
        sw.setChecked(p.enabled);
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

    private void addRow(LinearLayout parent, String title, String sub, View.OnClickListener click) {
        LinearLayout row = makeRow(parent);
        LinearLayout texts = makeTextCol(row, title, sub);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView arrow = new TextView(this);
        arrow.setText("›");
        arrow.setTextSize(20);
        arrow.setTextColor(textSecondary());
        row.addView(arrow);
        row.setOnClickListener(click);
    }

    private void addInfoRow(LinearLayout parent, String title, String sub) {
        LinearLayout row = makeRow(parent);
        row.addView(makeTextCol(row, title, sub),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private LinearLayout makeRow(LinearLayout parent) {
        if (parent.getChildCount() > 0) {
            View div = new View(this);
            div.setBackgroundColor(night ? 0xFF2A2C30 : 0xFFEEEEF0);
            parent.addView(div, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
        }
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(12), dp(14), dp(12));
        parent.addView(row);
        return row;
    }

    private LinearLayout makeTextCol(LinearLayout row, String title, String sub) {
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
            col.addView(s);
        }
        return col;
    }
}
