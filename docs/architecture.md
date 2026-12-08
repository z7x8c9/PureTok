# Архитектура PureTok

PureTok модифицирует универсальный APK TikTok (`com.zhiliaoapp.musically`, база `48.1.3`) без полной декомпиляции ресурсов (`apktool d`) и без root/Xposed.

## Конвейер сборки (`patcher/build.py`)

```text
tiktok-48-1-3.apk
  ├── AndroidManifest.xml  ──▶ patcher/axml.py       ──▶ PureTok label, REQUEST_INSTALL_PACKAGES, отключение телеметрии, инъекция PureProvider/PureSettingsActivity
  ├── res/a/ap{d,e}.xml    ──▶ patcher/icon_gen.py   ──▶ перекраска векторной адаптивной иконки + 5 PNG плотностей
  ├── classes*.dex (26)    ──▶ FastDexRewriter       ──▶ batch dexlib2-перепись SensorManager/TelephonyManager/AppLog/WakeLock/JobScheduler/Feed/Video
  ├── classes{7,12,40}.dex ──▶ baksmali / smali      ──▶ префиксы FlagsGuard в SettingsManager & ms4/m, PollCell.pollOptionPeek, GoogleAuth fallback
  └── sdk/ + runtime/      ──▶ javac + d8            ──▶ classes61.dex (PureTok runtime + PurePlugin SDK)
```

## Слои защиты и оптимизации

| Модуль | Где перехватывается | Что делает |
|---|---|---|
| `SensorGuard` | `SensorManager` (`getDefaultSensor`, `getSensorList`, `registerListener`) | Блокирует чтение акселерометра, гироскопа, магнитометра, вектора вращения и шагомера; опционально разрешает их только на экранах камеры/съёмки. |
| `TelemetryGuard` | `com.ss.android.common.applog.AppLog`, `com.bytedance.applog.AppLog`, `AppsFlyerLib`, `SDKMonitorUtils` | Превращает отправку событий, сессий и внутренних метрик в no-op. Дополнительно отключает ресиверы и сервисы аналитики в `AndroidManifest.xml`. |
| `PowerGuard` | `PowerManager.WakeLock.acquire`, `JobScheduler.schedule` | Ограничивает длительность `WakeLock` (макс. 3 мин при включённом энергосбережении) и глушит аналитические/push/preinstall джобы. |
| `RegionGuard` | `TelephonyManager`, `SubscriptionManager` | Подменяет ISO, MCC/MNC, имя оператора, статус SIM и роуминг, оставляя язык интерфейса без изменений. |
| `FlagsGuard` | `SettingsManager` (`LIZ`..`LJIIIIZZ`) и `ms4/m` в `classes7.dex`, `PollCell` в `classes12.dex` | Разблокирует `audio_comment_publish`, `comment_poll_consumer_config`, `comment_poll_publish_config`, `profile_bg_in_allow_list`, `profile_bg_enable_consumption_group`, мультифото/репосты комментариев, автоскролл, PiP и просмотр результатов опросов без голосования; отключает сплеш-рекламу и лишний префетч. |
| `FeedGuard` | `FeedItemList.getAwemeList` / `getItems`, `Video.getDownloadAddr` | Фильтрует `Aweme.isAd()` из ленты и подменяет адрес загрузки на `getDownloadNoWatermarkAddr()`. |
| `PureProvider` | `<provider>` (`initOrder="99999"`) | Запускается до `Application.onCreate()`, инициализирует конфиг и плагины, встраивает кнопку PureTok в `SettingContainerActivity`, отслеживает экраны камеры и выдаёт файл обновления через `openFile()`. |

> **Примечание по антибот-защите и входу:** `libmetasec_ov.so` и `libsscronet.so` сохраняются нетронутыми, чтобы не ломать вход и выдачу ленты. Для входа через Google при переподписанном APK метод `GoogleAuth.isAvailable()` возвращает `false`, чтобы TikTok использовал встроенный AppAuth в браузере.
