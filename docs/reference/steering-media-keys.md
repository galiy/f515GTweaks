# Штатная обработка кнопок руля на F515 (справка)

Техническая сводка по вендорному стеку F515, объясняющая выбранное решение.

## Поток событий

1. Кнопки руля приходят в `HardKeyInputService` (`HardKeyInputPolicyManagerService`,
   APK `ts-coresystemserver`).
2. Политика читает `/system/etc/data/keycode-ui.xml` (сцены/приоритеты/политики
   для keycode) и `/system/etc/data/keycode_config` (сцены и тайминги длинного
   нажатия) при старте и держит карты в памяти.
3. Для сцены и клавиши политика:
   - `0` — ignore;
   - `1` — inject в систему (`InputManager`);
   - `2` — callback зарегистрированным клиентам сцены;
   - `3` — обработать и передать дальше.
4. Приоритеты из `keycode-ui.xml`: медиасцены — 11, `scene_wd_hw_h5` — 12,
   `scene_key_test` — 20. Клиент может зарегистрироваться на сцену
   (`IHardKeyPolicyManager.addKeyEventCallBack`) и получать клавиши.
5. Для 85/87/88 в сцене `scene_system_media` заводская политика — ignore
   (2 — только play/pause), поэтому в сторонних плеерах (Яндекс.Музыка) клавиши
   в MediaSession не доходят.

## Доступ к политике

- Вендорный `CoreSystemServer` (`com.core.system.service/.CoreSystemServer`)
  держит сервис `input_policy`; binder получается через
  `IActivityManager.peekService` + `ICoreSystemServer.getService("input_policy")`.
- Сервис проверяет подпись вызывающего для `getService`; процесс с uid 1000
  (system) и SELinux-доменом `shell` (`runcon u:r:shell:s0`) проходит проверки,
  в т.ч. в Enforcing. Вызов из домена `su` вендорный `system_server` отклоняет
  (avc denied).
- `HardKeyInputPolicyManagerService` хранит активные callback'и по сценам;
  сцена 525 (`scene_wd_hw_h5`) имеет приоритет 12 и политику 2 для 85/87/88:
  регистрация на неё перехватывает клавиши раньше медиасцен.

## Почему не меняем конфиги/runtime

- Изменение `keycode-ui.xml`/`keycode_config` требует перечитывания карт
  (парсер накапливает дубли при повторном чтении) и/или перезапуска
  core-процесса; на этом ГУ убийство/перезапуск `com.core.system.service`
  приводит к потере adb (`CoreSystemApplication` на user-сборке сбрасывает
  `adb_enabled`). Поэтому файлы не подменяются, а используется сцена-перехват.
- Frida/`ptrace` в core-процесс не используются: падение процесса также ведёт
  к потере adb.
