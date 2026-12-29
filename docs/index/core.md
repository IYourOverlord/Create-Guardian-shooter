# Core Shard (`docs/index/core.md`)

Scope: mod entry & NeoForge registries, public API, blocks, cartridge collector, Sable integration, world/interaction event handlers (24 `.java` files).

## Mod Entry & Registries (`com.yourname.cbcautotarget`)

- **CBCAutoTarget** `[mod, 53L]` — Entry point; registers blocks/items/BEs/menus/packets/tab, server config, and Create schematic `SafeNbtWriterRegistry` hooks.
  - `api`: `MOD_ID = "cbc_autotarget"`, `CBCAutoTarget(IEventBus, ModContainer)`
- **ModBlocks** `[reg]` — Registers blocks, block items and `guardian_bucket` (`controller_t1..t4` filled, `aquarium_t1..t4` empty, `machine_soul`, `commander`, `leg_foot`, `cartridge_collector`).
  - `api`: `BLOCKS`, `ITEMS`, `CONTROLLER_T1..T4`, `AQUARIUM_T1..T4`, `GUARDIAN_BUCKET`, `ELDER_GUARDIAN_BUCKET`, `MACHINE_SOUL`, `COMMANDER`, `LEG_FOOT`, `CARTRIDGE_COLLECTOR`
- **ModBlockEntities** `[reg, 54L]` — Registers `BlockEntityType` holders (`CONTROLLER` spans all 8 controller/aquarium blocks).
  - `api`: `BLOCK_ENTITY_TYPES`, `CONTROLLER`, `COMMANDER`, `MACHINE_SOUL`, `CARTRIDGE_COLLECTOR`
- **ModMenus** `[reg, 49L]` — Registers 9 `IMenuTypeExtension` menu types (`CONTROLLER_MENU`, `COMMANDER_MENU`, `MACHINE_SOUL_MENU`, `MACHINE_SOUL_*`).
  - `api`: `MENU_TYPES`, `CONTROLLER_MENU`, `COMMANDER_MENU`, `MACHINE_SOUL_HOME..NPC`
- **ModCreativeTab** `[reg, 29L]` — Registers `main` creative tab with all 8 mod blocks.
  - `api`: `TABS`, `TAB`
- **CapabilityProvider** `[event, 53L]` — Mod-bus listener exposing `Capabilities.ItemHandler.BLOCK` for `CONTROLLER` (full `ItemStackHandler`) and `CARTRIDGE_COLLECTOR` (extract-only wrapper).
  - `api`: `onRegisterCapabilities(RegisterCapabilitiesEvent)`
- **CBCAutoTargetTags** `[tags, 24L]` — Defines mod entity-type and block `TagKey`s.
  - `api`: `TARGETED_ENTITIES`, `NEUTRAL_ENTITIES`, `STRUCTURE_DESTROY_WHITELIST`

## Public API (`com.yourname.cbcautotarget.api`)

- **CbcAutotargetAPI** `[api, 30L]` — External lookup entry point wrapping `MachineSoulBlockEntity` / `CommanderBlockEntity` in adapters.
  - `api`: `getMachineSoul(Level, BlockPos)`, `getCommander(Level, BlockPos)`
- **ICommander** `[api, 32L]` — Public contract for activating/deactivating a Commander, owner UUID, alliance key, and target filter mask.
  - `api`: `activate()`, `deactivate()`, `broadcastFilterUpdate()`, `getAllianceKey()`, `setAllianceKey(String)`, `getFilterMask()`, `setFilterMask(int)`
- **IMachineSoul** `[api, 32L]` — Public contract for toggling Machine Soul activity, detection radius, keep distance, player targeting, and sublevel requirement.
  - `api`: `isActive()`, `setActive(boolean)`, `getDetectionRadius()`, `setDetectionRadius(int)`, `getKeepDistance()`, `setKeepDistance(int)`, `isTargetPlayers()`, `isRequireSubLevel()`
- **CommanderAdapter** `[api, 53L]` — Package-private `ICommander` wrapper updating `CommanderBlock.POWERED` and triggering broadcasts.
- **MachineSoulAdapter** `[api, 32L]` — Package-private `IMachineSoul` wrapper delegating to `MachineSoulBlockEntity`.

