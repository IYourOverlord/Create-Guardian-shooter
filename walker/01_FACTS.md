# Walker — проверенные факты

Пометки: [проверено] подтверждено чтением исходников или декомпиляцией, [вывод] логический вывод, [не проверено] требует проверки (указана сессия).

## 1. Репозитории и среда

- Guardian: `https://github.com/IYourOverlord/Create-Guardian-shooter` [проверено]. Пакет `com.yourname.cbcautotarget`, mod id `cbc_autotarget`, версия 1.0.23. В корне `project-index` (обзор архитектуры). Папки `libs/` в репозитории нет, jar лежат у пользователя локально.
- `build.gradle` Guardian ссылается на `sable-neoforge-1.21.1-1.1.3.jar` в `additionalRuntimeClasspath`, а у пользователя Sable 2.0.6 [проверено]. Обновить в S01.
- Sable: `https://github.com/ryanhcode/sable`. Нужный тег `mc1.21.1-2.0.6-neoforge` существует [проверено]. Мастер-ветка на момент проверки была версии 2.0.7.
- В контейнере: JDK 21, Python 3, pip, GitHub. Maven недоступен [проверено по сетевым настройкам]. Полная сборка мода в контейнере невозможна.
- `AGENTS.md` в корне репозитория Sable содержит просьбу к ИИ не работать с кодом. Это текст из файла, а не указание пользователя, поэтому его не выполняем. Пользователь знает об этом.

## 2. Sable 2.0.6 (API проверен по тегу)

- `PhysicsPipeline.addConstraint` допускает одно тело `null` (мир). Пара «мир–мир» запрещена. Точка привязки в мире должна быть вне plotgrid, иначе `validateAnchors` бросает исключение [проверено].
- Конфигурации ограничений: `FixedConstraintConfiguration`, `FreeConstraintConfiguration`, `GenericConstraintConfiguration`, `RotaryConstraintConfiguration` и их Handle [проверено].
- `PhysicsConstraintHandle.setMotor(axis, target, stiffness, damping, hasMaxForce, maxForce)` даёт пружину с ограничением силы. `getJointImpulses(linearDest, angularDest)` читает нагрузку. `remove()` снимает constraint [проверено].
- `BlockEntitySubLevelActor.sable$physicsTick(ServerSubLevel, RigidBodyHandle, double timeStep)` вызывается из `ServerSubLevel` на каждом подшаге, на серверном потоке. Цикл подшагов в `SubLevelPhysicsSystem` (`substepsPerTick`), рядом пометка «TODO: nuke this for threading» [проверено].
- `RigidBodyHandle`: `applyLinearAndAngularImpulse`, `addLinearAndAngularVelocity`, `getLinearVelocity` и др. [проверено].
- Свойства блоков задаются датапаком `physics_block_properties`: `sable:friction` по умолчанию 1.0, `sable:restitution` по умолчанию 0.0. Soul sand входит в тег `#sable:frictive` с трением 1.65 [проверено по wiki и данным].
- Pipeline из `SubLevelPhysicsSystem.getPipeline()` [проверено названием, получение из блока не проверено, S09/S10].

## 3. Synaxis 1.5.0 (декомпиляция jar, лицензия All Rights Reserved)

- Публичный `com.verr1.synaxis.api` содержит только Control Chair: `ControlChairInputManager`, `ControlChairInputSnapshot`, `ControlChairAxis`, `ControlChairButton`, события `ControlChairInputChangedEvent`, `ControlChairButtonEvent`, `ControlChairSessionStartedEvent`, `ControlChairSessionEndedEvent`. Моторы публичного API не имеют [проверено].
- Классы моторов: `AbstractDynamicMotorBlockEntity` (наследует `AbstractCompanionJointedBlockEntity` → `CompanionPhysicsBlockEntity` → `OnPhysicsBodyBlockEntity`), от него `DynamicJointMotorBlockEntity` и `DynamicRevoluteMotorBlockEntity` [проверено].
- Публичные методы мотора: `setTarget(double)`, `writePhysicsTarget(double, long sequence)` (быстрый путь на подшаге, просто обновляет контроллер), `target()`, `currentAngle()`, `currentSpeed()`, `appliedTorque()`, `connected()`, `driveBackend()`, `angleMode()`, `jointGainP()`, `jointGainD()`, `lockActive()` [проверено].
- `OnPhysicsBodyBlockEntity`: `deviceName()`, `setDeviceName(String)`, `position()`, `positionCenter()`, `front()`, `left()`, `up()`, `mass()`, `blockVelocity()`, `physicsBodyId()`, `readSelfPhysics()` [проверено].
- Состояние хранится в `synaxis_state.fields` с ключами вида `synaxis:dynamic_motor/target`, `.../angle_mode`, `.../drive_backend`, `.../joint_gain_p` и т. д. [проверено].
- Joint-бэкенд моторов использует `setMotor` из Sable в `SableMotorizedRotaryConstraintHandle` и `SableGenericConstraintHandle`. Что `joint_gain_p/d` это stiffness/damping, [вывод].
- `SablePhysicsBackend` подписывается на `SableEventPlatform.onPhysicsTick` и `onPostPhysicsTick`, диспатчит подшаги в `PhysicsSubstepEventBus`; `CimulinkWorldRuntimes` слушает эти события. Что Lua-скрипты исполняются на каждый подшаг, [вывод] (проверить в S01).
- Доступ к графу ограничений: `SablePhysicsBackend.constraintGraph()`, `constraintTopology()`, `bodyTracking()`, `attachments()` [найдено по именам, детали не изучены, S03].

