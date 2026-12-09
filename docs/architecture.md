# Архитектура PureTok

PureTok модифицирует универсальный APK TikTok (`com.zhiliaoapp.musically`, база `48.1.3`) на уровне байткода DEX, `AndroidManifest.xml` и бинарного векторного XML иконки без полной декомпиляции ресурсов и без root/Xposed.

## Конвейер сборки (`patcher/build.py`)

```text
tiktok-48-1-3.apk
  ├── AndroidManifest.xml      ──▶ patcher/axml.py       ──▶ имя PureTok, REQUEST_INSTALL_PACKAGES, отключение аналитики, инъекция PureProvider/PureSettingsActivity
  ├── res/a/ap{d,e}.xml        ──▶ patcher/icon_gen.py   ──▶ перекраска адаптивной векторной иконки + 5 PNG плотностей
  ├── classes*.dex (25)        ──▶ FastDexRewriter       ──▶ batch dexlib2-перепись SensorManager, TelephonyManager, URL, AppLog, WakeLock, JobScheduler, FeedItemList, Video, ClipboardManager
  ├── classes{6,7,12,40}.dex   ──▶ baksmali / smali      ──▶ NetGuard в SsHttpCall, префиксы FlagsGuard в SettingsManager и ms4/m, PollCell, ShareGuard в AwemeSharePackage, GoogleAuth fallback
  └── sdk/ + runtime/          ──▶ javac + d8            ──▶ classes61.dex (PureTok runtime + PurePlugin SDK)
```

> [!NOTE]
> `FastDexRewriter` (`dexlib2`) переписывает вызовы в 25 DEX-файлах за один проход JVM без распаковки smali на диск. Через `baksmali`/`smali` проходят только 4 DEX с точечной правкой тел методов.

## Модули защиты и модификации

| Модуль | Точки перехвата | Назначение |
|---|---|---|
| `NetGuard` | `URL.openConnection`, `SsHttpCall.getResponseWithInterceptorChain` | Отбрасывает с `IOException` запросы к `log*`, `rtlog*`, `mon*`, `monitor*`, `mcs*`, `analytics*`, `slardar*`, `/service/2/app_log`, `/monitor/collect/` и сторонним трекерам (`app-measurement.com`, `appsflyer*`, `sentry.io`, `adjust.com`, `branch.io`, `firebaselogging`). |
| `TelemetryGuard` | `AppLog`, `bytedance.applog.AppLog`, `AppsFlyerLib`, `SDKMonitorUtils` | Превращает отправку событий, сессий и внутренних метрик в no-op. Дублируется отключением аналитических ресиверов и сервисов в манифесте. |
| `SensorGuard` | `SensorManager` (`getDefaultSensor`, `getSensorList`, `registerListener`) | Блокирует акселерометр, гироскоп, магнитометр, вектор вращения и шагомер; при включённой опции разрешает их только на экранах камеры. |
| `PowerGuard` | `PowerManager.WakeLock.acquire`, `JobScheduler.schedule` | Ограничивает `WakeLock` до `180_000` мс и отменяет планирование фоновых задач с метками `applog`, `appsflyer`, `slardar`, `monitor`, `analytics`, `push`, `preinstall`, `attribution`. |
| `RegionGuard` | `TelephonyManager`, `SubscriptionManager` | Подменяет ISO страны, MCC/MNC, имя оператора, статус SIM и роуминг без смены языка интерфейса. |
| `FlagsGuard` | `SettingsManager` (`LIZ`..`LJIIIIZZ`), `ms4/m`, `PollCell` | Разблокирует опросы, просмотр результатов до голосования, голосовые комментарии, стикеры, мультифото, новые эмодзи, расширенный профиль (вариант 3), автоскролл, PiP; управляет флагами H.264 и снижения FPS у `Lottie`/анимаций ленты (`lottie_frame_rate_gap`, `feed_animation_simplification`, `feed_live_card_fps_opt`, `search_key_frame_disable_animation`). |
| `FeedGuard` | `FeedItemList.getAwemeList` / `getItems`, `Video.getDownloadAddr` | Фильтрует рекламу, LIVE (`awemeType == 101` / `room`), товары/Shop и стоп-слова, подставляет `getDownloadNoWatermarkAddr()`. |
| `ShareGuard` | `ClipboardManager.setPrimaryClip`, конструктор `AwemeSharePackage` | Удаляет трекинг-параметры (`_r`, `_t`, `sec_user_id` и т. д.) при копировании ссылок; при открытии меню «Поделиться» показывает панель с кнопками **Чистая ссылка**, **Только аудио** и **Статистика**. |
| `PureProvider` | `<provider>` (`initOrder="99999"`) | Запускается до `Application.onCreate()`, инициализирует `PureConfig` и `PluginManager`, добавляет вход PureTok в `SettingContainerActivity`, отслеживает экраны камеры и выдаёт локальный APK обновления через `openFile()`. |

> [!WARNING]
> Библиотеки `libmetasec_ov.so` и `libsscronet.so`, а также идентификаторы устройства намеренно не затрагиваются, чтобы не нарушать антибот-проверки, авторизацию и выдачу ленты. Для входа через Google на переподписанном APK `GoogleAuth.isAvailable()` возвращает `false` для перехода на AppAuth в браузере.
