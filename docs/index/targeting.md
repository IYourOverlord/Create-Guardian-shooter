# Targeting & Navigation Shard (`docs/index/targeting.md`)

Scope: cannon/commander/soul runtime AI, target filters, direct redstone signals, ballistics/LoS/pathfinding utilities, and util self-checks (18 `.java` files).

## Core BlockEntities (`com.yourname.cbcautotarget.blockentity`)

- **ControllerBlockEntity** `[be, 1672L]` — Implements `ControlPitchContraption.Block`; assembles adjacent CBC cannons on redstone, transfers munitions (`TRANSFER_INTERVAL = 10`), scans entities/commanders, solves lead ballistics, slews yaw/pitch (`24.0` deg/tick max), and coordinates `fireFrequency` volleys (`5.0` block peer radius).
  - `api`: `PITCH_TOLERANCE`, `serverTick(...)`, `clientTick(...)`, `applyFromCommander(TargetFilterData, boolean, BlockPos, UUID)`, `receiveBroadcastFire()`, `disassembleAllCannons()`, `setActive(boolean)`, `setFireFrequency(int)`, `getControllersInDimension(...)`, `isFilled()`, `getGuardian()`, `setGuardian(ItemStack)`, `clearInventory()`
  - empty aquariums never activate, assemble or accept commander updates
  - indirect fire (`IndirectFire`, button `M`): big cannons only; ammo profile re-read whenever the loaded round changes, `ArcSolver` aim, arc clearance check, per-cannon in-flight lock
- **CommanderBlockEntity** `[be, 432L]` — Dimension-indexed commander (`COMMANDER_REGISTRY`); broadcasts activation/deactivation/filter updates to controllers within `COMMANDER_RADIUS = 20` (main level, Sable sublevels, Create contraptions) and resolves hostile-commander hits.
  - `api`: `COMMANDER_RADIUS`, `findCommandersInRadius(...)`, `broadcastActivate()`, `broadcastDeactivate()`, `broadcastFilterUpdate()`, `getWorldPos()`, `generateRandomAllianceKey()`, `getFilterData()`
- **MachineSoulBlockEntity** `[be, 1510L]` — Implements `BlockEntitySubLevelActor`; drives `WalkerController`, stabilizes Sable hull roll/pitch/yaw via angular impulses, scans targets (`5..128`, def `30`), plans paths (`Ground`/`PathPlanner`/`HeadingPicker`), and emits Create `RedstoneLink` or `SoulDirectSignals` (`MOVE_*`, `FIRE`).
  - `api`: `CommandRole`, `Tab`, `CommandSlot`, `DirectTarget`, `DEFAULT_DETECTION_RADIUS = 30`, `serverTick(...)`, `sable$physicsTick(...)`, `assignSlot(...)`, `toggleDirectTarget(...)`, `setTargetSearchActive(boolean)`, `setWalkerNative(boolean)`, `setGyroStabilizationActive(boolean)`

## Filters & Signals (`filter/`, `signal/`)

- **TargetCategory** `[enum, 21L]` — Bitmask flags (`HOSTILE`, `PASSIVE`, `PLAYERS`, `NEUTRAL_ENTITIES`, `ENEMY_COMMANDERS`, `ALL_MASK`).
  - `api`: `mask()`, `ALL_MASK`
- **TargetFilterData** `[filter, 182L]` — Evaluates entity/player/commander hostility, player whitelist (`MAX_WHITELIST_SIZE = 50`), ally proximity checks, and priority threats; serializes to NBT.
  - `api`: `isAllowed(Entity)`, `isNearAlly(Entity, Level)`, `isCommanderHostile(...)`, `isPriorityThreat(Entity)`, `addToWhitelist(String)`, `saveToNBT(CompoundTag)`
- **CommanderFilterData** `[filter, 70L]` — Stores normalized friendly commander `AllianceKey` set (`MAX_FRIENDLY_SIZE = 50`, `MAX_KEY_LENGTH = 64`).
  - `api`: `normalize(String)`, `isFriendly(String)`, `addFriendly(String)`, `replaceFriendlyIds(Collection<String>)`, `saveToNBT(CompoundTag)`
