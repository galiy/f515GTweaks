# Сборка и установка

## Требования

- JDK: `javac` с поддержкой `--release 8`, `keytool`.
- `zip` и `unzip` (используются в `build.sh`).
- Android SDK build-tools: `aapt2`, `dx` (29.x), `zipalign`, `apksigner`.
- Платформа Android с `android.jar` не ниже API 24 (используются методы
  JobScheduler API 24+, например `setMinimumLatency`; в манифесте `minSdk 26`,
  `targetSdk 29`). По умолчанию скрипт берёт последний доступный
  `platforms/android-*`; конкретный jar можно указать через `ANDROID_JAR`.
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

Скрипт: компилирует `GtListener.java` в `assets/listener.dex`, `GtEngine.java`
вместе с `EngineGaugeView.java` в `assets/engine.dex` (`javac` + `dx`),
собирает ресурсы/манифест/ассеты через
`aapt2`, dex приложения через `javac` + `dx`, выравнивает `zipalign`,
подписывает `apksigner`, проверяет обязательные записи APK и отсутствие ключей
в `app/build/`.

`assets/cover.js` — собранный `frida-compile` 19.1.0 + `frida-java-bridge`
7.1.0 агент (исходник `app/agent/cover.js`), собирается без source map:
`frida-compile -S app/agent/cover.js -o app/assets/cover.js`; `assets/gt-coverhook64.so`/`32.so` — собранные NDK
нативные хуки для EvoDesk-варианта (исходник `app/agent/gt_coverhook.c`):
```bash
NDK=$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin
$NDK/aarch64-linux-android29-clang -shared -fPIC -O2 -o app/assets/gt-coverhook64.so app/agent/gt_coverhook.c -ldl
$NDK/armv7a-linux-androideabi29-clang -shared -fPIC -O2 -o app/assets/gt-coverhook32.so app/agent/gt_coverhook.c -ldl
```

## Установка

На ГУ Seres F515 обычные `pm install` / `cmd package install` заблокированы
вендорской обёрткой, поэтому APK ставится через `install-incremental`:

```bash
adb push app/build/F515GTweaks.apk /data/local/tmp/f515gtweaks/F515GTweaks.apk
adb shell cmd package install-incremental -r /data/local/tmp/f515gtweaks/F515GTweaks.apk
```

Приложение обычное (не системное), разрешения:
- `INTERNET` — локальный сокет ADB (`127.0.0.1:5555`);
- `RECEIVE_BOOT_COMPLETED` — автозапуск твиков после ребута.

При первом запуске приложение через root-helper само выдаёт себе
`RUN_ANY_IN_BACKGROUND allow`, `POST_NOTIFICATION ignore` (уведомления
отключены) и добавление в `deviceidle` whitelist. Окно приборки рисует
root-процесс `GtEngine` (uid 0, package android) — без foreground-сервиса,
`SYSTEM_ALERT_WINDOW` и уведомлений приложения. Для работы твиков на ГУ
`adbd` должен слушать `127.0.0.1:5555` от root.
