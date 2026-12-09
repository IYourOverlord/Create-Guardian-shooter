# S01 — Основа и разведка

**Цель.** Подготовить сборку под Sable 2.0.6 и Synaxis 1.5.0, положить каркас `walker`, закрыть 4 открытых вопроса из `01_FACTS.md` раздел 4.

**Зависит от.** Ничего.

**Приложить.** `synaxis-1_5_0.jar`, `cnv13.nbt` (по желанию), текущую ссылку на репозиторий.

**Прочитать сначала.** Мастер-план, факты, `project-index`, `build.gradle`, `neoforge.mods.toml`, `MachineSoulBlockEntity.sable$physicsTick`, `CBCAutoTargetConfig`.

**Делаем.**
1. Разведка Synaxis (декомпиляция CFR, как в прошлых сессиях: `github.com/leibnitz27/cfr`, релиз 0.152):
   - порядок срабатывания: `SablePhysicsBackend.register`, `prePhysicsTick`, `postPhysicsTick` против цикла в `SubLevelPhysicsSystem` и вызова actor-ов в `ServerSubLevel`. Ответ: до или после Soul, и в какой момент мотор применяет цель на joint-бэкенде;
   - как часто исполняется Luacuit (`CimulinkWorldRuntimes`, `SynaxisLuaSupport`, конфиг `substepsPerTick` в Sable) и что значит «тик» в `lua1`/`lua2` (перевод CYCLE_TICKS, рад/тик, SMOOTH_TIME в секунды);
   - из какого потока и в какой момент безопасно вызывать `writePhysicsTarget`;
   - как `bus.write(name, "target", x)` находит устройство по имени, есть ли реестр.
2. `build.gradle`: Sable 1.1.3 → 2.0.6 (имена jar проверить по пользователю), `compileOnly` и runtime для `synaxis-*.jar` из `libs/`.
3. `neoforge.mods.toml`: Synaxis как необязательная зависимость, если по итогам разведки так лучше.
4. Каркас: `walker/drive/JointDriver` (интерфейс: `deviceName`, `read` угол и скорость, `write` цель, `connected`) и `SynaxisJointDriver` (единственный класс с импортом `com.verr1.synaxis`), проверка наличия Synaxis через `ModList`.
5. Конфиг `walker` в `CBCAutoTargetConfig`: включение, отладка, максимум ног.
6. `tools/walker-check/run.sh`: компилирует `walker/core` через `javac` и запускает самопроверку (пока пустой `main` с одним assert, чтобы был каркас). Запустить в контейнере.
7. Записать ответы разведки в `01_FACTS.md` (раздел 4 заменить на «закрыто» с результатами).

**Не делаем.** Походку, IK, сканер, GUI.

**Файлы.** `build.gradle`, `neoforge.mods.toml`, `CBCAutoTargetConfig.java`, `walker/drive/JointDriver.java`, `walker/drive/SynaxisJointDriver.java`, `tools/walker-check/run.sh`, `01_FACTS.md`, `02_PROGRESS.md`, `project-index`.

**Приёмка.**
- Скрипт проверки отрабатывает в контейнере.
- Все 4 вопроса имеют записанный ответ с названием класса и метода, откуда он взят. Если вопрос не удалось закрыть, об этом сказано прямо.
- Пользователь локально собрал мод.

**Правило переполнения.** Если разведка заняла много времени, пункты 2–6 делаются минимально, детали переносятся в начало S02.

**Вопросы пользователю.** Имена jar в `libs/`. Должен ли Guardian запускаться без Synaxis (ответ по умолчанию: да).
