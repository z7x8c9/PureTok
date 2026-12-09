<div align="center">

<img src="assets/puretok-icon.png" alt="PureTok" width="112" />

# PureTok

Энергоэффективный и приватный мод TikTok (`48.1.3`) с оригинальным интерфейсом, блокировкой телеметрии, сменой региона и DEX-плагинами.

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-10B981?style=flat-square)](LICENSE)
[![TikTok Base](https://img.shields.io/badge/TikTok-48.1.3-0B1412?style=flat-square)](version.json)
[![CI](https://img.shields.io/github/actions/workflow/status/z7x8c9/PureTok/ci.yml?label=CI&style=flat-square)](https://github.com/z7x8c9/PureTok/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/z7x8c9/PureTok?color=10B981&style=flat-square)](https://github.com/z7x8c9/PureTok/releases)

[Возможности](#возможности) • [Установка](#установка) • [Локальная сборка](#локальная-сборка) • [DEX-плагины](#dex-плагины) • [Документация](#документация)

</div>

PureTok патчит универсальный APK `com.zhiliaoapp.musically` на уровне DEX и манифеста без полной декомпиляции ресурсов, сохраняя оригинальный интерфейс TikTok, собственную иконку с нотой и нативный экран настроек **PureTok** внутри **Настройки и конфиденциальность**.

> [!IMPORTANT]
> Перед первой установкой удалите официальный TikTok, так как подписи APK отличаются. Вход через Google использует встроенный веб-фоллбек AppAuth.

## Возможности

| Модуль | Что делает |
|---|---|
| **Телеметрия и сеть** (`TelemetryGuard`, `NetGuard`) | Отключает `AppLog`, `BDTracker`, `AppsFlyerLib`, `SDKMonitorUtils` и сервисы аналитики в манифесте; блокирует домены `log*`, `mon*`, `monitor*`, `mcs*`, `analytics*`, `slardar`, `app-measurement.com`, `appsflyersdk.com`, `sentry.io`, `adjust.com`, `branch.io` в `URL.openConnection` и Retrofit `SsHttpCall`. |
| **Датчики** (`SensorGuard`) | Перехватывает `SensorManager` и блокирует доступ к акселерометру, гироскопу, магнитометру, вектору вращения и шагомеру (с отдельной опцией разрешения только в камере). |
| **Питание и рендеринг** (`PowerGuard`, `FlagsGuard`) | Ограничивает `WakeLock` до 3 минут, глушит фоновые аналитические задачи `JobScheduler`, добавляет принудительный кодек `H.264` вместо `ByteVC1` и снижение FPS у `Lottie`/анимаций ленты. Без фоновых служб мода. |
| **Регион** (`RegionGuard`) | Имитирует SIM-карту и оператора (`TelephonyManager`, `SubscriptionManager`, 14 пресетов и хук для плагинов) без смены языка интерфейса. |
| **Функции и профиль** (`FlagsGuard`) | Открывает опросы в комментариях (включая просмотр процентов до голосования), голосовые комментарии, стикеры, мультифото, новые эмодзи TikTok, автоскролл, PiP и расширенный профиль с баннером. |
| **Лента и загрузка** (`FeedGuard`, `ShareGuard`) | Убирает рекламу, LIVE-трансляции, товары/Shop и посты по стоп-словам; скачивает видео без водяного знака; чистит трекинг-параметры из ссылок и добавляет панель **Чистая ссылка**, **Только аудио** и **Статистика** (точные счётчики, кодек, битрейт, FPS). |
| **Обновления** (`Updater`) | Проверяет GitHub Releases один раз при входе в приложение (можно выключить) или вручную из настроек. |

## Установка

1. Скачайте актуальный APK со страницы [Releases](https://github.com/z7x8c9/PureTok/releases).
2. Удалите официальный клиент TikTok при первой установке.
3. Установите `PureTok-48.1.3.apk` и откройте **Профиль → Меню → Настройки и конфиденциальность → PureTok**.

## Локальная сборка

Требования:

- Python 3.10+ и пакет `Pillow`
- JDK 17 или 21
- Android SDK (`platforms/android-34+`, `build-tools`)
- Универсальный APK TikTok `48.1.3` (`arm64-v8a`, `nodpi`)

```bash
pip install Pillow
python -u -m patcher.build path/to/tiktok-48-1-3.apk -o build/PureTok-48.1.3.apk
```

При первом запуске `patcher/toolchain.py` автоматически скачает `apktool-cli-3.0.3.jar` в каталог `tools/`. Доступны флаги `-j <workers>`, `--no-cache`, `--version` и параметры подписи `--keystore`, `--ks-pass`, `--ks-alias`, `--key-pass`.

### Запуск тестов

```bash
python -m unittest discover -s tests -v
```

## DEX-плагины

PureTok загружает пользовательские плагины `.ptp` через `DexClassLoader` без пересборки APK и без root.

```bash
python -m patcher.plugin examples/hello-puretok
```

Собранный файл `examples/hello-puretok/puretok.hello.ptp` подключается в **PureTok → Плагины → Установить плагин**. Настройки мода можно экспортировать и импортировать в JSON.

> [!TIP]
> Для генерации новых плагинов с помощью ИИ-агента используйте скилл [`skills/puretok-plugin/SKILL.md`](skills/puretok-plugin/SKILL.md).

## Документация

- [Архитектура патчера и перехватов](docs/architecture.md)
- [Разработка DEX-плагинов (`.ptp`)](docs/plugins.md)
- [Система обновлений и сборка через GitHub Actions](docs/updates.md)
