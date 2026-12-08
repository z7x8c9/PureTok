# Плагины PureTok (`.ptp`)

PureTok загружает пользовательские DEX-плагины динамически через `DexClassLoader` (без root, Xposed и пересборки APK).

## Безопасность

Плагин работает внутри процесса `com.zhiliaoapp.musically` с теми же правами, что и само приложение. Песочницы нет: устанавливайте только плагины, исходный код которых вы проверили сами. Если плагин выбрасывает исключение в любом хуке, `PluginManager` перехватывает ошибку, записывает её в **Журнал PureTok** и отключает сбойный плагин до перезапуска.

## Формат пакета `.ptp`

Обычный ZIP-архив с расширением `.ptp` (или `.zip`), содержащий в корне:

```text
my.plugin.ptp
├── manifest.json   (обязательно, <= 64 КБ)
├── classes.dex     (обязательно, <= 16 МБ)
└── icon.png        (опционально, <= 1 МБ)
```

Вложенные пути (`subdir/...`) и лишние файлы при установке отклоняются.

### Пример `manifest.json`

```json
{
  "id": "author.myplugin",
  "name": "My Plugin",
  "version": "1.0",
  "author": "Author",
  "description": "Краткое описание плагина.",
  "entry": "author.myplugin.MyPlugin",
  "min_api": 1
}
```

## API (`PurePlugin` и `PluginContext`)

Плагин наследует `app.puretok.plugin.PurePlugin` и переопределяет нужные хуки:

- `onStart(Context)` — вызывается при старте процесса (до `Application.onCreate`)
- `onStop()` — вызывается при выключении плагина в настройках
- `onActivityCreated(Activity)`, `onActivityResumed(Activity)`, `onActivityPaused(Activity)`, `onScreen(Activity, String className)`
- `onRegion(String key, String value)` — фильтр значений региона (`sim_country`, `network_country`, `sim_operator`, `network_operator`, `sim_operator_name`, `network_operator_name`)
- `onSensorRequest(int sensorType, String method)` — верните `false`, чтобы заблокировать обращение к датчику
- `onTelemetryEvent(String source, String eventName)` — верните `false`, чтобы подавить событие
- `onExperiment(String key, Object currentValue)` — переопределение AB-флага (`null` = оставить текущее значение)
- `onFeed(List<?> items)` — фильтрация/обработка элементов `Aweme` до отрисовки ленты

Через `puretok()` (`PluginContext`) доступны: `context()`, `id()`, `folder()`, `prefs()`, `log()`, `toast()`, `showDialog()`, `addSettingsAction()`, `runBackground()`, `currentActivity()`.

## Сборка и установка

```bash
python -m patcher.plugin examples/hello-puretok
```

Собранный `.ptp` устанавливается через **Настройки и конфиденциальность → PureTok → Установить плагин (.ptp / .zip)**.

Для генерации плагинов с помощью ИИ-агентов используйте готовый скилл [`skills/puretok-plugin/SKILL.md`](../skills/puretok-plugin/SKILL.md).
