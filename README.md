# F515 G-Tweaks

Менеджер твиков для головного устройства **Seres F515** (Android 11).
Приложение даёт единый интерфейс (тёмная тема, русский язык, увеличенные ×2
шрифты и контролы) для набора независимых твиков ГУ: каждый твик — отдельная
карточка с тумблером и фактическим статусом применения.

Проект строится как платформа твиков, а не под одну функцию: сейчас
реализованы три твика (кнопки руля, скрытие обложки, тахометр/температура);
следующие добавляются по тому же каркасу.
`applicationId` — `su.dsr.f515gtweaks`, метка — `F515 G-Tweaks`.

## Твики

| Твик | Что делает | Статус | Документ |
|---|---|---|---|
| Кнопки руля → музыка | Кнопки руля «Предыдущий / Стоп (play-pause) / Следующий» управляют активной медиа-сессией Android (Яндекс.Музыка, встроенная музыка Яндекс.Навигатора), без регресса штатного BT/AA | реализован | [docs/tweaks/wheel-media.md](docs/tweaks/wheel-media.md) |
| Убрать обложку с приборки | Скрывает штатную карточку трека/обложки на правой половине приборной панели (`F515ProjectionCard` в `com.seres.media.listen`), освобождая зону под другие виджеты; использует iSpace Toolbox или EvoDesk (при отсутствии — понятная ошибка) | реализован | [docs/tweaks/cluster-cover.md](docs/tweaks/cluster-cover.md) |
| Тахометр и температура двигателя | Стрелочный тахометр (плавающий указатель на дуге, дубль цифрами) и температура двигателя (°C) на месте обложки на приборной панели | реализован | [docs/tweaks/cluster-engine.md](docs/tweaks/cluster-engine.md) |

Новый твик = карточка в UI + отдельный менеджер состояния/применения +
helper-операции на устройстве + (при необходимости) слушатель/демон +
автозапуск/сторож + документ в `docs/tweaks/`. Порядок и шаблон —
в [docs/architecture.md](docs/architecture.md) и `docs/tweaks/_template.md`.

## Устройство приложения

- **UI (`MainActivity`)** — список карточек твиков: название, описание, крупный
  `ToggleButton` ВКЛ/ВЫКЛ, строка статуса («Выключено» / «Включено» /
  «Применяется…» / «Ошибка: …»). Желаемое состояние каждого твика хранится
  отдельно в `SharedPreferences`.
- **Менеджеры твиков (`TweakManager`, ...)** — для каждого твика своя логика
  `status / apply / disable`; UI не зависит от деталей конкретного твика.
- **Доступ к root на ГУ** — собственный ADB-клиент к `127.0.0.1:5555`
  (`adbd` запущен от root), свой adb-ключ в `assets`.
- **Device-helper (`app/assets/tweak.sh`)** — root-операции на устройстве,
  проверка фактического результата и файл состояния.
- **Автозапуск и сторож** — `BootReceiver` (BOOT_COMPLETED) и
  `WatchdogJobService` (JobScheduler) применяют включённые твики после
  перезагрузки (без открытия UI) и чинят расхождения статуса.
- **Обновление** — карточка над твиками: «Обновление версии. Текущая … Доступная …»,
  кнопка «Обновить», чекбокс «Автообновление» (проверка GitHub-релиза раз в час,
  скачивание, тихая установка через root-helper и перезапуск). Детали —
  [docs/updates.md](docs/updates.md).

Общие принципы: `/system` не изменяется; действия, способные привести к потере
adb или к остановке/перезапуску системных сервисов, не используются (см.
`AGENTS.md`). Детали архитектуры — [docs/architecture.md](docs/architecture.md).

Механика твиков описана в `docs/tweaks/`; в частности твика «Кнопки руля → музыка» —
[docs/tweaks/wheel-media.md](docs/tweaks/wheel-media.md); справочник по
вендорной обработке кнопок — [docs/reference/steering-media-keys.md](docs/reference/steering-media-keys.md).

## Состав репозитория

```
app/
  AndroidManifest.xml, res/        манифест, строки, иконка GT
  src/su/dsr/f515gtweaks/          MainActivity, TweakManager, Privilege,
                                   AdbClient, WheelMediaTweak, ClusterCoverTweak,
                                   EngineTweak, EngineGaugeView, UpdateManager,
                                   UpdateJobService, BootReceiver,
                                   WatchdogJobService
  agent/GtListener.java            DEX-слушатель твика кнопок руля
  agent/cover.js                   Frida-агент твика обложки (собирается в assets/cover.js)
  agent/gt_coverhook.c             нативный хук обложки для EvoDesk (gt-coverhook*.so)
  agent/GtEngine.java              мост чтения CarProperty (собирается в assets/engine.dex)
  assets/gt-coverhook64.so/32.so   нативные хуки обложки для EvoDesk (NDK)
  assets/tweak.sh                  device helper: status/apply/disable
  assets/cover.js                  собранный агент обложки
  build.sh                         сборка APK без Gradle
tools/
  setup-dev-keys.sh                генерация локальных adb/signing-ключей
  dex-scripts/                     вспомогательные скрипты разбора DEX
docs/
  architecture.md                  архитектура платформы твиков, добавление твика
  build.md                         сборка, ключи, установка
  updates.md                       проверка/установка обновлений, автообновление
  tweaks/wheel-media.md            ТЗ и детали твика «Кнопки руля → музыка»
  tweaks/cluster-cover.md          ТЗ и детали твика «Убрать обложку с приборки»
  tweaks/cluster-engine.md         ТЗ и детали твика «Тахометр и температура двигателя»
  tweaks/cluster-engine-mockup.png дизайн-макет виджета приборки
  tweaks/_template.md              шаблон документа нового твика
  reference/steering-media-keys.md разбор вендорной hardkey-политики
LICENSE                            MIT
THIRD-PARTY-NOTICES.md
AGENTS.md
```

Локальные данные (не входят в публичный репозиторий, см. `.gitignore`):
`.kilo/` (adb-ключ, signing, внутренние заметки), `artifacts/` (дампы, APK,
логи, декомпиляция), `vendor/` (сторонние архивы), `app/build/`.

## Сборка и установка

```bash
./tools/setup-dev-keys.sh     # один раз: .kilo/adb + signing-ключ
./app/build.sh                # -> app/build/F515GTweaks.apk
adb push app/build/F515GTweaks.apk /data/local/tmp/f515gtweaks/F515GTweaks.apk
adb shell cmd package install-incremental -r /data/local/tmp/f515gtweaks/F515GTweaks.apk
```

Требования и переменные окружения (`ANDROID_SDK_ROOT`/`ANDROID_HOME`,
`ANDROID_JAR`, `BUILD_TOOLS`) — в [docs/build.md](docs/build.md).
Для применения твиков на ГУ нужен root-adb на самом устройстве
(`127.0.0.1:5555`).

## Лицензия

MIT — см. [LICENSE](LICENSE). Идеи и сверка:
[infezoka/evodesk](https://github.com/infezoka/evodesk) (MIT), см.
[THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md); код написан самостоятельно.