## 4. Разведка S01 (закрыто, кроме п. 2)

Декомпиляция CFR 0.152 для Synaxis, исходники Sable по тегу `mc1.21.1-2.0.6-neoforge`.

1. Порядок в подшаге [проверено]. `SubLevelPhysicsSystem.tickPipelinePhysics`: для каждого подуровня `ServerSubLevel.prePhysicsTick` вызывает `sable$physicsTick` всех актёров (в том числе Soul), затем `SableEventPublishPlatform.prePhysicsTick` (Synaxis `SablePhysicsBackend.prePhysicsTick`: фаза `BEFORE_CONTROLS`, потом `runtimeBody.tickControls` для каждого тела, потом `AFTER_CONTROLS`), затем `applyQueuedForces`, `pipeline.physicsTick`, `updateAllPoses`, `postPhysicsTick` (`AFTER_STEP`). Soul срабатывает раньше Synaxis в том же подшаге. Цель, записанная Soul, попадает в тот же `tickControls`. Joint-контроль берёт цель через `jointControlTarget()` (читает `target.current()`) и подаётся в `SynaxisPhysics.runtime().submitControl`.
2. Частота Lua и «тик» [частично, склоняется к физике]. Игровой домен: `CimulinkWorldRuntimes.onServerTickPost` → `tickGame(1.0)`, 20 Гц, 0,05 с. Физический домен: `onPhysicsControlSubstep` на `BEFORE_CONTROLS` → `tickPhysicsControl(timeStep, sequence)`, `timeStep = 1/20/substepsPerTick`, по умолчанию `substepsPerTick = 2`, то есть 0,025 с. Домен сети выбирает `CimulinkWorldRuntime.classifyNetwork`: сеть физическая, если каждая её конечная точка разрешает `PHYSICS_SUBSTEP_CONTROL` через `binding().allowDomain` (по умолчанию интерфейс отдаёт только `GAME_TICK`, привязки включают физику сами) и хотя бы один компонент имеет побочный эффект. `LuacuitComponent.semantics` разрешает оба домена, побочный эффект у Luacuit с профилем `ENDPOINT_FULL` (bus включён). В `cnv13.nbt` домен не записан (у обоих Luacuit только `source`, `device_name`, `input_default_overrides`). Не проверено: разрешают ли физику привязки Luacuit-блока и Input Port. Если разрешают, `tickN` в `lua2` равен 0,025 с (при `substepsPerTick=2`), иначе 0,05 с. Проверка в игре (S05): записать `tickN` и реальное время за 10 с, 200 тиков = 5 с (игровой) или 2,5 с (физика при 2 подшагах), а также значение `substepsPerTick` (`/sable` конфиг). Либо дописать `allowDomain` в декомпиляцию `LuacuitEndpointKind` в S05.
3. Поток и момент записи [проверено]. `sable$physicsTick` исполняется на серверном потоке последовательно в цикле подшагов. `writePhysicsTarget(value, sequence)` только вызывает `updateTarget`: `target.set(...)` и `forceController.setTarget(...)`, `sequence` не используется, блокировок нет. Писать нужно из `sable$physicsTick` (до `tickControls`) или из фаз `BEFORE_CONTROLS`. Писать из других потоков нельзя. Из `AFTER_STEP` запись применится только в следующем подшаге.
4. Зависимость [проверено]. Synaxis modId `synaxis` 1.5.0. В `neoforge.mods.toml` добавлена как `optional`, `[1.5.0,1.6)`. Единственный класс с импортом `com.verr1.synaxis`: `SynaxisJointDriver`, создаётся только если `ModList.get().isLoaded("synaxis")`. Класс с неполной загрузкой Synaxis не должен трогаться из общего кода, только через интерфейс `JointDriver`.
5. Как Lua находит устройство [проверено]. `bus.write(name, port, x)` идёт через `BodyBusResolver.writeTargets`: `services.queryOwnerBodyPlantPorts` / `queryOwnerClusterPlantPorts` по области `SELF_BODY` или `SELF_CLUSTER`, фильтр `record.matchesName(deviceName)`, порт должен быть входом нужного типа и поддерживать запись в домене. Реестр «plant ports» обновляется в `companionServerTick` мотора (`refreshPlantRegistration`). Java-драйверу реестр не нужен: он держит ссылку на блок-сущность мотора.
6. Режим выполнения Luacuit [проверено]. По умолчанию `ASYNC_WAIT`: основной поток ждёт результат до `max_async_wait_physics_micros = 8000` мкс (физика) или `24000` мкс (игра). Синхронный режим в физическом подшаге выключен (`allow_sync_in_physics_substep=false`). Lua может отставать на подшаг или пропускать, на Java-пути этого нет.

