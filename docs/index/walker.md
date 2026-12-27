# Walker Shard (`docs/index/walker.md`)

Scope: Synaxis procedural multi-legged walker runtime, IK/gait/balance core, scanner, joint driver, terrain probing, presets, and data models (38 `.java` files).

## Runtime & Debug (`walker/`, `walker/runtime/`)

- **WalkerController** `[runtime, 748L]` — Owns `WalkerFsm`, periodic leg rescan (`SCAN_EVERY = 10`, `STABLE_SCANS = 3`), rig/preset fitting, pose persistence (`savePose`/`loadPose`), and `physicsTick` loop (stance planning, `FootPlan`, `PlantManager`, `BellyLift`, `HullAssist`, `JointLimiter`, Synaxis drive).
  - `api`: `serverTick(ServerLevel, BlockPos, Direction, boolean, WalkCommand)`, `physicsTick(ServerSubLevel, RigidBodyHandle, BlockPos, double)`, `stop()`, `status()`, `savePose()`, `loadPose(String)`
- **WalkerDebug** `[debug, 24L]` — Every `200` ticks logs `LegScanner.scan` report & renames when `WALKER_DEBUG` is enabled and `synaxis` is loaded.
  - `api`: `tick(ServerLevel, BlockPos, BlockState)`

- **CarryTest** `[runtime]` — Kinematic walking (`walker.carry_test` + walking on): modes `PREPARE` (blend into stand) → `WALK` (`WalkGait` driven by chair/target command) ; `STAND` (fixed world constraint per body, after reload; a command releases it on the floor or resumes the gait from `WalkerFrame` on a tilted support), `REFUSED` with reason. No self-contacts, one owner per structure (`ledByOther`), persisted as `WalkerPin`. Teleports before and after each physics substep; replaces `physicsTick` and gyro. Particles when `walker.debug`. World safety: support/damage checks every 10 ticks (`fall` releases and refuses), obstacles (other sub-levels, creatures, contraptions, harmful blocks), `halt` on redstone loss (stays pinned), turning walking off always releases, foreign saved coordinates dropped, optional Sable force-load ticket, body/mass limits. Plays the landed block's step sound; a drop in body mass triggers `flinch()` and a hurt sound.
  - `api`: `command(WalkCommand)`, `physicsTick(...)`, `draw(ServerLevel)`, `release(ServerLevel)`, `halt/unhalt()`, `keepLoaded/forceLoad(...)`, `takeForeign()`, `register()`, `stop()`, `save/load(CompoundTag)`
- **SurfaceRoute** `[core]` — Weighted A* over (cell, support face) nodes, budgeted per tick, with stance/support checks, unloaded and `AVOID` cells impassable, far goals extend as chunks load, cells with an obstacle within foot reach cost far more than cells just outside it (`crowding`, `BESIDE`/`CLOSE`/`NEARBY`), replan hysteresis (a goal moved mid-search waits for that search to finish); `command` turns the route into a `WalkCommand`. Owned by `CarryTest` (`destination`/`plan`); the point comes from the Move tab or the picked target. Check: `SurfaceRouteCheck`.
- **CarryPose** `[core]` — Hull-relative body poses, leg link transform, angle blend, teleport origin. Check: `CarryPoseCheck`.
- **WalkGait** `[core]` — Distance-driven two-group gait with world-space feet and a support normal per foot; hull rotation follows the foot normals, so floor, walls and outer corners are walked by three-ray probes (`Ground.cast`). Tall rigs keep standing height per face (`standOff`) and cut convex edges along a chamfer. `support` tells `CarryTest` which blocks a leg may touch. Check: `WalkGaitCheck`. `body()` is the drawn hull: step sway and damage `flinch()` over `origin()`, legs are solved against it. After 2 s blocked by an obstacle the feet tuck to `TUCK` of the stance (`tucked()`), widening again when the wide pose has room. Check: `PostureCheck`.

## Scan & Drive & Terrain & Presets (`walker/scan/`, `drive/`, `terrain/`, `preset/`)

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
- **PlantManager** `[terrain, 87L]` — Controls `Anchor` hold state and creates/destroys Sable fixed/pin constraints between `LEG_FOOT` body and ground.
  - `api`: `update(...)`, `held(int)`, `failed()`, `state(int)`, `releaseAll()`
- **Presets** `[preset, 50L]` — `SimpleJsonResourceReloadListener` loading `data/<ns>/walker/presets/*.json` and selecting best match by leg count/name.
  - `api`: `register(AddReloadListenerEvent)`, `pick(int, String)`

## Core Kinematics, Gait & Balance (`walker/core/`)

- **GaitEngine** `[core, 484L]` — Phase-driven periodic gait generator with reach-circle `span` estimation, CoM support-polygon margin (`balance`), weight shift, and swing/stance trajectory outputs (`Out[]`).
  - `api`: `of(Rig, PresetDef, double)`, `step(WalkCommand, double)`, `sense(V3, V3, boolean[])`, `balance(...)`, `stand(int)`, `stride(int)`, `margin()`, `shift()`
