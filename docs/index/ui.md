# UI & Menus Shard (`docs/index/ui.md`)

Scope: client setup, screens, block entity renderers, hidden-block registry, and container menus (32 `.java` files).

## Client Setup, Renderers & Helpers (`client/`, `client/renderer/`)

- **ClientSetup** `[client, 49L]` — `@EventBusSubscriber(Dist.CLIENT)` registering all 9 menu screens, `COMMANDER`/`CARTRIDGE_COLLECTOR` BERs, and cutout render layers for controllers & commander.
  - `api`: `onRegisterScreens(...)`, `onRegisterRenderers(...)`, `onClientSetup(...)`
- **HiddenBlocks** `[client, 35L]` — Client-side `LongOpenHashSet` of hidden Synaxis block positions per `MachineSoul` soul; marks chunk sections dirty on updates.
  - `api`: `contains(BlockPos)`, `set(BlockPos, List<BlockPos>)`, `clear()`
- **MachineSoulGuiSupport** `[client, 37L]` — Package-private helper rendering rotating `ElderGuardian` entity preview inside MachineSoul screens.
- **CartridgeCollectorBlockEntityRenderer** `[ber, 72L]` — Renders spinning `Pufferfish` (small vs. puffed) inside `CartridgeCollectorBlock`.
- **CommanderBlockEntityRenderer** `[ber]` — Draws an elder guardian (vanilla `ModelLayers.ELDER_GUARDIAN`, 6 px, tilted 30° up) on the pillow block model, turned horizontally to the camera; view distance 3 blocks.
- **MachineSoulRenderer** `[ber]` — The whole visible `MachineSoul` block: translucent elder guardian (6 px, turns to the camera) plus vanilla-textured chains to every adjacent block with collision; view distance 3 blocks.
- **CannonMountOverlayRenderer** `[ber, 79L]` — **NOT REGISTERED** in `ClientSetup`; renders `1.02x` dark prismarine overlay on active controllers.

## Controller & Commander Screens (`client/`)

- **ControllerScreen** `[screen, 120L]` — `27`-slot cannon ammo container screen (`INVENTORY_SIZE = 27`), horizontal/vertical rotation toggles, and `FireFrequencyScreen` button.
- **FireFrequencyScreen** `[screen, 141L]` — Numeric modal setting controller volley `fireFrequency` (`0` = independent) via `SetFireFrequencyPacket`.
- **CommanderScreen** `[screen, 156L]` — Activate/Deactivate buttons, `AllianceKey` edit box + randomizer, and `CommanderFilterScreen` button; receives `SyncCommanderDataPacket`.
- **CommanderFilterScreen** `[screen, 180L]` — Category checkboxes (`TargetCategory`) + link to `CommanderWhitelistScreen`.
- **CommanderWhitelistScreen** `[screen, 209L]` — Player whitelist toggle and add/remove list backed by `UpdateCommanderWhitelistPacket`.
- **UNWIRED (`client/`)**: `TargetFilterScreen` (144L), `PlayerWhitelistScreen` (188L, only opened by `TargetFilterScreen`), `MachineSoulTargetFilterScreen` (451L, replaced by inline filter mode in `MachineSoulTargetScreen`).

## MachineSoul Screens (`client/`)

- **BaseMachineSoulScreen** `[screen, 249L]` — Shared `300x246` tab shell (`VISION/MOVEMENT/ACTION/TARGET/NPC`) with back/save buttons, `ElderGuardian` eye widget, and player inventory chrome.
  - `api`: `getBlockPos()`, `renderContent(...)`, `onSaveClicked()`
- **MachineSoulHomeScreen** `[screen, 58L]` — Home landing screen with tab buttons, target-search toggle, and require-sublevel toggle.
- **MachineSoulVisionScreen** `[screen, 46L]` — Edits `detectionRadius`, `keepDistance`, `standStillDistance`, `stopFov`, `attackFov` (`SaveMachineSoulVisionPacket`).
- **MachineSoulMoveScreen** `[screen, 109L]` — `6` movement `CommandRole` frequency ghost-slot pairs + `+` direct-bind triggers (`SaveMachineSoulMovePacket`, `BeginSoulDirectBindPacket`).
- **MachineSoulActionScreen** `[screen, 87L]` — `FIRE` frequency ghost-slot pair + `+` direct-bind trigger (`SaveMachineSoulActionPacket`).
- **MachineSoulTargetScreen** `[screen, 465L]` — Toggles `targetPlayers`, switches into inline target-category / friendly-commander-ID filter view, and opens `MachineSoulPlayerFilterScreen`.
  - `api`: `applyMaskSync(int)`, `applyCommanderFilterSync(List<String>)`
- **MachineSoulPlayerFilterScreen** `[screen, 423L]` — Edits `MachineSoul` player whitelist enable, `WhitelistMode` (`TARGET`/`IGNORE`/`FOLLOW`), and player entries.
  - `api`: `applySync(boolean, List<String>, WhitelistMode)`
- **MachineSoulNpcScreen** `[screen, 159L]` — Toggles `walkerNative`, `gyroStabilizationActive`, `destroySynaxis`, `destroyStructure`, and creative-only `creativeLocked`; displays `walkerStatus`.
- **MachineSoulScreen** `[screen, 542L]` — All-in-one legacy `MachineSoulMenu` screen (also provides shared `TEX_TABS` resource location).
  - `api`: `updateLinkStatus(Map<CommandRole, Boolean>)`

## Container Menus (`menu/`)

- **ControllerMenu** `[menu, 81L]` — `27`-slot `ControllerBlockEntity` inventory + player inventory with `quickMoveStack`.
- **CommanderMenu** `[menu, 68L]` — Holds `CommanderBlockEntity` reference and cached `filterMask`.
- **MachineSoulHomeMenu** `[menu, 52L]` — Syncs initial `targetSearchActive` and `requireSubLevel` flags.
- **MachineSoulVisionMenu** `[menu, 85L]` — Syncs vision radius/distance/FOV fields + player inventory.
- **MachineSoulMoveMenu** `[menu, 163L]` — Holds `12` ghost frequency slots (`6` `MOVE_*` roles x `2`) + player inventory.
- **MachineSoulActionMenu** `[menu, 139L]` — Holds `2` ghost frequency slots (`FIRE` role) + player inventory.
- **MachineSoulTargetMenu** `[menu, 107L]` — Syncs `targetPlayers`, `playerFilterData`, `commanderFilterData`, `whitelistMode` + player inventory.
- **MachineSoulNpcMenu** `[menu, 93L]` — Syncs `walkerNative`, `walkerStatus`, `gyroStabilizationActive`, `destroyStructure`, `destroySynaxis`, `creativeLocked`.
- **MachineSoulMenu** `[menu, 216L]` — Legacy combined `14`-ghost-slot (`7` roles x `2`) menu returned by `MachineSoulBlockEntity.createMenu`.

- `ControllerScreen` button `M` (x=22): toggles indirect fire.
