# Твик «Убрать обложку с приборки»

## Задача

Убрать с экрана приборной панели F515 (дисплей 1280×480) штатную карточку
трека/обложки, расположенную на правой половине (`x=936, y=124, 240×232`),
освобождая место под будущие виджеты (тахометр, температура двигателя).
Желательно убрать карточку, а не закрашивать её оверлеем.

## Что это за карточка (разбор вендорных APK)

- Рисует `com.seres.media.listen`: `F515ProjectionCard` (`projection/card/`),
  параметры окна из `F515ProjectionCardKt` — `936,124 240×232`, разметка
  `ListenProjectionPlayerLayoutF515Binding` (`imvThumb`/`dabThumb` — обложка,
  `name`/`author`, `pb`, статус/теги).
- Карточка — Android `Presentation` на дисплее приборки (`BasePresentation` из
  `ts-platform-library`), создаётся `ProjectionHandlerImpl.register()`.
- Показ/скрытие управляется кластерным каналом (`MyProjectionInitializer` ↔
  `IClusterCommManager`: `MUSIC_STATE_REQ/RESP`, события
  `listen_action_show/hide_big/small` → `F515ProjectionCard.onEvent`);
  отдельного пользовательского флага «выключить карточку» в `media.listen` нет.
- Обложка для локальных плееров (source 90) добавляется хуком evodesk; сама
  карточка — штатная.

## Решение (твик F515 G-Tweaks)

Без изменений `/system`, без kill/рестарта `adbd`/core-сервисов; вмешательство
только в пользовательский процесс `com.seres.media.listen`.

**Провайдер инъекции выбирается при apply (без fallback):**
1. `toolbox` — если есть `/data/local/tmp/ispace/bin/frida-inject` (или 32):
   используется Frida-агент `cover.js` (исходник `app/agent/cover.js`,
   frida-java-bridge). **SELinux не трогаем** (Toolbox сам держит нужный
   режим; восстановление Enforcing сломало бы Toolbox).
2. иначе `evodesk` — если есть `/data/local/tmp/evodeck/bin/evo-inject64` (или 32):
   используется собственный нативный хук `gt-coverhook64.so`/`gt-coverhook32.so`
   (исходник `app/agent/gt_coverhook.c`, собран NDK) через `evo-inject`.
   Если SELinux Enforcing — открывается короткое permissive-окно только вокруг
   инъекции с обязательным возвратом Enforcing (как принято у EvoDesk).
3. иначе — `ERR_NO_PROVIDER`, понятная ошибка в UI («нужен iSpace Toolbox или
   EvoDesk — установите один из них»), fallback нет.

**Скрытие:** оба агента раз в 0.7 с находят окно карточки (Frida — инстансы
`F515ProjectionCard` и `getRoot()`; нативный хук — окна из
`WindowManagerGlobal.mViews` с LayoutParams 240×232) и выставляют `alpha=0`,
не меняя visibility/логику `media.listen`; при выключении — `alpha=1.0`.
Оба пишут heartbeat (`cover.hb`) и лог (`cover.log`).

**Helper:** `apply` создаёт `cover.on`, инжектит агента выбранным провайдером
(если агент для текущего pid ещё не запущен), ждёт свежий heartbeat, пишет
`cover.state` (`PID=`, `PROVIDER=`, `HASH=` sha256 выбранного ассета); при
смене провайдера или версии ассета — переинъекция выбранным провайдером;
`disable` удаляет `cover.on` и ждёт 2 с; `status` отдаёт `COVER_APPLIED=1`
(есть `cover.on`, pid совпадает, heartbeat свежий, провайдер и HASH
совпадают с текущими) и `COVER_PROVIDER=toolbox|evodesk|none`; UI показывает провайдера
в статусе «Включено (iSpace Toolbox/EvoDesk)».

**Автозапуск/сторож:** общие (`BootReceiver` + `WatchdogJobService`); при
рестарте `media.listen` (новый pid/heartbeat устарел) сторож перезапускает
агента выбранным провайдером.

## Проверено

- `apply`/`disable` через helper и UI-тумблер: статусы «Включено»/«Выключено»,
  `COVER_APPLIED=1/0`, `GtListener` и `media.listen` (pid) не падают, adb/core
  не затронуты.
- Агент стабильно находит карточку (`hidden roots=1`) и восстанавливает
  (`restored roots=1`); повторное включение переиспользует уже запущенного
  агента. (Проверки выполнены на сборке до добавления provider/HASH/прав и
  нативного хука; текущая сборка не устанавливалась по указанию оператора.)

## Ограничения / риски

- Требуется один из провайдеров: iSpace Toolbox (`frida-inject`) или EvoDesk
  (`evo-inject`); при отсутствии обоих твик показывает понятную ошибку и не
  включает fallback. Собственный `.so`-хук для EvoDesk входит в APK (`assets/gt-coverhook*.so`).
- Инъекция в `media.listen` — ptrace-вмешательство в системный медиа-процесс;
  падение процесса не затрагивает `adbd`/core, но кратковременно ломает
  воспроизведение. Проверять при обновлениях прошивки (класс/разметка могут
  измениться).
- Визуальная проверка на приборке — вручную оператором (screencap
  защищённого дисплея приборки чёрный).