## Blocks & Collector (`block/`, `blockentity/CartridgeCollectorBlockEntity`)

- **ControllerBlock** `[block]` — Tiered aquarium (`filled`, `FACING`, `ACTIVE`, `TIER_RADII = {25,50,100,200}`); guardian bucket swaps empty/filled keeping BE data, drops inventory on any removal, filled drop keeps the guardian in `DataComponents.CONTAINER`, disassembles mounts.
- **GuardianBucketItem** `[item]` — `MobBucketItem` for guardians and elder guardians (`guardian_bucket`, `elder_guardian_bucket`); restores name/health and persistence. Dispenser behavior is registered in `CBCAutoTarget.commonSetup`.
- **GuardianBucketHandler** `[event]` — Water bucket on a guardian or elder guardian yields the matching bucket.
  - `api`: `TIER_RADII`, `getTier()`, `getScanRadius()`
- **CommanderBlock** `[block, 148L]` — Redstone-gated commander (`POWERED`); neighbor redstone edges call `broadcastActivate`/`broadcastDeactivate`, saves `AllianceKey` & `FilterMask` on break.
  - `api`: `POWERED`
- **MachineSoulBlock** `[block, 86L]` — Directional AI core (`FACING`); server-ticks `MachineSoulBlockEntity` and opens home GUI via `OpenMachineSoulGuiPacket.openFor`.
  - `api`: `FACING`
- **CartridgeCollectorBlock** `[block, 83L]` — No-collision collector (`FULL` property); right-click dumps stored cartridges to player, drops all on removal.
  - `api`: `FULL`
- **CartridgeCollectorBlockEntity** `[be, 187L]` — Every `100` ticks pulls `createbigcannons:big_cartridge` and `empty_autocannon_cartridge` items within `10` blocks (`INVENTORY_SIZE = 36`).
  - `api`: `serverTick(Level, BlockPos, BlockState, CartridgeCollectorBlockEntity)`, `dumpContents(Player)`, `dropAllItems(Level, BlockPos)`, `getInventory()`, `getTotalCount()`

## Sable Compat & Game Events (`compat/`, `event/`)

- **SableCompat** `[compat, 406L]` — Reflection-guarded bridge to Sable `ServerSubLevel` plots: block-to-sublevel lookup, world/local transforms, TTL-cached Synaxis BFS (`SCAN_TTL = 200`), mass/extent queries, and structure destruction.
  - `api`: `isAvailable()`, `getSubLevelForBlock(ServerLevel, BlockPos)`, `structureExtent(ServerLevel, BlockPos, Vec3, Vec3)`, `structureMass(ServerLevel, BlockPos)`, `destroyStructure(ServerLevel, BlockPos)`, `synaxisBlocks(ServerLevel, BlockPos)`, `footBlocks(ServerLevel, BlockPos)`, `findBlockEntityInSubLevels(...)`, `findBEInAnyLevel(...)`
- **BlockDestroyQueue** `[event, 68L]` — Server-tick incremental block-removal queue capped at `2_000_000` ns/tick with `10`-tick rescan delay up to `20` rounds.
  - `api`: `add(ServerLevel, Collection<BlockPos>, Supplier<? extends Collection<BlockPos>>)`
- **HiddenSynaxisSync** `[event, 74L]` — Syncs hidden Synaxis block positions per `MachineSoul` to dimension players via `HiddenBlocksPacket` every `100` ticks and on login/dimension change.
  - `api`: `set(ServerLevel, BlockPos, boolean)`
- **SoulDirectBindHandler** `[event, 106L]` — Manages empty-hand right-click direct redstone binding sessions (`1200` ticks timeout) and shift-right-click unbinding on block faces.
  - `api`: `begin(ServerPlayer, MachineSoulBlockEntity, CommandRole)`
- **MachineSoulLinkInteractionHandler** `[event, 135L]` — Holding `machine_soul` item and right-clicking a Create `RedstoneLinkBlockEntity` (main level or Sable sublevel) opens nearest `MachineSoul` within `32` blocks.