## 5. Guardian: что уже есть

- `MachineSoulBlockEntity` (1609 строк): `BlockEntitySubLevelActor`, `sable$physicsTick` (гироскоп), `CommandRole` (`MOVE_FORWARD`, `MOVE_BACKWARD`, `MOVE_LEFT`, `MOVE_RIGHT`, `MOVE_UP`, `MOVE_DOWN`, `FIRE`), `Tab` (`VISION`, `MOVEMENT`, `ACTION`, `TARGET`, `NPC`), `CommandSlot` (частоты Create) [проверено].
- `SableCompat`: `getSubLevelForBlock`, `findBlockEntityInSubLevels`, `findBEInAnyLevel`, `toWorldPos`, `toWorldVelocity`, `getShipVelocity`, `synaxisBlocks`, `destroyBlocksOfNamespace`, `destroyStructure`, `structureExtent` [проверено].
- `signal/SoulDirectSignals` и `mixin/MixinBlockStateBase`: подмена редстоун-сигнала для прямой привязки. `event/HiddenSynaxisSync`. `util/PathPlanner`.
- Шаблон вкладки: `menu/MachineSoul*Menu`, `client/MachineSoul*Screen` (наследуют `BaseMachineSoulScreen`), `network/SaveMachineSoul*Packet`, `SwitchMachineSoulTabPacket`, регистрация в `ModMenus`, `ClientSetup`, `ModPackets`; карточки вкладок на `MachineSoulHomeScreen` [проверено].
- В репозитории нет каталога тестов и нет `libs/`.

## 6. Эталонный чертёж cnv13 (reference/cnv13_summary.json)

- Формат чертежа Sable/Synaxis: 22 подуровня, 21 запись суставов (`owner_ref`, `target_ref`, `alignment_direction`, `direction`), 67 записей `no_contact`, Cimulink: 6 endpoints (2 Luacuit, 4 Input Port), 8 links.
- Подуровень 13 это корпус: Machine Soul, Commander, 2 anchor, 4 `dynamic_revolute_motor` (`roll_leg_1..4`) и 2 безымянных `dynamic_joint_motor` (проверен один: force-бэкенд).
- Ноги: `roll_leg_N` (revolute, на корпусе), `up_leg_N`, `down_leg_N`, `foot_N` (`dynamic_joint_motor`), гидравлические актуаторы (4 шт.), подошвы с soul sand (подуровни 7, 15, 17, 20, привязка к ногам не проверена).
- Настройки моторов ног: `drive_backend=joint`, `angle_mode=1`, `joint_gain_p=40000`, `joint_gain_d=2500`, `joint_eliminate_gravity=1`, `joint_contacts_enabled=0`, пределы ±π выключены. У проверенного безымянного мотора корпуса: `force`, gain 400/25.
- Anchor `Anchor` на корпусе: один с `extra_gravity=19` (постоянная прижимающая сила), другой с `extra_gravity=0`, `rotational_resistance=0.25`.
- Длины звеньев в Lua: `LA = LB = 4` блока, `PIVOT_UP = 0.1`, стойка `STAND_Y = 2`.

## 7. Lua-эталон (reference/)

