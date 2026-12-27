# Walker Shard (`docs/index/walker.md`)

Scope: Synaxis multi-legged walker: kinematic gait, surface route, IK, leg scanner, joint driver, terrain probing and data models.

## Runtime & Debug (`walker/`, `walker/runtime/`)

- **WalkerController** `[runtime]` — Owns `WalkerFsm`, periodic leg rescan (`SCAN_EVERY = 10`, `STABLE_SCANS = 3`), leg count check (even, 2..8), `LegKinematics.unfit` pose check, pose persistence and the `Limb` list handed to `CarryTest`. No physics of its own.
  - `api`: `serverTick(ServerLevel, BlockPos, Direction, boolean, WalkCommand)`, `limbs()`, `stop()`, `status()`, `savePose()`, `loadPose(String)`
- **WalkerDebug** `[debug, 24L]` — Every `200` ticks logs `LegScanner.scan` report & renames when `WALKER_DEBUG` is enabled and `synaxis` is loaded.
  - `api`: `tick(ServerLevel, BlockPos, BlockState)`

- **CarryTest** `[runtime]` — Kinematic walking (walking on): modes `PREPARE` (blend into stand) → `WALK` (`WalkGait` driven by chair/target command) ; `STAND` (fixed world constraint per body, after reload; a command releases it on the floor or resumes the gait from `WalkerFrame` on a tilted support), `REFUSED` with reason. No self-contacts, one owner per structure (`ledByOther`), persisted as `WalkerPin`. Teleports before and after each physics substep; replaces the gyro while walking is on. Particles when `walker.debug`. World safety: support/damage checks every 10 ticks (`fall` releases and refuses), obstacles (other sub-levels, creatures, contraptions, harmful blocks), `halt` on redstone loss (stays pinned), turning walking off always releases, foreign saved coordinates dropped, optional Sable force-load ticket, body/mass limits. Plays the landed block's step sound; a drop in body mass triggers `flinch()` and a hurt sound.
  - `api`: `command(WalkCommand)`, `physicsTick(...)`, `draw(ServerLevel)`, `release(ServerLevel)`, `halt/unhalt()`, `keepLoaded/forceLoad(...)`, `takeForeign()`, `register()`, `stop()`, `save/load(CompoundTag)`
- **SurfaceRoute** `[core]` — Weighted A* over (cell, support face) nodes, budgeted per tick, with stance/support checks, unloaded and `AVOID` cells impassable, far goals extend as chunks load, cells with an obstacle within foot reach cost far more than cells just outside it (`crowding`, `BESIDE`/`CLOSE`/`NEARBY`), replan hysteresis (a goal moved mid-search waits for that search to finish); `command` turns the route into a `WalkCommand`. Owned by `CarryTest` (`destination`/`plan`); the point comes from the Move tab or the picked target. Check: `SurfaceRouteCheck`.
- **CarryPose** `[core]` — Hull-relative body poses, leg link transform, angle blend, teleport origin. Check: `CarryPoseCheck`.
- **WalkGait** `[core]` — Distance-driven two-group gait with world-space feet and a support normal per foot; hull rotation follows the foot normals, so floor, walls and outer corners are walked by three-ray probes (`Ground.cast`). Tall rigs keep standing height per face (`standOff`) and cut convex edges along a chamfer. `support` tells `CarryTest` which blocks a leg may touch. Check: `WalkGaitCheck`. `body()` is the drawn hull: step sway and damage `flinch()` over `origin()`, legs are solved against it. After 2 s blocked by an obstacle the feet tuck to `TUCK` of the stance (`tucked()`), widening again when the wide pose has room. Check: `PostureCheck`.

## Scan & Drive & Terrain (`walker/scan/`, `drive/`, `terrain/`)

- **LegScanner** `[scan, 144L]` — Reads Sable/Synaxis physics joints and `LEG_FOOT` blocks (`SableCompat`; sole point + sole normal per block) into hull-local `RigBuilder.Input` and delegates to `RigBuilder.build`.
  - `api`: `Result`, `scan(ServerLevel, BlockPos, Direction)`