- **FreeGait** `[core, 424L]` — Event-driven stability-first gait (`NAME = "free"`, `MIN_LEGS = 4`) lifting legs only when remaining support polygon holds safe margin. Legs scanned at the edge of their ground-level reach get a per-leg `home` (centre of the reachable area, used only while walking). Lifting is gated on body tilt relative to the terrain plane (`align`, `TILT_ALIGNED` 18°) or world tilt under 10°; a leg blocked for `FORCE_AFTER * hold_timeout` lifts regardless of tilt, and a leg without ground contact may lift with fewer than three supports. Swing time is per leg: `swingT` scaled by foot travel (`SWING_FULL_LEN` 1.0 block, floor `SWING_SHORT` 0.6), set at lift; `swingLeft(i, phase)` reads it.
  - `api`: `of(Rig, PresetDef, double)`, `step(WalkCommand, double)`
- **LegKinematics** `[core, 260L]` — Closed-form (`YAW_PITCH_PITCH`, `PITCH_PITCH`) and damped-Newton (`GENERAL`) IK/FK solver with joint clamping and `fit` step search.
  - `api`: `Scheme`, `Pose`, `Solution`, `Fit`, `fk(double[])`, `solve(V3, V3, double[])`, `reaches(V3, V3, double[])`, `fit(...)`, `reach()`
- **StandPose** `[core, 91L]` — On a fresh scan, re-poses every leg whose sole is tilted more than `LEVEL` (3°) so the foot block stands flat: searches a `0.1` grid within `1` block of the scanned foot (same height) for a reachable spot with a level sole and step room `>= GaitEngine.MIN_RADIUS`, then re-zeroes the joints there. Legs already level, or with no such spot (sole rolled sideways of the knee axis), stay as scanned. `WalkerController.scanStep` uses it unless a saved pose still fits and no sole is tilted more than `KEEP` (8°).
  - `api`: `Aligned`, `align(Rig)`, `tilted(Rig)`, `LEVEL`
- **StancePlanner** `[core, 222L]` — Smoothly tracks terrain height per foot (`maxStep`), fits ground plane (`slopeX`/`slopeZ`), and computes foothold twist/hover flags.
  - `api`: `step(...)`, `follow(...)`, `level(...)`, `twist(...)`, `stance(int)`, `swinging(int)`
- **FootPlan** `[core, 87L]` — Evaluates `5x5` height grid (`CELLS = 25`, `FLAT = 0.2`) around nominal landing spot, scoring flatness, step height, and forward travel. `Pick.found` is false when no cell passed the climb limit and caller filter (fallback is the centre cell); `WalkerController.plan` then retries with relaxed reach (`PLAN_PASSES = 3`, last pass takes the cell nearest the hip).
  - `api`: `Pick`, `choose(...)`, `dx(int, double)`, `dz(int, double)`
- **PresetFitter** `[core, 71L]` — Maps `LegSlot`s to preset phases, scales cycle time to reach/speed, and computes/insets 2D convex-hull support-polygon margin.
  - `api`: `defaultName(int)`, `phase(PresetDef, LegSlot)`, `cycle(PresetDef, double, double)`, `margin(...)`, `edge(...)`, `push(...)`
- **RigProfile** `[core, 58L]` — Computes leg-mass share, support margin, and minimum `shift`/`tolerance` recommendations from rig geometry & body mass.
  - `api`: `of(V3[], V3, double, double[], double)`, `floor(double)`, `warns(double)`, `brief(double)`
- **JointLimiter** `[core, 54L]` — Rate/acceleration-limited joint target filter with warmup ramp (`Limits.DEFAULT`).
  - `api`: `Limits`, `step(double, double)`, `speed()`
- **WalkerFsm** `[core, 46L]` — State machine transitioning `OFF -> SCANNING -> READY <-> WALKING | FAILED` with status reason.
  - `api`: `status()`, `state()`, `enable(boolean)`, `ready()`, `moving(boolean)`, `fail(String)`, `rescan()`
- **V3** `[core, 41L]` — Immutable 3D vector record (`add`, `sub`, `mul`, `dot`, `cross`, `unit`, `across`, `rotate`).
- **Anchor** `[core, 23L]`, **BellyLift** `[core, 23L]`, **HullAssist** `[core, 22L]`, **Lowest** `[core, 13L]` — Contact pin timeout/hold (`Anchor`), belly-clearance lift (`BellyLift`), damped hull upright/yaw assist (`HullAssist`), lowest-foot tie mask (`Lowest`).
- **UNWIRED (`walker/core/`)**: `FootSpot` (93L, 9-ray sole plane fitter), `PinRule` (16L, static pin thresholds `MAX_GAP`/`MIN_PINS`), `StanceFinder` (89L, coarse grid stance height/out-distance optimizer).

## Models (`walker/model/`)

- `WalkCommand` (5L, `vx, vz, omega`, `ZERO`), `WalkerStatus` (5L, `State`), `Rig` (32L, `fits`/`similar`), `LegSpec` (16L, `sole` = foot-block up normal in the rig frame, default `(0,1,0)`), `JointSpec` (16L, `minAngle()`/`maxAngle()` clipped to `STOP` 2.4 rad, always containing `zeroAngle`), `LegSlot` (7L), `Side` (3L), `PresetDef` (78L, JSON codec + `validate()`).
- **UNWIRED (`walker/model/`)**: `GaitParams` (3L, unused record).
