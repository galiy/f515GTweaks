# Твик «Кнопки руля → музыка»

## Задача

Кнопки руля **Предыдущий (88) / Стоп/Play-Pause (85) / Следующий (87)**,
короткое нажатие (long-press не входит), должны управлять активной
медиа-сессией Android:

- Яндекс.Музыка;
- встроенная музыка Яндекс.Навигатора;
- без регресса штатного переключения на Bluetooth и Android Auto.

Приложение: карточка «Кнопки руля → музыка» с тумблером и статусом;
применение сразу, после перезагрузки — автоматически.

## Решение

`/system`, конфиги вендора и процесс `com.core.system.service` не изменяются;
Frida и kill/рестарт не используются.

1. **Слушатель** `GtListener` (`app/agent/GtListener.java`, собирается в
   `listener.dex`). Helper запускает его как
   `runcon u:r:shell:s0 sh -c '... /system/bin/app_process /system/bin GtListener'`;
   внутри `Os.setgid(1000)` и `Os.setuid(1000)`.
2. **Доступ к политике**: `IActivityManager.getService().peekService(
   CoreSystemServer)` → raw Parcel-транзакция `getService("input_policy")` →
   binder `IHardKeyPolicyManager`.
3. **Регистрация callback** на сцену **525** (`scene_wd_hw_h5`, priority 12 >
   медиасцен 11) через `IKeyEventCallback` (raw Parcel). На UP сцена 525
   забирает 85/87/88 у штатных медиасцен — исключает двойное срабатывание.
   Периодически (2 с) проверяется живость binder; при рестарте core-сервиса
   подключается заново.
4. **Обработка** в отдельном executor-потоке: игнорируются события с
   вендорным флагом `0x8000` (защита от рекурсии), только 85/87/88, дедупликация по
   `keyCode+downTime`. Инжектится пара DOWN+UP в `InputManager` с
   вендорным флагом `0x8000` — клавиша попадает в активную `MediaSession` Android
   (работает в фоне и при смене приложений).
5. **Выключение**: helper убивает процесс `GtListener`; при смерти binder
   политика снимает callback сцены 525. Конфиги/core не затронуты.

## Состояние и проверка

`/data/local/tmp/f515gtweaks/`:
- `listener.dex`, `tweak.sh` (root:root 644/755);
- `listener.log` (READY/key/inject, ротация при >100 КБ), `listener.err`;
- `listener.pid`, `state` (`CORE=`, `PID=`, `DEX=sha256`).

`tweak.sh status` выдаёт `APPLIED=1` только если: `state` совпадает с текущим
pid `com.core.system.service`, процесс `GtListener` жив и его cmdline
соответствует, `sha256` DEX совпадает, а в
`dumpsys activity service com.core.system.service/.CoreSystemServer` есть
callback сцены 525.

## Автозапуск

`BootReceiver` по `BOOT_COMPLETED` и `WatchdogJobService` (JobScheduler:
периодическая проверка 15 мин + отложенные ретраи при ошибке) применяют
включённый твик; `MainActivity` при возобновлении чинит расхождение
желаемого/фактического состояния.

## Проверено

- Регистрация callback сцены 525, один callback/инъект на нажатие.
- Яндекс.Музыка: 87/88 меняют трек, 85 меняет `PlaybackState` 3↔2, в т.ч.
  в фоне; `core`-pid не меняется, adb жив.
- UI: «Выключено» ↔ «Включено», статус, listener в `u:r:shell:s0` uid 1000.
- BT/Android Auto и автозапуск после перезагрузки — по регламенту финальной
  проверки на устройстве.

## Ограничения

- Только short-press; long-press и жесты не обрабатываются.
- Если активной `MediaSession` нет (приложение не запущено/не играет),
  инъекция уходит в никуда; запуск плеера приложением не выполняется.
- Требуется root-adb на ГУ (`127.0.0.1:5555`).