- **RigBuilder** `[scan, 170L]` — Walks rotary joint chains from hull to `LEG_FOOT` tips (hull motors with no foot behind them, such as turrets, are skipped with a warning; check: `RigBuilderCheck`), infers `LegSlot`s (`LEFT`/`RIGHT` + index), takes the summed foot-block sole normal into `LegSpec.sole`, builds `Rig` + `ScanReport` + `Rename`s + `Bind`s.
  - `api`: `JointRec`, `BodyRec`, `Input`, `Output`, `build(Input)`
- **LegNames** `[scan, 67L]` — Parses/formats joint & foot names (`L1.1`, `R2.3`, or legacy `leg_1_hip`); `FOOT = 0`.
  - `api`: `FOOT`, `parse(String)`, `format(Side, int, int)`
- **ScanReport** `[scan, 26L]` — Structured scan diagnostics (`OK`, `NO_MOTOR`, `AMBIGUOUS`, `UNSUPPORTED_DOF`, `NO_FOOT`) and text formatter.
  - `api`: `LegStatus`, `LegReport`, `count(LegStatus)`, `text()`
- **JointDriver** `[drive, 17L]` — Abstraction over a rotary motor joint (`angle`, `speed`, `torque`, `drive`, `write`, `connected`).
- **SynaxisJointDriver** `[drive, 71L]` — Reflection adapter to Synaxis `IRotaryMotor` BEs and `IChairInput` seat steering (`chairInput`).
  - `api`: `available()`, `of(BlockEntity)`, `chairInput(ServerLevel, Predicate<BlockPos>)`, `write(double)`
- **FootProbe** `[terrain, 76L]` — Converts body-local `V3` to world coords, locates `LEG_FOOT` soles (`sole`), and raycasts ground height (`placement`, `ground`); classifies cells and footing (`cell`, `harmful`).
  - `api`: `Sole`, `toWorld(...)`, `sole(ServerLevel, BlockPos)`, `placement(...)`, `ground(...)`

## Core Kinematics, Gait & Balance (`walker/core/`)

- **LegKinematics** `[core, 260L]` — Closed-form (`YAW_PITCH_PITCH`, `PITCH_PITCH`) and damped-Newton (`GENERAL`) IK/FK solver with joint clamping and `fit` step search.
  - `api`: `Scheme`, `Pose`, `Solution`, `Fit`, `fk(double[])`, `solve(V3, V3, double[])`, `reaches(V3, V3, double[])`, `fit(...)`, `reach()`
- **StandPose** `[core, 91L]` — On a fresh scan, re-poses every leg whose sole is tilted more than `LEVEL` (3°) so the foot block stands flat: searches a `0.1` grid within `1` block of the scanned foot (same height) for a reachable spot with a level sole and step room `>= LegKinematics.MIN_RADIUS`, then re-zeroes the joints there. Legs already level, or with no such spot (sole rolled sideways of the knee axis), stay as scanned. `WalkerController.scanStep` uses it unless a saved pose still fits and no sole is tilted more than `KEEP` (8°).
  - `api`: `Aligned`, `align(Rig)`, `tilted(Rig)`, `LEVEL`
- **WalkerFsm** `[core, 46L]` — State machine transitioning `OFF -> SCANNING -> READY <-> WALKING | FAILED` with status reason.
  - `api`: `status()`, `state()`, `enable(boolean)`, `ready()`, `moving(boolean)`, `fail(String)`, `rescan()`
- **V3** `[core, 41L]` — Immutable 3D vector record (`add`, `sub`, `mul`, `dot`, `cross`, `unit`, `across`, `rotate`).
- **Lowest** `[core, 13L]` — Lowest-foot tie mask.

## Models (`walker/model/`)

- `WalkCommand` (5L, `vx, vz, omega`, `ZERO`), `WalkerStatus` (5L, `State`), `Rig` (32L, `fits`/`similar`), `LegSpec` (16L, `sole` = foot-block up normal in the rig frame, default `(0,1,0)`), `JointSpec` (16L, `minAngle()`/`maxAngle()` clipped to `STOP` 2.4 rad, always containing `zeroAngle`), `LegSlot` (7L), `Side` (3L).
