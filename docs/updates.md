# Система обновлений и GitHub Actions

## Как работают обновления в приложении

1. **Никаких фоновых процессов:** `Updater` не создаёт `Service`, `JobScheduler`, `WorkManager` или `AlarmManager`.
2. **Автопроверка только при входе:** один раз за запуск процесса при первом открытии интерфейса вызывается `Updater.checkOnLaunch(activity)` (можно отключить в **PureTok → Обновления**).
3. **Ручная проверка:** кнопка **Проверить обновления** в настройках PureTok.
4. **Источник:** GitHub Releases API (`https://api.github.com/repos/z7x8c9/PureTok/releases/latest`). При наличии версии выше `BuildInfo.VERSION_NAME` показывается диалог с changelog и кнопкой **Скачать и установить**.
5. **Установка без лишних XML-ресурсов:** `PureProvider.openFile()` выдаёт скачанный APK по URI `content://com.zhiliaoapp.musically.puretok/update.apk` с `FLAG_GRANT_READ_URI_PERMISSION`, а патчер автоматически добавляет разрешение `android.permission.REQUEST_INSTALL_PACKAGES`.

---

## Сборка релизов в GitHub Actions

Поскольку оригинальный APK TikTok (~490 МБ) является проприетарным и не хранится в Git-репозитории, workflow [`.github/workflows/release.yml`](../.github/workflows/release.yml) скачивает базовый APK по ссылке при запуске.

### Настройка секретов репозитория (`Settings → Secrets and variables → Actions`)

1. `TIKTOK_APK_URL` *(Secret или Variable)* — прямая ссылка на универсальный APK TikTok `48.1.3` (`arm64-v8a`, `nodpi`). При ручном запуске `workflow_dispatch` ссылку можно передать прямо в поле `tiktok_apk_url`.
2. **Постоянный ключ подписи (чтобы обновления устанавливались поверх установленного мода):**
   - `KEYSTORE_BASE64` — base64-кодированный `.jks` / `.keystore` файл:
     ```powershell
     [Convert]::ToBase64String([IO.File]::ReadAllBytes("puretok-release.keystore")) | Set-Clipboard
     ```
   - `KEYSTORE_PASS` — пароль хранилища ключей
   - `KEY_ALIAS` — алиас ключа
   - `KEY_PASS` — пароль ключа

> Если `KEYSTORE_BASE64` не задан, CI соберёт APK с временным debug-ключом — для установки такого обновления поверх старой версии понадобится переустановка.

### Как выпустить релиз

- Запустите **Actions → Build & Release PureTok APK → Run workflow**, укажите `version` (например `1.0.1`), `tiktok_apk_url` (если не сохранён в секретах) и описание изменений; **или**
- Создайте и отправьте тег:
  ```bash
  git tag v1.0.1
  git push origin v1.0.1
  ```
  (при настроенном секрете `TIKTOK_APK_URL`).