- **WhitelistMode** `[enum, 15L]` — MachineSoul player-list behavior: `TARGET`, `IGNORE`, `FOLLOW`.
  - `api`: `fromId(int)`, `id()`
- **SoulDirectSignals** `[signal, 98L]` — Per-level refcounted direct weak-signal emitter (`STRENGTH = 15`) on bound block faces, read by `MixinBlockStateBase`.
  - `api`: `STRENGTH`, `Face`, `activate(Level, BlockPos, CommandRole, List<Face>)`, `deactivate(Level, BlockPos, CommandRole)`, `setBindings(...)`, `getSignal(Level, BlockPos, Direction)`, `hasActive()`

## Ballistics, LoS & Navigation Utils (`util/`)

- **BallisticSolver** `[util, 177L]` — Iterative lead solver (`LEAD_ITERATIONS = 8`) using closed-form vacuum pitch or Brent root-finding (`BRENT_MAX_ITER = 100`) with drag/gravity.
  - `api`: `YAW_TOLERANCE = 1.0`, `PITCH_TOLERANCE = 3.0`, `solve(...)`, `computeYawPitchDegrees(...)`
- **ShipAimSolver** `[util, 54L]` — Transforms world-space yaw/pitch and positions/velocities into Sable ship-local coordinates via `logicalPose()`.
  - `api`: `toLocalAim(double, double, ServerSubLevel)`, `toWorldPosition(Vec3, ServerSubLevel)`, `toWorldVelocity(Vec3, ServerSubLevel)`
- **ArcSolver** `[util]` — High-angle solver with exact CBC linear drag physics (no Minecraft classes); `solve`, `drift`, `horizontalAt`, `heightAt`.
- **CannonAngles** `[util]` — Converts elevation to/from contraption pitch, including cannons assembled pointing up or down (`swapPitch`); their yaw is the heading itself and has no mount-side sector.
- **LineOfSightUtil** `[util, 113L]` — Block-clip raycasts (center/feet/head) in main level or transformed into Sable sublevel local space.
  - `api`: `hasLineOfSightToEntity(...)`, `hasLineOfSightToEntityFromSubLevel(...)`, `hasLineOfSightToBlock(...)`, `hasLineOfSightToBlockFromSubLevel(...)`
- **BigCannonBreechFeeder** `[util, 75L]` — Feeds `BigCannonMunitionBlock` items into `CannonMountPoint.bigCannonInsert` and ejects spent cartridges from breech.
  - `api`: `feed(MountedBigCannonContraption, PitchOrientedContraptionEntity, ItemStackHandler)`
- **Ground** `[util, 52L]` — Whole-block terrain sampler with long-packed column cache for step/clearance checks (`surface`, `free`, `cellStep`).
  - `api`: `surface(double, double, double, double, double)`, `free(double, double, double)`, `cellStep(...)`
- **PathPlanner** `[util, 121L]` — Theta*-style line-of-sight A* grid/terrain planner with turning penalty and expansion cap; `Search.run(slice)` resumes across ticks, `nearest` moves a blocked goal to a free cell.
  - `api`: `plan(int, int, double, int, int, Grid, int, double)`, `plan(int, int, double, double, int, int, Terrain, int, double)`
- **HeadingPicker** `[util, 35L]` — Sweeps `±20°` increments (`8` steps) from `targetYaw` (with cached `hint`) to find a clear run length `>= max`.
  - `api`: `Pick`, `pick(DoubleUnaryOperator, double, double, int, double)`

## Self-Checks (`src/test/java/com/yourname/cbcautotarget/util/`)

- Standalone `main()` checks: `ArcSolverCheck`, `CannonAnglesCheck`, `GroundCheck` (37L), `HeadingPickerCheck` (17L), `PathPlannerCheck` (33L).
