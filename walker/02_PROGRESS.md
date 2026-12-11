# Walker — журнал прогресса

Обновляется в конце каждой сессии. Статусы: [ ] не начата, [~] частично, [x] готова.

| № | Сессия | Статус | Дата | Примечание |
|---|--------|--------|------|-----------|
| S01 | Основа и разведка | [x] | 2026-12-11 | Принято: сборка, запуск с Synaxis и без, Machine Soul работает. Единица Lua-тика (вероятно 0,025 с) замеряется в S05 |
| S02 | Имена, модель, схема пресета | [x] | 2026-12-11 | Принято: `gradlew clean build` успешен, грамматика имён подтверждена |
| S03 | Сканер ног | [x] | 2026-12-11 | Принято: в игре 4 ноги OK, звенья 2,0 / 3,0 / 3,0 / ~5,65, 16 переименований |
| S04 | Кинематика | [ ] | | |
| S05 | Ядро походки | [ ] | | |
| S06 | Рантайм в Soul | [ ] | | |
| S07 | Управление | [ ] | | |
| S08 | Пресеты 2/4/6/8 | [ ] | | |
| S09 | Блок-стопа и датчики | [ ] | | |
| S10 | Рельеф и приклеивание | [ ] | | |
| S11 | GUI и пользовательские пресеты | [ ] | | |
| S12 | Отладочный оверлей и логи | [ ] | | |
| S13 | Двуногая ходьба и баланс | [ ] | | |
| S14 | Мультиплеер, стабильность, релиз | [ ] | | |

## Шаблон записи (копировать под таблицу)

### SXX — название
- Сделано:
- Не сделано / перенесено:
- Отклонения от плана и почему:
- Новые факты (перенесены в 01_FACTS.md): да/нет
- Файлы: (список созданных и изменённых)
- Проверить в игре:
- Известные проблемы:
- Нужно решить пользователю:

### S01 — Основа и разведка
- Сделано: Sable 1.1.3 → 2.0.6 в `build.gradle`, `compileOnly` для `synaxis-*.jar`; Synaxis optional в `neoforge.mods.toml`; секция `walker` в конфиге (`enabled`, `debug`, `max_legs`); `JointDriver`, `SynaxisJointDriver`; `tools/walker-check/run.sh` (запущен, `walker-check ok`); ответы разведки в `01_FACTS.md` раздел 4; `project-index`.
- Не сделано / перенесено: единица «тика» в Lua: код склоняется к физическому домену (0,025 с при 2 подшагах), `cnv13.nbt` домен не хранит, подтвердить замером в S05.
- Отклонения от плана и почему: в контейнере был только JRE, `openjdk-21-jdk-headless` поставлен через apt.
- Новые факты (перенесены в 01_FACTS.md): да
- Файлы: `build.gradle`, `src/main/templates/META-INF/neoforge.mods.toml`, `CBCAutoTargetConfig.java`, `walker/drive/JointDriver.java`, `walker/drive/SynaxisJointDriver.java`, `walker/core/SelfCheck.java`, `tools/walker-check/run.sh`, `walker/01_FACTS.md`, `walker/02_PROGRESS.md`, `project-index`.
- Проверить в игре: мод собирается и запускается с Sable 2.0.6 и с Synaxis 1.5.0, и без Synaxis. Синтаксис `AbstractDynamicMotorBlockEntity.deviceName()` (метод родителя `OnPhysicsBodyBlockEntity`) и `isRemoved()` компилируется.
- Известные проблемы: Minecraft-код не компилировался в контейнере. Имя jar Sable в `libs/` должно быть `sable-neoforge-1.21.1-2.0.6.jar`.
- Принято пользователем 2026-12-11: игра стартует с Synaxis и без, Machine Soul работает на Sable 2.0.6. Исправлен цикл зависимостей (`ordering="NONE"`).
- Нужно решить пользователю: имена jar в `libs/` (по умолчанию Synaxis `synaxis-1_5_0.jar` подходит под `synaxis-*.jar`); Guardian без Synaxis запускается (optional).