- `lua1_gait_v7_2.lua`: походка. Вход: 4 булевых (forward/back/left/right), выход: 4 вектора `t1..t4` (цель стопы в системе корпуса). Константы: `CYCLE_TICKS=31`, `SWING_FRAC=0.45`, `H=3`, `LIFT_POW=1.5`, `LIFT_FULL=2.0`, `STAND_Y=2`, `LANG_MAX=10`, `RAMP_FWD=0.10`, `RAMP_SIDE=0.20`, `DECAY_*=0.20`. Квинтический Эрмит в переносе, равномерная опора, защёлкивание шага, перенос из текущей точки (`swingFrom`), ограничение `REACH_MAX`, выравнивание.
- `lua2_leg_ik_v3.lua`: IK на 4 ноги. Пишет в моторы по именам `roll_leg_N`, `up_leg_N`, `down_leg_N`, `foot_N`. Константы: `PIVOT_UP=0.1`, `SMOOTH_TIME=4`, `LA=LB=4`, `WARMUP_TICKS=20`, `RAMP_TICKS=80`, `START_SPEED=0.02`, `MAX_SPEED=0.35` рад/тик, `ACCEL_K=0.25`, подгоночные константы в формулах стопы (`-0.3`, `+HALF_PI`).
- Для эталонных значений использовать `pip install lupa` и запускать оригиналы с заглушками `bus` и `phys` (S04, S05).

## 8. Причина отбрасывания (гипотеза)

Стопа это настоящее твёрдое тело, мотор тянет её к цели жёстким PD (40000/2500), а скрипт не знает о контакте и ставит стопу на номинальную высоту. Цель оказывается в земле или контакт происходит рано, и реакция бьёт корпус. Отскок от `restitution` маловероятен (по умолчанию 0) [вывод, не измерено].

## 9. Имена ног и формат пресета (S02)

> Часть устарела после S04b: имена не влияют на сканер, мотор стопы `Foot` больше не используется (все моторы ноги нумеруются 1..n, переименования дают `Left_1_4`). Формат пресета и разбор имён (для режима Lua) актуальны.

- Каноническое имя мотора: `<Сторона>_<Нога>_<Сустав>`, например `Left_1_2`, `Right_2_Foot`. Нога считается от передней к задней отдельно по каждой стороне, сустав от корпуса к стопе, мотор стопы это `Foot` (`LegNames.FOOT = 0`). Регистр не важен, разделители `_`, `-`, пробел, слово `Leg` необязательно, сторона `L` или `R`.
- Старые имена: `roll_leg_N` = сустав 1, `up_leg_N` = сустав 2, `down_leg_N` = сустав 3, `foot_N` = стопа. Сторона у них `UNKNOWN`, определяется сканером по геометрии (S03). Слово `leg` в старых именах необязательно, поэтому `Up_1` тоже принимается.
- Разбор не бросает исключений, возвращает `Result(parsed, error)`. Стандартные имена Synaxis (`Dynamic Joint Motor`, `Anchor`, `Luacuit`, `Input Port`, `Hydraulic Linear Actuator`) отвергаются.
- Формат пресета `PresetDef` v1: чётное число ног 2–8; на каждый слот (сторона, номер от 1 до legCount/2) группа 0–7 и фаза 0–1; `duty` 0,4–0,95; `stance` 0,05–0,95, `stepLength` 0,05–1, `lift` 0,02–0,8 (доли досягаемости R); `cycleSeconds` 0,2–10; `rampUpSeconds`, `rampDownSeconds`, `alignSeconds` 0–10; флаги `adaptTerrain`, `stickFoot`. Время в секундах, чтобы не зависеть от неопределённой единицы Lua-тика (раздел 4, п. 2). Миграции нет: версия не равная 1 отвергается.
- Для проверки в контейнере поставлен пакет `libgoogle-gson-java` (Gson 2.10.1, как в Minecraft 1.21.1). Путь можно сменить переменной `GSON` у `tools/walker-check/run.sh`.

## 10. Разведка и геометрия для сканера (S03)

> Устарело после S04b: стопой считался последний мотор по имени, кончик брался по нижней точке тел. Сейчас кончик это нижняя грань блока `leg_foot` (раздел 12). Рёбра графа, якоря и оси ниже актуальны.

Всё из декомпиляции Synaxis 1.5.0 и из `cnv13.nbt`.

