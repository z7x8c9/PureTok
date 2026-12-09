# Система обновлений и релизы GitHub Actions

## Проверка обновлений в приложении

`Updater` работает без фоновых служб, `JobScheduler`, `WorkManager` и `AlarmManager`:

1. **Автопроверка при входе:** один раз за запуск процесса при открытии главного интерфейса вызывается `Updater.checkOnLaunch(activity)` (отключается в **PureTok → Обновления**).
2. **Ручная проверка:** кнопка **Проверить сейчас** в том же разделе.
3. **Источник:** запрос к GitHub Releases API (`https://api.github.com/repos/z7x8c9/PureTok/releases/latest`). Если найдена версия выше `BuildInfo.VERSION_NAME`, показывается диалог со списком изменений и кнопкой **Скачать и установить**.
4. **Установка APK:** `PureProvider.openFile()` отдаёт загруженный пакет по URI `content://com.zhiliaoapp.musically.puretok/update.apk` с `FLAG_GRANT_READ_URI_PERMISSION`, а разрешение `REQUEST_INSTALL_PACKAGES` добавляется в манифест при сборке.

## Сборка релизов в GitHub Actions

Проприетарный базовый APK TikTok в основном репозитории не хранится, поэтому workflow [`.github/workflows/release.yml`](../.github/workflows/release.yml) загружает его перед сборкой из приватного репозитория-хранилища (`z7x8c9/puretok-base`) или по прямой ссылке.

### Секреты и переменные (`Settings → Secrets and variables → Actions`)

| Имя | Обязательность | Назначение |
|---|---|---|
| `GH_APK_TOKEN` | Основной способ | Fine-grained PAT с правом `Contents: Read-only` к приватному репозиторию `z7x8c9/puretok-base` (тег `base-48.1.3`). |
| `APK_BASE_REPO`, `APK_BASE_TAG` | Необязательно | Переопределение репозитория и тега базового APK (по умолчанию `z7x8c9/puretok-base` и `base-48.1.3`). |
| `TIKTOK_APK_URL` | Альтернатива | Прямая ссылка на универсальный APK TikTok `48.1.3` (имеет приоритет над `GH_APK_TOKEN`; при ручном `workflow_dispatch` можно передать в поле `tiktok_apk_url`). |
| `KEYSTORE_BASE64` | Рекомендуется | Base64-содержимое `.keystore` для единой подписи релизов. |
| `KEYSTORE_PASS`, `KEY_ALIAS`, `KEY_PASS` | С `KEYSTORE_BASE64` | Параметры хранилища и ключа подписи (по умолчанию `android` / `androiddebugkey`). |

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("puretok-release.keystore")) | Set-Clipboard
```

> [!NOTE]
> Если `KEYSTORE_BASE64` не задан, CI подпишет APK временным debug-ключом, и обновление не установится поверх сборки с другой подписью без переустановки.

### Публикация релиза

- Через интерфейс GitHub: **Actions → Build & Release PureTok APK → Run workflow**, указав `version`, `tiktok_apk_url` (если секрет не задан) и `release_notes`.
- По тегу `v*` (при настроенном `GH_APK_TOKEN` или `TIKTOK_APK_URL`; если оба секрета не заданы, CI пропускает сборку на push тега, чтобы не ломать ручные релизы):

```bash
git tag v1.0.1
git push origin v1.0.1
```
