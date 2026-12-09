# DEX-плагины PureTok (`.ptp`)

PureTok загружает пользовательские плагины на Java через `DexClassLoader` без root, Xposed и пересборки APK.

> [!WARNING]
> Плагин выполняется внутри процесса `com.zhiliaoapp.musically` без изоляции песочницей. Устанавливайте только плагины, код которых вы проверили сами. Если плагин выбрасывает исключение в одном из хуков, `PluginManager` перехватывает ошибку, записывает её в **Лог PureTok** и отключает сбойный плагин до перезапуска.

## Формат пакета `.ptp`

Пакет представляет собой ZIP-архив с расширением `.ptp` или `.zip` без вложенных подкаталогов:

```text
my.plugin.ptp
├── manifest.json   (обязательно, <= 64 КБ)
├── classes.dex     (обязательно, <= 16 МБ)
└── icon.png        (опционально, <= 1 МБ)
```

Вложенные пути (`subdir/...`) и посторонние файлы при установке отклоняются.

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

## SDK API (`PurePlugin` и `PluginContext`)

Точка входа должна наследоваться от [`PurePlugin`](../sdk/src/app/puretok/plugin/PurePlugin.java) и иметь публичный конструктор без аргументов.

| Метод | Назначение |
|---|---|
| `onStart(Context)` | Вызывается из `PureProvider` при старте процесса (до `Application.onCreate()`). |
| `onStop()` | Вызывается при отключении плагина пользователем. |
| `onActivityCreated` / `Resumed` / `Paused` | Хуки жизненного цикла активностей TikTok. |
| `onScreen(Activity, String className)` | Уведомление об открытии экрана по имени класса. |
| `onRegion(String key, String value)` | Переопределение параметров региона (`sim_country`, `network_country`, `sim_operator`, `network_operator`, `sim_operator_name`, `network_operator_name`). |
| `onSensorRequest(int sensorType, String method)` | Возврат `false` блокирует обращение к датчику. |
| `onTelemetryEvent(String source, String eventName)` | Возврат `false` отменяет событие аналитики. |
| `onExperiment(String key, Object currentValue)` | Переопределение AB-флага (`null` сохраняет стандартное значение). |
| `onFeed(List<?> items)` | Фильтрация и обработка списка `Aweme` перед показом ленты. |

Через `puretok()` ([`PluginContext`](../sdk/src/app/puretok/plugin/PluginContext.java)) плагину доступны `context()`, `id()`, `folder()`, `prefs()`, `log()`, `toast()`, `showDialog()`, `addSettingsAction()`, `runBackground()` и `currentActivity()`.

## Сборка и установка

```bash
python -m patcher.plugin examples/hello-puretok
```

Собранный `.ptp` устанавливается через **Настройки и конфиденциальность → PureTok → Установить плагин**.

> [!TIP]
> Для создания новых плагинов с помощью ИИ-агента используйте готовый скилл [`skills/puretok-plugin/SKILL.md`](../skills/puretok-plugin/SKILL.md).