### S02 — Имена, модель данных, схема пресета
- Сделано: `LegNames` (разбор и формирование имён, старые имена, синонимы, ошибки как результат); модели `Side`, `LegSlot`, `JointSpec`, `LegSpec`, `Rig`, `GaitParams`, `WalkCommand`, `WalkerStatus`; `PresetDef` v1 с проверкой диапазонов и JSON туда-обратно; `V3` в `core`; самопроверка `tools/walker-check/SelfCheck.java`; `run.sh` компилирует `core`, `model`, `scan/LegNames` и запускает её.
- Не сделано / перенесено: ничего. Чтение пресетов из датапака осталось за S08.
- Отклонения от плана и почему: `PresetDef` лежит в `walker/model` (как в архитектуре мастер-плана), а не в `walker/preset`. Самопроверка вынесена из `walker/core` в `tools/walker-check`, чтобы тестовый код не попадал в jar мода; файл `walker/core/SelfCheck.java` из S01 удалён. Грамматика имён принята по умолчанию из плана, ответа пользователя на вопрос не было. Двухсуставная нога в имени не различается, это определит сканер.
- Новые факты (перенесены в 01_FACTS.md): да, раздел 9
- Файлы: `walker/core/V3.java`, `walker/model/*.java` (9 файлов), `walker/scan/LegNames.java`, `tools/walker-check/SelfCheck.java`, `tools/walker-check/run.sh`, `walker/01_FACTS.md`, `walker/02_PROGRESS.md`, `project-index`. Удалить: `walker/core/SelfCheck.java`.
- Проверить в игре: ничего, код пока нигде не вызывается. Нужно, чтобы `./gradlew build` проходил: `PresetDef` использует Gson, который идёт с Minecraft, а записи Java 21 требуют `languageVersion 21` (в проекте уже так).
- Известные проблемы: Minecraft-сборка в контейнере не проверялась.
- Нужно решить пользователю: подтвердить грамматику имён `Left_1_2` и `Right_2_Foot` (нога считается от передней к задней отдельно по каждой стороне). Сказать, если на ваших конструкциях бывают другие имена.
- Принято пользователем 2026-12-11: `.\gradlew clean build` проходит (BUILD SUCCESSFUL, в том числе `SynaxisJointDriver` из S01 компилируется). Грамматика подтверждена: `Left_1` и `Right_1` это самая передняя пара, нумерация от передней к задней по каждой стороне. Предупреждения `EventBusSubscriber bus()` в логе сборки старые, от нашего кода не зависят.

### S03 — Сканер ног
- Сделано: разведка рёбер графа, осей и якорей (`01_FACTS.md`, раздел 10); `RigBuilder` (чистая часть), `ScanReport`, `LegScanner` (Minecraft-часть); фикстура `tools/walker-check/cnv13_fixture.json`, сгенерированная из `cnv13.nbt`; самопроверка: 4 ноги, стороны и номера, звенья, перепутанные имена, ветвление, нет стопы, пустой чертёж; список автопереименований (`Output.renames`).
- Не сделано / перенесено: кнопка «Авто-имена» и применение `setDeviceName` (S11); повтор скана после загрузки по таймеру (S06, `Result.complete()` готов); чтение пределов и скоростей мотора для `JointSpec` (`min/max = ±π`, `maxSpeed = 0` до S04).
- Отклонения от плана и почему: (1) в `cnv13` звенья ног 3,0 + 3,0, а не 4 + 4, как в плане и `lua2`; приёмка сделана на 3,0±0,05. (2) Стопой считается последний мотор цепи, если его имя разбирается как `Foot`; граф решает структуру, имя только роль стопы. (3) Мотор на корпусе без ноги (пушка, неподключённый мотор) попадает в отчёт как `UNSUPPORTED_DOF` или `NO_MOTOR` и не получает номер ноги. (4) Кончик стопы берётся по самой нижней точке габарита тел ниже последнего мотора, включая тела за гидроцилиндром.
- Новые факты (перенесены в 01_FACTS.md): да, раздел 10
- Файлы: `walker/scan/RigBuilder.java`, `walker/scan/ScanReport.java`, `walker/scan/LegScanner.java`, `walker/WalkerDebug.java`, `blockentity/MachineSoulBlockEntity.java` (одна строка в `serverTick`), `tools/walker-check/SelfCheck.java`, `tools/walker-check/run.sh`, `tools/walker-check/cnv13_fixture.json`, `walker/01_FACTS.md`, `walker/02_PROGRESS.md`, `project-index`.
- Проверить в игре: `./gradlew build` собирает `LegScanner` и `WalkerDebug` (в контейнере не компилировались). В серверном конфиге мира поставить `[walker] debug = true`, поставить `cnv13` с Machine Soul, подождать 10 секунд и прислать из `latest.log` блок `[walker] scan`: 4 ноги OK, Left_1 = `roll_leg_1`, Right_1 = `roll_leg_2`, Left_2 = `roll_leg_3`, Right_2 = `roll_leg_4`, звенья 2,0 / 3,0 / 3,0. Если кончик стопы на блок ниже ожидаемого, у `AABBic` максимум не включительный (комментарий `ponytail` в `LegScanner.corners`).
- Известные проблемы: `SableCompat.synaxisBlocks` кеширует список на 200 тиков. Единственный вызов `LegScanner.scan` это временная отладка `WalkerDebug.tick` (раз в 200 тиков, только при `walker.debug = true` и загруженном Synaxis), она уйдёт в S06/S11.
- Проверка в игре 2026-12-11 (повторная, `latest.log`): `[walker] scan` `complete=true`, `ног OK: 4 из 4`: `LEFT 1` (`roll_leg_1`), `LEFT 2` (`roll_leg_3`), `RIGHT 1` (`roll_leg_2`), `RIGHT 2` (`roll_leg_4`), звенья `[2.00, 3.00, 3.00, 5.64..5.65]`, `renames` из 16 записей (`Left_1_1`..`Right_2_Foot`).
- Нужно решить пользователю: какой мотор считать стопой, если ниже ноги несколько моторов: сейчас цепь без ветвления, ветвление даёт `AMBIGUOUS`. (Вопрос по длинам закрыт: в игре подтверждено `3.0 + 3.0`, как в `cnv13.nbt`.)
