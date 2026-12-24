package app.puretok.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

import app.puretok.core.BuildInfo;
import app.puretok.core.Diary;
import app.puretok.core.NetGuard;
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

    private static final int ICON_SHIELD = 1;
    private static final int ICON_SENSOR = 2;
    private static final int ICON_WIFI = 3;
    private static final int ICON_BOLT = 4;
    private static final int ICON_GLOBE = 5;
    private static final int ICON_SLIDERS = 6;
    private static final int ICON_LAB = 7;
    private static final int ICON_PLUGIN = 8;
    private static final int ICON_REFRESH = 9;
    private static final int ICON_FILE = 10;
    private static final int ICON_BACK = 11;
    private static final int ICON_CHEVRON = 12;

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

        // Top bar with crisp vector back arrow matching TikTok Settings
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(0, dp(4), 0, dp(6));

        IconView back = new IconView(ICON_BACK, textPrimary(), dp(22));
        back.setPadding(dp(2), dp(8), dp(16), dp(8));
        back.setContentDescription("Назад");
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        topBar.addView(back, new LinearLayout.LayoutParams(dp(40), dp(40)));
        rootList.addView(topBar);

        TextView title = new TextView(this);
        title.setText("PureTok");
        title.setTextSize(28);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setTextColor(textPrimary());
        title.setPadding(dp(2), 0, 0, dp(2));
        rootList.addView(title);

        TextView subTitle = new TextView(this);
        subTitle.setText("v" + BuildInfo.VERSION_NAME + " · TikTok " + BuildInfo.BASE_TIKTOK);
        subTitle.setTextSize(13);
        subTitle.setTextColor(textSecondary());
        subTitle.setPadding(dp(2), 0, 0, dp(10));
        rootList.addView(subTitle);

        // 1. Privacy & Sensors
        addSection("Приватность и датчики");
        LinearLayout privCard = addCard();
        addToggle(privCard, ICON_SHIELD, "Блокировка телеметрии",
                "Отключает AppLog, AppsFlyer, SDKMonitor и аналитику",
                PureConfig.KEY_TELEMETRY, PureConfig.isTelemetryBlocked());
        addRow(privCard, ICON_SHIELD, "Заблокировано запросов",
                String.valueOf(NetGuard.blockedCount()),
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Toast.makeText(PureSettingsActivity.this,
                                "Отклонено запросов за сеанс: " + NetGuard.blockedCount(),
                                Toast.LENGTH_SHORT).show();
                        render();
                    }
                });
        addToggle(privCard, ICON_SENSOR, "Блокировка датчиков",
                "Закрывает доступ к акселерометру, гироскопу и магнитометру",
                PureConfig.KEY_SENSORS, PureConfig.isSensorsBlocked());
        addToggle(privCard, ICON_SENSOR, "Датчики только в камере",
                "Разрешает сенсоры на экранах съёмки",
                PureConfig.KEY_SENSORS_CAMERA, PureConfig.isSensorsAllowedInCamera());

        // 2. Network & Stability
        addSection("Сеть и стабильность");
        LinearLayout netCard = addCard();
        addToggle(netCard, ICON_WIFI, "Исправление загрузки по Wi-Fi",
                "Разрешает fallback Cronet/TTNet и отключает сбои IPv6",
                PureConfig.KEY_WIFI_FIX, PureConfig.isWifiFix());

        // 3. Power
        addSection("Питание");
        LinearLayout powerCard = addCard();
        addToggle(powerCard, ICON_BOLT, "Экономия заряда",
                "Ограничивает WakeLock, фоновые задачи и префетч",
                PureConfig.KEY_POWER_SAVER, PureConfig.isPowerSaver());
        addToggle(powerCard, ICON_BOLT, "Принудительный H.264",
                "Отключает декодирование ByteVC1 для снижения нагрева",
                PureConfig.KEY_FORCE_H264, PureConfig.isForceH264());
        addToggle(powerCard, ICON_BOLT, "Упростить анимации и Lottie",
                "Снижает частоту Lottie и тяжёлых анимаций в ленте",
                PureConfig.KEY_REDUCE_ANIMATIONS, PureConfig.isReduceAnimations());

        // 4. Region
        addSection("Регион");
        LinearLayout regCard = addCard();
        addToggle(regCard, ICON_GLOBE, "Подмена региона",
                "Меняет SIM и оператора без смены языка",
                PureConfig.KEY_REGION_ON, PureConfig.isRegionSpoof());
        addRow(regCard, ICON_GLOBE, "Страна",
                PureConfig.regionIso().toUpperCase() + " (" + PureConfig.regionCarrier() + ")",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { showRegionPicker(); }
                });

        // 5. Features
        addSection("Функции и лента");
        LinearLayout featCard = addCard();
        addToggle(featCard, ICON_SLIDERS, "Скрытые функции",
                "Опросы, голосовые, стикеры и фото в комментариях, новые эмодзи, перемотка",
                PureConfig.KEY_UNLOCK_FEATURES, PureConfig.isUnlockFeatures());
        addToggle(featCard, ICON_SLIDERS, "Результаты опросов сразу",
                "Показывает проценты в комментариях без голосования",
                PureConfig.KEY_POLL_PEEK, PureConfig.isPollPeek());
        addToggle(featCard, ICON_SLIDERS, "Чистые ссылки",
                "Удаляет параметры отслеживания при копировании",
                PureConfig.KEY_CLEAN_LINKS, PureConfig.isCleanLinks());
        addToggle(featCard, ICON_SLIDERS, "Кнопки в меню «Поделиться»",
                "Панель «Чистая ссылка», «Только аудио», «Описание» и «Статистика»",
                PureConfig.KEY_SHARE_BAR, PureConfig.isShareBar());
        addToggle(featCard, ICON_SLIDERS, "Скрыть рекламу",
                "Убирает рекламные ролики из ленты и сплеш",
                PureConfig.KEY_REMOVE_ADS, PureConfig.isRemoveAds());
        addToggle(featCard, ICON_SLIDERS, "Скрыть LIVE в ленте",
                null,
                PureConfig.KEY_HIDE_LIVE, PureConfig.isHideLive());
        addToggle(featCard, ICON_SLIDERS, "Скрыть товары и Shop",
                null,
                PureConfig.KEY_HIDE_SHOP, PureConfig.isHideShop());
        int swCount = PureConfig.stopWords().length;
        addRow(featCard, ICON_SLIDERS, "Стоп-слова в ленте",
                swCount == 0 ? "Нет" : String.valueOf(swCount),
                new View.OnClickListener() {
                    @Override public void onClick(View v) { showStopWordsDialog(); }
                });
        addToggle(featCard, ICON_SLIDERS, "Скачивание без водяного знака",
                null,
                PureConfig.KEY_NO_WATERMARK, PureConfig.isNoWatermark());

        // 6. Experimental TikTok Flags
        addSection("Эксперименты TikTok");
        LinearLayout expCard = addCard();
        addToggle(expCard, ICON_LAB, "Фоновое воспроизведение",
                "Оставляет звук видео при сворачивании приложения",
                PureConfig.KEY_BG_PLAY, PureConfig.isBackgroundPlay());
        addToggle(expCard, ICON_LAB, "Очистка экрана жестом",
                "Включает чистый режим просмотра по щипку двумя пальцами",
                PureConfig.KEY_PINCH_CLEAR, PureConfig.isPinchClear());
        addToggle(expCard, ICON_LAB, "Офлайн-кэш ленты",
                "Сохраняет видео в кэш для просмотра без сети",
                PureConfig.KEY_OFFLINE_MODE, PureConfig.isOfflineMode());
        addToggle(expCard, ICON_LAB, "Выгрузка в макс. качестве",
                "1080p, высокий битрейт, порог ремукса 50 Мбит/с и авто-HD",
                PureConfig.KEY_HD_UPLOAD, PureConfig.isHdUpload());

        // 7. Plugins
        addSection("Плагины");
        LinearLayout plugCard = addCard();
        addRow(plugCard, ICON_PLUGIN, "Установить плагин",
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
                addRow(actCard, ICON_PLUGIN, act.title,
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

        // 8. Updates
        addSection("Обновления");
        LinearLayout updCard = addCard();
        addToggle(updCard, ICON_REFRESH, "Проверять при запуске",
                "Один запрос при входе, без фоновой службы",
                PureConfig.KEY_AUTO_UPDATE, PureConfig.isAutoUpdateOnLaunch());
        addRow(updCard, ICON_REFRESH, "Проверить сейчас",
                "v" + BuildInfo.VERSION_NAME,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { Updater.checkManual(PureSettingsActivity.this); }
                });

        // 9. Backup & Diagnostics
        addSection("Резервная копия и журнал");
        LinearLayout diagCard = addCard();
        addRow(diagCard, ICON_FILE, "Экспорт настроек",
                "JSON",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { exportSettings(); }
                });
        addRow(diagCard, ICON_FILE, "Импорт настроек",
                "JSON",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { importSettings(); }
                });
        addRow(diagCard, ICON_FILE, "Открыть лог PureTok",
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
    private int iconColor() { return night ? 0xFF8E8E93 : 0xFF6B6E75; }
    private int textPrimary() { return night ? 0xFFF5F5F7 : 0xFF161823; }
    private int textSecondary() { return night ? 0xFF8E8E93 : 0xFF73757C; }

    private void addSection(String title) {
        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextSize(13);
        tv.setTypeface(null, android.graphics.Typeface.BOLD);
        tv.setTextColor(textSecondary());
        tv.setPadding(dp(4), dp(16), dp(4), dp(6));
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

    private ToggleView makeToggle(boolean initial) {
        return new ToggleView(initial);
    }

    private void addToggle(LinearLayout parent, int icon, String title, String sub,
                           final String prefKey, boolean initial) {
        final LinearLayout row = makeRow(parent, icon);
        row.addView(makeTextCol(title, sub), new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final ToggleView sw = makeToggle(initial);
        row.addView(sw, new LinearLayout.LayoutParams(dp(46), dp(26)));
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean next = !sw.isChecked();
                sw.setChecked(next);
                PureConfig.setBool(prefKey, next);
            }
        });
    }

    private void addPluginRow(LinearLayout parent, final PluginManager.PluginInfo p) {
        LinearLayout row = makeRow(parent, ICON_PLUGIN);
        String sub = "v" + p.version + ", " + p.author
                + (p.error == null ? "" : " (ошибка: " + p.error + ")");
        row.addView(makeTextCol(p.name, sub), new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final ToggleView sw = makeToggle(p.enabled);
        row.addView(sw, new LinearLayout.LayoutParams(dp(46), dp(26)));
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean next = !sw.isChecked();
                PluginManager.setEnabled(PureSettingsActivity.this, p, next);
                render();
            }
        });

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

    private void addRow(LinearLayout parent, int icon, String title, String value, View.OnClickListener click) {
        LinearLayout row = makeRow(parent, icon);
        row.addView(makeTextCol(title, null), new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (value != null && !value.isEmpty()) {
            TextView v = new TextView(this);
            v.setText(value);
            v.setTextSize(14);
            v.setTextColor(textSecondary());
            v.setPadding(0, 0, dp(6), 0);
            row.addView(v);
        }
        IconView chevron = new IconView(ICON_CHEVRON, textSecondary(), dp(16));
        row.addView(chevron, new LinearLayout.LayoutParams(dp(16), dp(16)));
        row.setOnClickListener(click);
    }

    private LinearLayout makeRow(LinearLayout parent, int icon) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(13), dp(16), dp(13));
        IconView iv = new IconView(icon, iconColor(), dp(20));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(20), dp(20));
        lp.rightMargin = dp(14);
        row.addView(iv, lp);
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

    private final class IconView extends View {
        private final int kind;
        private final int sizePx;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        IconView(int kind, int color, int sizePx) {
            super(PureSettingsActivity.this);
            this.kind = kind;
            this.sizePx = sizePx;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(Math.max(1.5f, sizePx * 0.085f));
            paint.setColor(color);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth();
            float h = getHeight();
            float ox = (w - sizePx) * 0.5f;
            float oy = (h - sizePx) * 0.5f;
            float u = sizePx / 24f;
            path.reset();
            switch (kind) {
                case ICON_BACK:
                    path.moveTo(ox + 19 * u, oy + 12 * u);
                    path.lineTo(ox + 5 * u, oy + 12 * u);
                    path.moveTo(ox + 11 * u, oy + 6 * u);
                    path.lineTo(ox + 5 * u, oy + 12 * u);
                    path.lineTo(ox + 11 * u, oy + 18 * u);
                    break;
                case ICON_CHEVRON:
                    path.moveTo(ox + 9 * u, oy + 6 * u);
                    path.lineTo(ox + 15 * u, oy + 12 * u);
                    path.lineTo(ox + 9 * u, oy + 18 * u);
                    break;
                case ICON_SHIELD:
                    path.moveTo(ox + 12 * u, oy + 3 * u);
                    path.lineTo(ox + 19 * u, oy + 6 * u);
                    path.lineTo(ox + 19 * u, oy + 12 * u);
                    path.quadTo(ox + 19 * u, oy + 17.5f * u, ox + 12 * u, oy + 21 * u);
                    path.quadTo(ox + 5 * u, oy + 17.5f * u, ox + 5 * u, oy + 12 * u);
                    path.lineTo(ox + 5 * u, oy + 6 * u);
                    path.close();
                    break;
                case ICON_SENSOR:
                    path.moveTo(ox + 3 * u, oy + 12 * u);
                    path.lineTo(ox + 7 * u, oy + 12 * u);
                    path.lineTo(ox + 10 * u, oy + 5 * u);
                    path.lineTo(ox + 14 * u, oy + 19 * u);
                    path.lineTo(ox + 17 * u, oy + 12 * u);
                    path.lineTo(ox + 21 * u, oy + 12 * u);
                    break;
                case ICON_WIFI:
                    path.moveTo(ox + 3 * u, oy + 9 * u);
                    path.quadTo(ox + 12 * u, oy + 3 * u, ox + 21 * u, oy + 9 * u);
                    path.moveTo(ox + 6.5f * u, oy + 13 * u);
                    path.quadTo(ox + 12 * u, oy + 9 * u, ox + 17.5f * u, oy + 13 * u);
                    path.moveTo(ox + 10.5f * u, oy + 17 * u);
                    path.quadTo(ox + 12 * u, oy + 15.8f * u, ox + 13.5f * u, oy + 17 * u);
                    c.drawCircle(ox + 12 * u, oy + 19.2f * u, 1.1f * u, paint);
                    break;
                case ICON_BOLT:
                    path.moveTo(ox + 13 * u, oy + 3 * u);
                    path.lineTo(ox + 6 * u, oy + 13 * u);
                    path.lineTo(ox + 12 * u, oy + 13 * u);
                    path.lineTo(ox + 11 * u, oy + 21 * u);
                    path.lineTo(ox + 18 * u, oy + 11 * u);
                    path.lineTo(ox + 12 * u, oy + 11 * u);
                    path.close();
                    break;
                case ICON_GLOBE:
                    c.drawCircle(ox + 12 * u, oy + 12 * u, 8.5f * u, paint);
                    path.moveTo(ox + 3.8f * u, oy + 12 * u);
                    path.lineTo(ox + 20.2f * u, oy + 12 * u);
                    path.moveTo(ox + 12 * u, oy + 3.5f * u);
                    path.quadTo(ox + 16.5f * u, oy + 12 * u, ox + 12 * u, oy + 20.5f * u);
                    path.moveTo(ox + 12 * u, oy + 3.5f * u);
                    path.quadTo(ox + 7.5f * u, oy + 12 * u, ox + 12 * u, oy + 20.5f * u);
                    break;
                case ICON_SLIDERS:
                    path.moveTo(ox + 4 * u, oy + 7 * u);
                    path.lineTo(ox + 20 * u, oy + 7 * u);
                    path.moveTo(ox + 4 * u, oy + 12 * u);
                    path.lineTo(ox + 20 * u, oy + 12 * u);
                    path.moveTo(ox + 4 * u, oy + 17 * u);
                    path.lineTo(ox + 20 * u, oy + 17 * u);
                    c.drawCircle(ox + 9 * u, oy + 7 * u, 1.8f * u, paint);
                    c.drawCircle(ox + 15 * u, oy + 12 * u, 1.8f * u, paint);
                    c.drawCircle(ox + 10 * u, oy + 17 * u, 1.8f * u, paint);
                    break;
                case ICON_LAB:
                    path.moveTo(ox + 9 * u, oy + 4 * u);
                    path.lineTo(ox + 15 * u, oy + 4 * u);
                    path.moveTo(ox + 10 * u, oy + 4 * u);
                    path.lineTo(ox + 10 * u, oy + 10 * u);
                    path.lineTo(ox + 5 * u, oy + 19 * u);
                    path.lineTo(ox + 19 * u, oy + 19 * u);
                    path.lineTo(ox + 14 * u, oy + 10 * u);
                    path.lineTo(ox + 14 * u, oy + 4 * u);
                    break;
                case ICON_PLUGIN:
                    path.addRect(ox + 5 * u, oy + 7 * u, ox + 19 * u, oy + 19 * u, Path.Direction.CW);
                    path.moveTo(ox + 9 * u, oy + 7 * u);
                    path.lineTo(ox + 9 * u, oy + 4.5f * u);
                    path.lineTo(ox + 15 * u, oy + 4.5f * u);
                    path.lineTo(ox + 15 * u, oy + 7 * u);
                    break;
                case ICON_REFRESH:
                    path.moveTo(ox + 19 * u, oy + 11 * u);
                    path.quadTo(ox + 18 * u, oy + 5 * u, ox + 12 * u, oy + 5 * u);
                    path.quadTo(ox + 6 * u, oy + 5 * u, ox + 5 * u, oy + 11 * u);
                    path.moveTo(ox + 5 * u, oy + 13 * u);
                    path.quadTo(ox + 6 * u, oy + 19 * u, ox + 12 * u, oy + 19 * u);
                    path.quadTo(ox + 18 * u, oy + 19 * u, ox + 19 * u, oy + 14 * u);
                    path.moveTo(ox + 16 * u, oy + 11 * u);
                    path.lineTo(ox + 19.5f * u, oy + 11 * u);
                    path.lineTo(ox + 19.5f * u, oy + 7.5f * u);
                    break;
                default:
                    path.moveTo(ox + 6 * u, oy + 4 * u);
                    path.lineTo(ox + 14 * u, oy + 4 * u);
                    path.lineTo(ox + 18 * u, oy + 8 * u);
                    path.lineTo(ox + 18 * u, oy + 20 * u);
                    path.lineTo(ox + 6 * u, oy + 20 * u);
                    path.close();
                    path.moveTo(ox + 9 * u, oy + 13 * u);
                    path.lineTo(ox + 15 * u, oy + 13 * u);
                    path.moveTo(ox + 9 * u, oy + 16.5f * u);
                    path.lineTo(ox + 13 * u, oy + 16.5f * u);
                    break;
            }
            c.drawPath(path, paint);
        }
    }

    private final class ToggleView extends View {
        private boolean checked;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF trackRect = new RectF();

        ToggleView(boolean initial) {
            super(PureSettingsActivity.this);
            this.checked = initial;
        }

        boolean isChecked() { return checked; }

        void setChecked(boolean v) {
            if (checked != v) {
                checked = v;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 0f || h <= 0f) return;
            float r = h * 0.5f;
            trackRect.set(0f, 0f, w, h);
            paint.setColor(checked ? 0xFFFE2C55 : (night ? 0xFF3A3A3E : 0xFFD4D4DC));
            c.drawRoundRect(trackRect, r, r, paint);
            float pad = dp(3);
            float tr = (h - pad * 2f) * 0.5f;
            float cx = checked ? (w - pad - tr) : (pad + tr);
            paint.setColor(Color.WHITE);
            c.drawCircle(cx, h * 0.5f, tr, paint);
        }
    }
}