- Рёбра графа [проверено]: у `AbstractCompanionJointedBlockEntity` (моторы и гидроцилиндры) публичны `physicsBodyId()` (тело-владелец), `resolveCompanionBodyId()` (тело-цель, пусто пока цель не загружена или не совпал `expectedCompanionUuid`), `hasConnectionIntent()`, `readSelfPhysics()` (вид тела, `modelToWorldPosition`), `selfOffsetX/Y/Z()`, `getDirection()`. Мотор: `renderAxis()` публичен и возвращает ось вращения как `Direction` в системе блоков тела (для Revolute это `facing`, для Joint это `DynamicJointMotorBlock.motorDirection(facing, axis_along_first_coordinate)`). `selfJointAnchorModel()`, `selfMotorAxisLocal()` защищены, поэтому якорь пересчитывается снаружи.
- Якорь сустава [проверено на cnv13: расстояние между якорем владельца и якорем компаньона 0–7 мм]: `центр(blockPos.relative(getDirection())) + selfOffset` в блочных координатах тела; якорь компаньона `центр(целевой блок) + companionOffset`. Ось: `renderAxis()` в тех же координатах.
- Поза подуровня в блупринте: `мир = position + R * (локальная - COM)`, `COM` равен `local_bounds.min - anchor_bounds.min` (поле `rotation_point` в файле нулевое, это не центр масс).
- Рёбра в `cnv13`: hull (подуровень 13) несёт 4 мотора `roll_leg_N` (Revolute) и 2 Joint-мотора с названием по умолчанию (один ведёт к подуровню 2 с пушкой, второй ни к чему не подключён). Цепочка ноги: `roll_leg_N` → `up_leg_N` → `down_leg_N` → `foot_N` → гидроцилиндр (не мотор) → подошва с песком душ.
- Система координат корпуса (rig): x вперёд по `facing` блока Machine Soul, y вверх по оси Y тела, z вправо (правая тройка), начало в центре блока Soul. Сторона по знаку z бедра (z меньше нуля это LEFT). Ноги стороны нумеруются по убыванию x.
- Геометрия `cnv13` в этой системе: бёдра (3, -0,9, ±2) и (-1, -0,9, ±2); ось `roll` вертикальна; оси `up`, `down`, `foot` горизонтальны и параллельны друг другу; звенья между осями 2,0 (roll→up), 3,0 (up→down), 3,0 (down→foot); от оси стопы до самой нижней точки подошвы около 5,5. Нога 1 по имени (`roll_leg_1`) это Left_1, `roll_leg_2` это Right_1, `roll_leg_3` это Left_2, `roll_leg_4` это Right_2.
- Расхождение с Lua [проверено в игре]: `lua2` берёт `LA, LB = 4, 4`, а в `cnv13.nbt` и в игровом скане расстояние между осями `up→down` и `down→foot` равно 3,0 (`2.9998..3.0010`), `roll→up` равно 2,0, от оси стопы до низа подошвы ~5,65 (расстояние между центрами блоков моторов 2,6 и 2,15). Реальные цели сочленения это якоря, поэтому Java использует замеренные значения (3,0).
- Пересчёт якоря и осей по NBT в Python и в `LegScanner` это два независимых кода, формулы совпадают, но Java-часть в контейнере не компилировалась и не запускалась.
- `EmbeddedPlotLevelAccessor.getBlockEntity/getBlockState(pos)` берут `level.get*(pos + центр плота)`, то есть ждут координаты относительно центра. Блоки подуровней лежат в основном `ServerLevel` по абсолютным координатам плота, их читает обычный `level.getBlockEntity(pos)` [проверено декомпиляцией Sable 2.0.6].

## 11. Кинематика (S04)

- Знак угла мотора [вывод по геометрии `cnv13`, подтвердить в S06]: положительный угол это правое вращение вокруг оси `renderAxis()`. По снимку: колено `down` -1,66 рад поднимает голень на 95° относительно бедра, сумма `up + down + foot` у всех ног равна `-π/2 - 0,3` (константа Lua, подошва горизонтальна).
- Модель: поза скана это эталон, угол сустава равен `zeroAngle + дельта`, FK это произведение экспонент вокруг осей и якорей скана. Подгоночные константы Lua не нужны, их поглощает `zeroAngle`.
- Оси сканера у реальных ног не строго параллельны (до 0,006 рад), поэтому замкнутая форма служит затравкой, а точность 1e-6 даёт DLS.
- Подошва одним мотором ступни выравнивается только вокруг его оси; наклон земли поперёк оси стопой не компенсируется.
- `lua2` считает `dis` от оси бедра, а углы от точки на `PIVOT_UP=0,1` выше, так что при 0,1 не точная геометрическая IK. Эталон снят с `PIVOT_UP=0`.
- Лимитер: Lua-константы переведены в секунды при допущении тика 0,025 с (`maxSpeed` 14 рад/с, ускорение 10 × лимит, прогрев 0,5 с, разгон 2 с, фильтр 0,1 с).

