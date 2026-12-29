# Сборка и установка

## Требования

- JDK: `javac` с поддержкой `--release 8`, `keytool`.
- Android SDK build-tools: `aapt2`, `dx` (29.x), `zipalign`, `apksigner`.
- Платформа Android с `android.jar` (достаточно API 23; проверялось на
  `platforms/android-23/android.jar`).
- `adb` (для `adb keygen` при генерации ключей).

Пути задаются переменными окружения:

| Переменная | Назначение | По умолчанию |
|---|---|---|
| `ANDROID_SDK_ROOT` / `ANDROID_HOME` | корень Android SDK | `/usr/lib/android-sdk` |
| `ANDROID_JAR` | конкретный `android.jar` | последний из `$SDK/platforms/android-*` |
| `BUILD_TOOLS` | каталог build-tools | `$SDK/build-tools/29.0.3` |
| `ADB_KEYS_DIR` | каталог с `adbkey`/`adbkey.pub` | `$ROOT/.kilo/adb` |
| `SIGNING_PROPERTIES` | файл с `KS=`/`ALIAS=` | `$ROOT/.kilo/signing.properties` |
| `KS_PASS_FILE`, `KEY_PASS_FILE` | файлы паролей keystore/ключа | `$ROOT/.kilo/ks_pass`, `.kilo/key_pass` |

## Ключи и подпись

`./tools/setup-dev-keys.sh` создаёт (один раз, в `.kilo/`, который в
`.gitignore`):

- `.kilo/adb/adbkey` и `adbkey.pub` — ADB-ключ приложения (`adb keygen`),
  встраивается в `assets/adbkey*` собираемого APK;
- `.kilo/f515gtweaks.jks` — self-signed RSA-ключ подписи;
- `.kilo/signing.properties`, `.kilo/ks_pass`, `.kilo/key_pass` — параметры и
  пароли для `apksigner` (передаются через `file:`, не в argv).

## Сборка

```bash
./app/build.sh
# результат: app/build/F515GTweaks.apk
```

Скрипт: компилирует `GtListener.java` в `assets/listener.dex`
(`javac` + `dx`), собирает ресурсы/манифест/ассеты через `aapt2`, dex
приложения через `javac` + `dx`, выравнивает `zipalign`, подписывает
`apksigner`, проверяет обязательные записи APK и отсутствие ключей в
`app/build/`.

## Установка

```bash
adb install -r app/build/F515GTweaks.apk
```

Приложение обычное (не системное), разрешения — `INTERNET` (для локального
сокета ADB) и `RECEIVE_BOOT_COMPLETED`. Для работы твика на ГУ `adbd` должен
слушать `127.0.0.1:5555` от root.
