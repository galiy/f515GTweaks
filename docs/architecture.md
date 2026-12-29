# Архитектура

Проект — платформа независимых твиков ГУ **Seres F515** (`F515 G-Tweaks`):
общий UI, общий механизм root-доступа и автозапуска/сторожа, а каждый твик —
самостоятельный модуль со своими состоянием, helper-операциями и проверкой.
Кнопки руля — первый твик, но не ограничение архитектуры.

## Компоненты

- **Приложение (`app/`)** — Activity с программным UI (без AppCompat), список
  твиков (карточка: название, описание, крупный `ToggleButton` ВКЛ/ВЫКЛ,
  строка статуса). Состояние желаемого включения хранится в
  `SharedPreferences` (`gtweaks_prefs`, ключ на твик).
- **Privilege/AdbClient** — собственный минимальный ADB-клиент (CNXN/AUTH/OPEN/
  WRTE) к `127.0.0.1:5555`; adb-ключ лежит в `assets`, на ГУ `adbd` запущен от
  root. Выполняет shell-команды и возвращает код/вывод.
- **TweakManager / WheelMediaTweak** — логика конкретного твика и его
  asset-файлов; запуск helper-операций `status/apply/disable`.
- **Device helper (`app/assets/tweak.sh`)** — root-скрипт на устройстве:
  раскладывает файлы в `/data/local/tmp/f515gtweaks/`, запускает/останавливает
  слушатель, проверяет фактическое состояние, пишет `state` с `CORE`, `PID`,
  `DEX` (sha256).
- **Слушатель (`GtListener.java` → `listener.dex`)** — отдельный `app_process`
  в домене `u:r:shell:s0` (uid/gid 1000), работает с вендорным `input_policy`
  и инжектит медиа-клавиши.
- **Слушатель обложки** — провайдер `toolbox`: Frida-агент `cover.js`
  (`frida-inject`); провайдер `evodesk`: нативный хук `gt-coverhook*.so` через
  `evo-inject`. При отсутствии обоих — `ERR_NO_PROVIDER`, без fallback.
- **Телеметрия/приборка** — `GtEngine.java` → `engine.dex` (root `app_process`):
  читает CarProperty `0x2140016c/0x21400174/0x21400143` и сам рисует
  `EngineGaugeView` окном 352×340 в (880,70) на дисплее 1 (uid 0, package
  android, без foreground-сервиса и уведомлений приложения).
- **Boot/сторож** — `BootReceiver` (BOOT_COMPLETED) и `WatchdogJobService`
  (JobScheduler: периодическая проверка + отложенные ретраи) применяют
  включённые твики в фоне (без UI) и чинят расхождение статуса.
- **Права/уведомления** — при первом запуске helper выдаёт приложению
  `RUN_ANY_IN_BACKGROUND allow`, `POST_NOTIFICATION ignore`, deviceidle
  whitelist (само-выдача через root-adb); `SYSTEM_ALERT_WINDOW` не выдаётся и
  не требуется (окно рисует root-процесс GtEngine).
- **Обновление** — `UpdateManager` (GitHub latest release, SHA-256, скачивание,
  установка через root-helper `cmd package install-incremental -r` и перезапуск,
  очистка временных файлов) и `UpdateJobService` (JobScheduler раз в час,
  persisted) + UI-карточка «Обновление версии»; см. `docs/updates.md`.

## Безопасность и ограничения

- Не используются: запись в `/system`, `kill`/рестарт
  `com.core.system.service`, остановка/перезапуск `adbd`, изменение
  `adb_enabled`/`sys.usb.config`.
- Frida/ptrace не применяются к `adbd`/core-процессу; в твике обложки они
  допускаются только к `com.seres.media.listen` через выбранного провайдера.
  SELinux: при наличии Toolbox режим не переключается; при EvoDesk (без
  Toolbox) допускается короткое permissive-окно с обязательным возвратом
  Enforcing.
- Новые твики не должны затрагивать жизненный цикл `adbd`/core-процесса; при
  сомнении — пауза и согласование с оператором (см. `AGENTS.md`).
- Helper пишет только в `/data/local/tmp/f515gtweaks/` (root:root 755,
  управляемые файлы 644/755; файлы, которые пишет процесс-агент (`cover.hb`,
  `cover.log`, `listener.log` и т.п.), принадлежат uid/gid процесса-агента
  (`media.listen` — его фактический uid/gid, `GtListener` — 1000:1000) с
  режимом 644), проверяет владельца каталога и helper, отклоняет symlink для
  управляемых файлов.

## Как добавить твик

Сейчас реализованы три твика (`wheel_media`, `cluster_cover`,
`cluster_engine`); каркас расширяется так:

1. **UI**: добавить карточку в `MainActivity` (отдельный тумблер и статус),
   желаемое состояние — отдельный ключ в `SharedPreferences`.
2. **Логика**: отдельный класс-менеджер (по образцу `TweakManager` /
   `WheelMediaTweak`) с методами `readStatus`, `apply`, `disable` и
   собственными именами/путями файлов, чтобы не конфликтовать с другими
   твиками.
3. **Device helper**: отдельные операции в `tweak.sh` (или отдельный helper),
   внятные коды ошибок (`ERR_*`), идемпотентность, проверка фактического
   результата.
4. **Слушатель/демон** (если нужен): отдельный DEX/процесс, запуск через
   `runcon u:r:shell:s0`, без блокирующих вызовов в callback-потоке, с
   проверкой живости и очисткой при выключении.
5. **Автозапуск**: добавить твик в `WatchdogJobService.repairIfNeeded` и
   `BootReceiver`.
6. **Документы**: отдельный файл в `docs/tweaks/<id>.md` по шаблону
   `docs/tweaks/_template.md` (требования, механика, ограничения, проверка) и
   строка в таблице твиков в корневом `README.md`.

## Общий принцип тумблера

- UI меняет тумблер → фоновая операция `apply`/`disable` → при успехе
  сохраняется желаемое состояние и статус перечитывается фактически; при
  ошибке тумблер возвращается к фактическому состоянию, показывается текст
  ошибки.
- `status` не доверяет файлам: сверяет живой процесс, `sha256` DEX и наличие
  callback сцены в `dumpsys activity service com.core.system.service/.CoreSystemServer`.
- `repairIfNeeded` при расхождении желаемого и фактического состояния
  повторяет операцию (ограниченное число попыток с задержкой).