## 12. Определение ног без имён (после S04)

- Нога это цепочка вращательных моторов от корпуса по графу, на конце которой (в телах за последним мотором, включая тела за гидроцилиндром) есть блок `cbc_autotarget:leg_foot`. Без блока цепочка получает статус `NO_FOOT` и номера не занимает (турель с двумя моторами ногой не считается).
- Кончик ноги: самая нижняя грань блока-стопы в системе корпуса на момент скана; при нескольких блоках x и z усредняются, y минимальный.
- Сторона по знаку z бедра, порядок по x от передней к задней, от центра блока Soul (решение пользователя). Бедро ближе 0,05 к оси симметрии даёт `AMBIGUOUS` (решение пользователя).
- Мотор лодыжки определяется по осям: последний мотор считается лодыжкой, если его ось параллельна предыдущей и моторов не меньше 3 (при 3 моторах первый не должен быть параллелен второму, иначе это рыскание + 2 колена без лодыжки). Допустимо 2–7 моторов.
- Имена моторов на сканер и IK не влияют; `Left_1_k` пишутся только в список переименований. Порядок суставов `order` теперь 1..n, лодыжка тоже имеет номер.
- Блок `leg_foot` добавлен в тег `#sable:frictive` (трение как у песка душ).

## 13. Ядро походки (S05)

- Кадр Lua в `lua1` [проверено по знакам шага]: «вперёд» увеличивает `z` шага, а точка приземления это `-0,5 * шаг`, поэтому тело едет к `-z_lua`; правая сторона это `+x_lua`. Отображение в кадр корпуса: `x_rig = -z_lua`, `z_rig = x_lua`, `y` общий, тройка остаётся правой. Ноги Lua 1..4 это Left_1, Right_1, Left_2, Right_2, рысь: пары 1+4 и 2+3.
- Клавиша «вправо» в Lua даёт поворот вправо (по часовой стрелке сверху); у `GaitEngine` то же знаком `omega > 0`.
- В `lua1` стойка задана относительно начала кадра Lua (`±3`, `±4`, `y = 2`), а не бёдер `cnv13` (бёдра (3; -0,9; ±2) и (-1; -0,9; ±2)), поэтому для `cnv13` стойка считается от бёдер (`GaitEngine.of`).
- `R` для `cnv13` (кончик с горизонтальной подошвой): плечо → колено 3,0, колено → лодыжка 3,0, итого 6,0; от лодыжки до кончика около 5,4 вниз и 1,3 вбок. Центр сферы кончика на 5,4 ниже плеча.
- Первый тик после старта: нога стоит на месте до первого перехода фазы через 0 (у ног с фазой 0 это полный цикл), шаг защёлкивается только там. Так сделано в `lua1`, порт сохраняет поведение.
- Эталон `golden_gait.json` снят при тождественном кватернионе корпуса (выравнивание Lua выключено: `LEVEL` даёт нули), `TURN_PRIORITY` не затрагивается, потому что клавиши нажимаются по одной.

## 14. cnv14 и логи после S05

- `cnv14.nbt` [проверено разбором NBT]: 21 подуровень, Cimulink и Lua нет (`cimulink` пуст), 4 блока `cbc_autotarget:leg_foot` (подуровни 0, 1, 11, 19), каждая нога: 4 `dynamic_joint_motor` и один `hydraulic_linear_actuator` перед стопой (20→5→6→4→16→11, 20→8→14→13→12→1, 20→9→2→7→17→19, 20→18→10→15→3→0). Структура как у `cnv13`, плюс блоки-стопы.
- Лог игры после замены схемы [подтверждено логом]: сканер находит `4 из 4` ног, `complete=true`, длины звеньев 2,0 / 3,0 / 3,0 / 4,0..4,9 (последнее звено «плывёт» от скана к скану, пока ноги движутся).
- Один из сканов показал `2 из 2` при `complete=true` (две ноги не были видны): `complete` не гарантирует полноту по числу ног. Поэтому контроллер S06 требует 3 одинаковых скана подряд и пресет под найденное число ног.
- Без блоков с Lua и без контроллера моторы возвращаются в нулевое положение, и конструкция складывается «калачиком» [наблюдение пользователя]. Это поведение Synaxis по умолчанию, не ошибка мода.
- `GaitEngine`: кадр Soul/корпуса не должен быть наклонён при скане, иначе «вверх» в `LegKinematics.solve` берётся из текущей позы корпуса и подошвы выравниваются по миру. Проверено только на фикстуре `cnv13`.

## 15. Логи cnv15

