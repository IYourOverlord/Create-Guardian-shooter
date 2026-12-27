# PROJECT_INDEX — Create: Guardian-Shooter (`cbc_autotarget`)

- **Verified**: 2026-12-28 (walker and counts only) | **Git**: `505dfc8` + wave 6 cleanup | **Sources**: 145 Java (`134 main + 11 test`), 106 resources/templates (`251` total in `src/`)
- **Stack**: MC `1.21.1` / NeoForge `21.1.227` / Java `21` / Parchment `1.21.11-2025.12.20` / Create `6.0.10` / CBC `5.11.7` / opt. Sable & Synaxis | **Root**: `com.yourname.cbcautotarget`

## Shards (`docs/index/*.md`)

| Shard | Packages / Scope | Files | When to read |
| :--- | :--- | :--- | :--- |
| [core.md](docs/index/core.md) | root registries, `api/`, `block/`, `CartridgeCollector*`, `compat/`, `event/` | 22 | Registration, public API, block interactions, Sable compat, events |
| [targeting.md](docs/index/targeting.md) | `Controller*`, `Commander*`, `MachineSoul*`, `filter/`, `signal/`, `util/`, `test/` | 18 | Turret aim/ballistics, LoS, pathing, filters, direct redstone signals |
| [walker.md](docs/index/walker.md) | `walker/**` (runtime, core, scan, drive, terrain, model) | 25 | Synaxis walker scanning, IK, kinematic gait, routing |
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
- **Walking**: `MachineSoulBlockEntity.serverTick` -> `WalkerController` (`LegScanner` -> `RigBuilder`) -> limbs; `physicsTick` -> `CarryTest` -> `SurfaceRoute` -> `WalkGait` (`LegKinematics`) -> `CarryPose` teleport + `SynaxisJointDriver`.
- **UI & Binding**: `MachineSoulBlock` / `MachineSoulLinkInteractionHandler` -> `OpenMachineSoulHomePacket.openFor` -> `SwitchMachineSoulTabPacket` -> `BeginSoulDirectBindPacket` -> `SoulDirectBindHandler.onRightClickBlock` -> `SoulDirectSignals`.
