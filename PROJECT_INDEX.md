# PROJECT_INDEX — Create: Guardian-Shooter (`cbc_autotarget`)

- **Verified**: 2026-12-27 (walker and counts only) | **Git**: `b5dd53e` + wave 6 | **Sources**: 169 Java (`151 main + 18 test`), 111 resources/templates (`280` total in `src/`)
- **Stack**: MC `1.21.1` / NeoForge `21.1.227` / Java `21` / Parchment `1.21.11-2025.12.20` / Create `6.0.10` / CBC `5.11.7` / opt. Sable & Synaxis | **Root**: `com.yourname.cbcautotarget`

## Shards (`docs/index/*.md`)

| Shard | Packages / Scope | Files | When to read |
| :--- | :--- | :--- | :--- |
| [core.md](docs/index/core.md) | root registries, `api/`, `block/`, `CartridgeCollector*`, `compat/`, `event/` | 22 | Registration, public API, block interactions, Sable compat, events |
| [targeting.md](docs/index/targeting.md) | `Controller*`, `Commander*`, `MachineSoul*`, `filter/`, `signal/`, `util/`, `test/` | 18 | Turret aim/ballistics, LoS, pathing, filters, direct redstone signals |
| [walker.md](docs/index/walker.md) | `walker/**` (runtime, core, scan, drive, terrain, preset, model) | 38 | Synaxis walker scanning, IK, gaits, balance, pinning, presets |
| [ui.md](docs/index/ui.md) | `client/**`, `client/renderer/**`, `menu/**` | 32 | Screens, BERs, menus, ghost frequency slots, hidden-block render |
| [network.md](docs/index/network.md) | `network/**` (`ModPackets` + 35 payloads) | 36 | Client-server packets, tab switching, filter/whitelist sync |
| [resources.md](docs/index/resources.md) | `CBCAutoTargetConfig`, `mixin/`, `resources/`, `templates/` | 4 + 111 | Server config, mixins, recipes, tags, loot tables, assets, walker JSON |

## Key Constants & Boundaries

| Domain | Constant / Limit | Value | Where |
| :--- | :--- | :--- | :--- |
| Controller tiers | `ControllerBlock.TIER_RADII` | `{25, 50, 100, 200}` blocks | `docs/index/core.md` |
| Commander link | `CommanderBlockEntity.COMMANDER_RADIUS` | `20` blocks (world / sublevel / contraption) | `docs/index/targeting.md` |
| MachineSoul bounds | `detectionRadius` / `keepDistance` / `FOV` | `5..128` (def `30`) / `0..64` / `1..90°` | `docs/index/targeting.md` |
| Direct redstone | `SoulDirectSignals.STRENGTH` / bind timeout | `15` / `1200` ticks | `docs/index/targeting.md` |
| Destroy queue | `BlockDestroyQueue.BUDGET_NS` | `2_000_000` ns/tick, `10`t rescan, `20` rounds | `docs/index/core.md` |
| Walker naming | `LegNames` joint scheme | `L<n>.<j>` / `R<n>.<j>` (`0` = `LEG_FOOT`) | `docs/index/walker.md` |

## Core Runtime Flows

- **Cannon Auto-Target**: `CommanderBlock` redstone -> `CommanderBlockEntity.broadcastActivate` -> `ControllerBlockEntity.applyFromCommander` -> `scanForTarget` (`TargetFilterData` + `LineOfSightUtil`) -> `BallisticSolver.solve` (+ `ShipAimSolver` if Sable) -> `tickYaw`/`tickPitch` -> `requestFire` + `fireFrequency` peer volley.
- **MachineSoul AI & Signal**: `MachineSoulBlockEntity.serverTick` -> `doScan` (`ServerPlayer` / `CommanderHit` / `LivingEntity`) -> `steer` (`SableCompat.structureExtent` + `Ground` + `PathPlanner`/`HeadingPicker`) -> `Create RedstoneLink` or `SoulDirectSignals.activate` -> `MixinBlockStateBase.getSignal`.
- **Synaxis Walker Loop**: `MachineSoulBlockEntity.serverTick` -> `WalkerController.serverTick` -> `LegScanner.scan` (`RigBuilder.build`) -> `GaitEngine`/`FreeGait` -> `WalkerController.physicsTick` (`StancePlanner` + `FootPlan` + `PlantManager` + `LegKinematics` + `SynaxisJointDriver`).
- **Kinematic walking** (`walker.carry_test`): `MachineSoulBlockEntity` -> `CarryTest.physicsTick` -> `SurfaceRoute` -> `WalkGait` (`LegKinematics`) -> `CarryPose` teleport + `SynaxisJointDriver`; replaces the Walker Loop above while walking.
- **UI & Binding**: `MachineSoulBlock` / `MachineSoulLinkInteractionHandler` -> `OpenMachineSoulHomePacket.openFor` -> `SwitchMachineSoulTabPacket` -> `BeginSoulDirectBindPacket` -> `SoulDirectBindHandler.onRightClickBlock` -> `SoulDirectSignals`.