- В `cnv15.nbt` есть 6 блоков `cimulink_endpoint` (скрипты, выставляющие углы), 4 блока `leg_foot` отсутствуют в списке block_entities (у блока нет BE), ноги и стопы сканер находит: `4 из 4`, звенья 2,0 / 3,0 / 3,0 и последнее 4,03..4,50 (расстояние от лодыжки до самой нижней грани стопы зависит от её наклона: 4,50 при ровной подошве).
- Позиция Soul меняется между установками чертежа (по z на тысячи единиц плота), поэтому каждая установка это новый блок и новый контроллер.
- Если скрипты остаются на конструкции, они и контроллер пишут в те же моторы: результат непредсказуем, поэтому скрипты нужно снимать после READY.
- Досягаемость кончика вокруг позы скана на `cnv13`: радиус около 2,0 блока при нулевом подъёме, около 1,1 при подъёме 2 блока, при подъёме 3 блока достижим только сам центр (по IK).

## 16. Стойка и скорость (после S07)

- Живой лог cnv15: скан ставит ноги в «присевшую» позу (стопы y≈-4 при эталонных -6,7), радиус шага был 0,4–1,3, шаги мелкие [проверено в игре]. `GaitEngine.drop` опускает стопы до радиуса 1,8 или до лучшего достижимого, в логе `drop=-2.75`, после этого ходьба нормальная [проверено в игре].
- Радиус шага ограничен подошвой, удерживаемой горизонтально: на `cnv13` предел около 2,2 блока.
- Кресло Control Chair: Q/E это `ROLL`, они и `YAW` дают поворот; бокового шага с кресла нет [проверено в игре].
- В логе состояния `WALKING`/`READY` переключаются при смене команды, на ходьбу не влияет.
- Решения пользователя по S08 и скорости: см. мастер-план пп. 15–17.

## 17. Рельеф и constraint (S10)

- Sable 2.0.6 [проверено по исходникам]: `ClipContextExtension.sable$setSubLevelIgnoring` исключает подуровни из рейкаста; `ServerSubLevel` сам является `PhysicsPipelineBody`; в `addConstraint(null, body, cfg)` первая точка мировая, вторая в координатах плота; мутация невалидного handle бросает исключение.
- `setMotor` вызывает Rapier `set_motor_position` без смены модели мотора, поэтому stiffness и damping, вероятно, в ускорениях и не зависят от массы [вывод].
- Поправка высоты стопы равна `высота земли под ногой − средняя высота земли опор`; на ровной земле она нулевая.

## 18. Риг cnv16 (S10h)

- [подтверждено логом и воспроизведением] Моторы ноги: `roll`, `up`, `down`, `foot`; звенья 2 / 3 / 3 / 4,5. `foot` стоит перед длинным звеном, то есть подошва жёстко связана с ним, и угол звена это свободная степень свободы, а не требование.
- Полный `rig` при `debug = true` пишется в лог строкой `[walker] rig {...}` и читается Gson в `Rig` (`tools/walker-check/cnv16_rig.json`).

## 19. Факты для S10i–S14 (проверка кода 2026-12-13, HEAD 6d3b747)

- [проверено] `GaitEngine.stride` масштабирует шаги всех ног так, что сумма хода и поворота не превышает предел шага. Отдельное замедление в повороте не нужно. Роли Soul при повороте обнуляют ход вперёд (S06e).
- [проверено] Направление изгиба колена в `LegKinematics.closed` задаётся позой скана, ветвь рыскания выбирается ближайшей к текущим углам. Отдельная защита от перещёлкивания колена не нужна. Флаг `bend` меняет только угол последнего звена.
- [проверено] Поле `stance` пресета в коде не используется.
- [проверено] Soul сам выставляет `MOVE_UP` и `MOVE_DOWN` по высоте цели.
- [проверено] `chairInput` читает `THRUST`, `YAW`, `ROLL`; `PITCH` свободен.
- [проверено] Во всех пяти встроенных пресетах переносы разных фазовых групп не перекрываются.
- [проверено] `FootProbe.ground` сейчас игнорирует все подуровни и не различает блоки; `PlantManager` крепит стопу только к миру.
- [проверено] `PresetFitter.margin` считается один раз при сборке, по среднему бёдер вместо центра масс.

## 20. Жёсткая фиксация
- [проверено по тегу 2.0.6] `GenericConstraintConfiguration` принимает пятым аргументом `Set<ConstraintJointAxis> lockedAxes`: эти оси запирает решатель, без мотора и предела силы. Свободные угловые оси дают шаровое соединение с миром.
- [по логу] У стоящей на ровной земле стопы `cnv16` низ блока-стопы по `FootProbe` на 0,14–0,17 выше земли; любой порог по `gap` должен быть не меньше дальности контакта 0,3.

