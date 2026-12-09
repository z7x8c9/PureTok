<div align="center">

<img src="assets/puretok-icon.png" alt="PureTok" width="128" />

# PureTok

**Энергоэффективный, приватный мод TikTok без телеметрии, с оригинальным дизайном, сменой региона и DEX-плагинами.**

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-10B981?style=flat-square)](LICENSE)
[![Base TikTok](https://img.shields.io/badge/TikTok-48.1.3-0B1412?style=flat-square)](version.json)
[![CI](https://img.shields.io/github/actions/workflow/status/z7x8c9/PureTok/ci.yml?label=CI&style=flat-square)](https://github.com/z7x8c9/PureTok/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/z7x8c9/PureTok?color=10B981&style=flat-square)](https://github.com/z7x8c9/PureTok/releases)

</div>

---

PureTok сохраняет пакет `com.zhiliaoapp.musically` и оригинальный интерфейс TikTok, добавляя только собственное имя, изумрудно-тёмную иконку с нотой и отдельное меню настроек внутри стандартного экрана настроек приложения.

> Перед первой установкой удалите официальный TikTok (подписи APK отличаются). Вход через Google работает через встроенный веб-fallback (AppAuth).

## Возможности

- **Вырезана телеметрия (`TelemetryGuard` и `NetGuard`):** глушение вызовов `AppLog`, `BDTracker AppLog`, `AppsFlyerLib`, `SDKMonitorUtils`; в манифесте отключены аналитические и push-компоненты (`AppsFlyer`, `HotsoonReceiver`, `FirebaseInitProvider`, `applog.collector.Collector`, `apm6`); на уровне `URL.openConnection` и Retrofit `SsHttpCall` блокируются хосты аналитики (`log*`, `mon*`, `mcs*`, `analytics*`, `slardar`, `app-measurement.com`, `appsflyersdk.com`, `sentry.io`).
- **Блокировка датчиков (`SensorGuard`):** перехват `SensorManager` блокирует чтение **акселерометра**, гироскопа, магнитометра, вектора вращения и шагомера (с отдельной опцией разрешения только в камере и AR-масках).
- **Энергоэффективность (`PowerGuard` и графика):** ограничение времени `WakeLock`, подавление фоновых аналитических `JobScheduler`-задач, отключение лишних префетч-экспериментов, опция принудительного декодирования `H.264` вместо `ByteVC1`, снижение FPS у Lottie и тяжёлых анимаций, отсутствие фоновых служб самого мода.
- **Смена (имитация) региона (`RegionGuard`):** подмена `TelephonyManager` и `SubscriptionManager` (14 стран на выбор и хуки для плагинов) без смены языка интерфейса.
- **Разблокированные функции (`FlagsGuard`, `FeedGuard` и `ShareGuard`):**
  - опросы в комментариях (`comment_poll_consumer_config`, `comment_poll_publish_config`) и просмотр результатов без голосования (`PollCell`);
  - голосовые комментарии (`audio_comment_publish`), стикеры и мультифото в комментариях, новые эмодзи TikTok;
  - баннеры и расширенный профиль (`profile_header_revamp`, `profile_bg_in_allow_list`, `profile_bg_enable_consumption_group`);
  - чистые ссылки без UTM и трекинга, скачивание видео без водяного знака, панель **Только аудио** и **Статистика** (точные просмотры, лайки, комментарии, кодек, битрейт и FPS) в меню «Поделиться»;
  - скрытие рекламы, LIVE, товаров/Shop, фильтр по стоп-словам, автоперевод комментариев, снятие лимита хештегов, автоскролл ленты, PiP;
  - экспорт и импорт настроек PureTok в JSON.
- **Система DEX-плагинов (`.ptp`):** пользователи могут писать собственные расширения на Java без Android Studio и подключать их из настроек PureTok.
- **Обновления без фона:** автопроверка выполняется **только один раз при входе в приложение** (отключаемо) или вручную по кнопке в настройках через GitHub Releases.

## Навигация по документации

- [Архитектура патчера и хуков](docs/architecture.md)
- [Руководство по DEX-плагинам (`.ptp`)](docs/plugins.md)
- [ИИ-скилл для генерации плагинов (`SKILL.md`)](skills/puretok-plugin/SKILL.md)
- [Система обновлений и настройка GitHub Actions](docs/updates.md)

## Локальная сборка

Требования: **Python 3.10+**, **JDK 17/21**, **Android SDK** (`platforms/android-34+`, `build-tools`), пакет **Pillow** и универсальный APK TikTok `48.1.3` (`arm64-v8a`, `nodpi`).

```bash
pip install Pillow
python -u -m patcher.build path/to/tiktok-48-1-3.apk -o build/PureTok-48.1.3.apk
```

При первом запуске патчер автоматически скачает `apktool-cli-3.0.3.jar` в `tools/`.

## Сборка DEX-плагина

```bash
python -m patcher.plugin examples/hello-puretok
```

Результат: `examples/hello-puretok/puretok.hello.ptp` (устанавливается через **Настройки и конфиденциальность → PureTok → Установить плагин**).

## Проверка тестами

```bash
python -m unittest discover -s tests -v
```

## Структура репозитория

```text
├── .github/workflows/   # CI-тесты и сборка релизов
├── assets/              # Логотип для README
├── docs/                # Документация архитектуры, плагинов и обновлений
├── examples/            # Пример DEX-плагина (hello-puretok)
├── patcher/             # Python + dexlib2/smali патчер APK и сборщик .ptp
├── runtime/             # Java-ядро PureTok (Guards, Updater, PluginManager, UI)
├── sdk/                 # Публичный PurePlugin SDK
├── skills/              # ИИ-скилл для создания плагинов PureTok
├── tests/               # Юнит-тесты патчера и сборщика плагинов
└── version.json         # Метаданные текущей версии PureTok
```

## Лицензия

Проект распространяется под лицензией **GNU General Public License v3.0** ([LICENSE](LICENSE)). Оригинальный APK TikTok в репозиторий не включён и принадлежит его правообладателям.
