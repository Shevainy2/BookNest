# Подготовка релизной сборки

## 1. Версия

В `app/build.gradle.kts` задаются `versionCode` и `versionName`. Перед релизом увеличьте `versionCode`, обновите `versionName`, `CHANGELOG.md` и раздел проверки.

## 2. Подпись

Релизная сборка использует переменные окружения. Если ключ не задан, для локальной проверки применяется debug-подпись (такую сборку нельзя публиковать).

```powershell
$env:BOOKNEST_KEYSTORE_PATH = "C:\secure\booknest-release.jks"
$env:BOOKNEST_KEYSTORE_PASSWORD = "…"
$env:BOOKNEST_KEY_ALIAS = "booknest"
$env:BOOKNEST_KEY_PASSWORD = "…"
.\gradlew.bat :app:assembleRelease
```

Keystore и пароли не хранятся в репозитории; `.gitignore` исключает `*.jks`, `*.keystore`, `keystore.properties`. Для CI используйте секреты.

## 3. Проверка артефакта

```powershell
.\gradlew.bat :formats:test :app:testDebugUnitTest
.\gradlew.bat :app:assembleDebug :app:assembleRelease
Get-FileHash app\build\outputs\apk\release\app-release.apk -Algorithm SHA256
```

Рекомендуется установить release APK на чистое устройство/эмулятор и вручную проверить:

1. Онбординг, смену языка, тему.
2. Импорт FB2/EPUB/TXT/HTML/DOCX/PDF, дубликат и повреждённый файл.
3. Открытие книги, перелистывание, изменение шрифта/размера/полей с сохранением позиции.
4. Убийство процесса и повторный запуск — позиция на месте.
5. Оглавление, поиск, закладку, выделение с заметкой, экспорт Markdown.
6. TTS: play/pause/next/prev, уведомление, таймер сна, отключение наушников.
7. Дневник: статус, оценка, отзыв, даты.
8. Статистику после нескольких минут чтения.
9. Резервную копию и восстановление, включая ошибочный файл.
10. Удаление всех данных.

## 4. R8/ProGuard

В текущей конфигурации `release.isMinifyEnabled = false`. Если включить минификацию, сохраните правила в `app/proguard-rules.pro` для Gson-моделей, Room, Hilt и форматов. Обязательно повторите полный ручной прогон после включения R8.

## 5. Что не входит в релиз

- Нет подписанного ключа в репозитории; release-подпись нужно настроить отдельно.
- Нет настроенных OAuth-клиентов Google Drive/OneDrive.
- Нет публикации в Google Play: отсутствуют privacy policy URL, DATA_SAFETY-форма и store listing.

## 6. Чек-лист перед публикацией

- [ ] Все автотесты зелёные.
- [ ] Ручной чек-лист пройден на minSdk 26 и targetSdk 35.
- [ ] Проверены светлая/тёмная темы, RU/UK/EN, поворот экрана.
- [ ] Проверены разрешения: `INTERNET` используется только для GitHub Releases, установка обновления — через `REQUEST_INSTALL_PACKAGES`/FileProvider.
- [ ] В релизе есть оба APK: `BookNest-<версия>-debug.apk` и `BookNest-<версия>-release-debug-signed.apk`; версия тега совпадает с `versionName`, подписи совместимы с предыдущим релизом.
- [ ] Проверена резервная копия с файлами и без.
- [ ] Обновлены версия, CHANGELOG, TESTING.md.
- [ ] Собран подписанный APK/AAB, хэш зафиксирован.