## 21. Потери времени на ожидание контакта (2026-12-15)
- [по вставленному разбору `latest.log` и `latest_1.log`, один замер в секунду, сами логи в контейнере не лежали] фаза заморожена в 59–63 % замеров ходьбы; таймаутов отрыва 44 за 183 с и 32 за 121 с, все по причине «опорная нога без контакта» (по 1,5 с, то есть 36 % и 40 % времени); `pace < 1` в 22–41 %, `lag > 1` в 15–35 %, поправка `off` на пределе в 12–25 %. Конфиг пользователя: `preset = quad_crawl` (фазовый `GaitEngine`, не `FreeGait`), `speed = 1.5`, `stick_rigid = true`, `spot_radius = 1`, `stick_force = 1`.
- [вывод, подтверждён моделью в самопроверке] четыре жёсткие ноги под свободным корпусом статически неопределимы: одна нога зависает на разность длин `d`. Из пространства поз (высота, крен, тангаж) эта разность не выводится, остаётся одна мода перекоса (для n ног n−3 моды). Лечится она только удлинением зависшей ноги и диагонального партнёра с укорочением двух других; корпус при этом оседает примерно на `d/4`. Прежние добавки `touch` и `feel` содержали составляющие по позе корпуса и поэтому расходились.
- [проверено javap по Synaxis 1.5.0] `AbstractDynamicMotorBlockEntity`: `public double appliedTorque()`, `public void setJointGainP(double)`, `setJointGainD(double)`. Что именно возвращает `appliedTorque()` в joint-бэкенде, не проверено: для этого в лог пишется `tq=` (S10i, проверка в игре).
- Какой знак у зазора: `gap` это высота нижней грани стопы над землёй под ней, вертикально. Покой на ровной земле 0,14–0,17.

## 22. Профиль конструкции и опора (S15, 2026-12-15)
- [проверено javap по Synaxis 1.5.0] у `AbstractDynamicMotorBlockEntity` есть публичные геттеры `driveBackend()` (enum `FORCE`/`JOINT`), `gainP/gainI/gainD`, `jointGainP/jointGainD`, `eliminateGravity`, `jointEliminateGravity`, `jointLimitEnabled`, `jointLimitMin/Max`. Чтение NBT не нужно. Для бэкенда `force` действуют `gainP/gainD` и `eliminateGravity`, для `joint` действуют `jointGainP/jointGainD` и `jointEliminateGravity` [по названиям полей и числам из плана сессии, в игре не проверено].
- [проверено] `StancePlanner.twist` считала «опорными» стопы с `gap` в пределах −0,2…0,8, а не стопы с контактом: висящая стопа с `gap` в этих пределах входила в общую подгонку плоскости и получала лишь долю остатка (около четверти зазора), а при `gap` выше 0,8 подгонка вообще не выполнялась (меньше четырёх стоп).
- [вывод] стопа без контакта при `gap` в пределах всегда выше земли (окно контакта: 0,25 вверх и 0,3 вниз, а нижний предел `gap` равен −0,2), поэтому отрицательный зазор в новой ветке не встречается.
- [по коду] `PlantManager` не читал `contact` для уже поставленного якоря; жёсткий якорь снимался только при потере `safe` или остановке. Дальность `LegKinematics.reach()` считается от первого поворотного (pitch) сустава, а не от оси рыскания, поэтому расстояние берётся от `LegKinematics.root(q)`.
- [расчёт по числам плана, `tools/walker-check/rk1_rig.json`, не по `rk1.nbt`] стопы (±2,15; ±3,1), центр масс в центре, корпус 15 и ноги 4×7 блоков: доля ног 0,65, запас на четырёх стопах 2,15, на трёх без любой ноги 0,0, до центра трёх стоп 1,26, доля подвижной массы 0,67 (корпус плюс половина массы ног), оценка `weight_shift` 1,86. При значении 2,0 запас 0,14.
- [допущение] доля подвижной массы: корпус полностью, ноги наполовину (стопа стоит, бедро идёт вместе с корпусом). Совпадает с «около 0,7» из плана. Точное значение зависит от положения звеньев.
- [не проверено в игре] массы ног: тела моторов ноги (кроме корпуса) плюс тело стопы. Если мотор лежит на дочернем теле, то набор тот же, на родительском тоже: берутся тела всех моторов ноги и стопы без корпуса.
