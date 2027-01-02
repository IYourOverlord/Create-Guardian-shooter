# Networking Shard (`docs/index/network.md`)

Scope: NeoForge `RegisterPayloadHandlersEvent` registry (`cbc_autotarget` protocol `"1"`) and all 35 `CustomPacketPayload` records (36 `.java` files).

## Registry (`com.yourname.cbcautotarget.network`)

- **ModPackets** `[net, 61L]` — Registers `playToServer` (27) and `playToClient` (6) payloads on the mod bus.
  - `api`: `register(IEventBus)`

## Controller & Commander Payloads (C2S / S2C)

- **ToggleActivePacket** `[c2s, 70L]` — Toggles `ControllerBlockEntity` active state (clears `ownerCommanderUUID` when manually deactivated).
- **ToggleRotationAxisPacket** `[c2s, 61L]` — Sets controller `allowHorizontal` or `allowVertical` flag.
- **SetFireFrequencyPacket** `[c2s, 56L]` — Sets controller `fireFrequency` (`0` = independent).
- **UpdateFilterPacket** `[c2s, 68L]` — Updates controller `TargetFilterData` bitmask.
- **UpdateWhitelistPacket** `[c2s, 89L]` — Mutates controller player whitelist (`ADD`, `REMOVE`, `SET_ENABLED`) and broadcasts `SyncWhitelistPacket`.
- **SyncWhitelistPacket** `[s2c, 52L]` — Syncs controller whitelist enabled flag + player names to client.
- **ToggleCommanderPacket** `[c2s, 62L]` — Sets `CommanderBlock.POWERED` and calls `broadcastActivate`/`broadcastDeactivate`.
- **UpdateCommanderFilterPacket** `[c2s, 61L]` — Updates `CommanderBlockEntity` filter mask and broadcasts filter update.
- **UpdateCommanderKeyPacket** `[c2s, 56L]` — Sets `CommanderBlockEntity` `allianceKey`.
- **UpdateCommanderWhitelistPacket** `[c2s, 90L]` — Mutates commander player whitelist (`ADD`, `REMOVE`, `SET_ENABLED`), broadcasts filter update, and syncs `SyncCommanderDataPacket`.
- **SyncCommanderDataPacket** `[s2c, 74L]` — Syncs commander `filterMask`, `whitelistEnabled`, `allianceKey`, and `whitelist` names to client.

## MachineSoul Navigation, Config & Sync Payloads

- **SwitchMachineSoulTabPacket** `[c2s, 131L]` — Opens `VISION`/`MOVEMENT`/`ACTION`/`TARGET`/`NPC` `MachineSoul` menu on server (`openVision`, `openMove`, `openAction`, `openTarget`, `openNpc`).
- **GoHomeMachineSoulPacket** `[c2s, 35L]` — Returns player to `MachineSoulHomeMenu` via `OpenMachineSoulHomePacket.openFor`.
- **SaveMachineSoulVisionPacket** `[c2s, 46L]` — Saves `detectionRadius`, `keepDistance`, `standStillDistance`, `stopFov`, `attackFov`.
- **SaveMachineSoulMovePacket** `[c2s, 64L]` — Saves `6` `MOVE_*` frequency slot pairs (`12` `ItemStack`s).
- **SaveMachineSoulActionPacket** `[c2s, 46L]` — Saves `FIRE` frequency slot pair (`freq0`, `freq1`).
- **SaveMachineSoulConfigPacket** `[c2s, 98L]` — Legacy all-tabs config save; also provides shared `isSoulLocked(MachineSoulBlockEntity, ServerPlayer)` and `findBE(ServerPlayer, BlockPos)` helpers.
- **BeginSoulDirectBindPacket** `[c2s, 47L]` — Closes menu and starts `SoulDirectBindHandler.begin` for a `CommandRole`.
- **UpdateMachineSoulPlayerFilterPacket** `[c2s, 122L]` — Mutates soul player filter (`SET_ENABLED`, `SET_MODE`, `ADD`, `REMOVE`, `SET_MASK`) and replies with `SyncMachineSoulPlayerFilterPacket`.
- **SyncMachineSoulPlayerFilterPacket** `[s2c, 74L]` — Syncs soul `whitelistEnabled`, `names`, `WhitelistMode`, and `mask` to open screen.
- **UpdateMachineSoulCommanderFilterPacket** `[c2s, 91L]` — Adds/removes friendly commander alliance IDs and replies with `SyncMachineSoulCommanderFilterPacket`.
- **SyncMachineSoulCommanderFilterPacket** `[s2c, 44L]` — Syncs friendly commander IDs to `MachineSoulTargetScreen` / `MachineSoulTargetFilterScreen`.
- **SyncMachineSoulStatusPacket** `[s2c, 50L]` — Syncs per-role `RedstoneLink` presence map to `MachineSoulScreen`.
- **HiddenBlocksPacket** `[s2c, 30L]` — Sends hidden Synaxis `BlockPos` list per `MachineSoul` to `HiddenBlocks.set`.

## MachineSoul Toggle Payloads (`c2s`, all check `isSoulLocked`)

- `ToggleMachineSoulSearchPacket` (59L), `ToggleMachineSoulSubLevelOnlyPacket` (59L), `ToggleMachineSoulGyroStabilizationPacket` (58L), `ToggleMachineSoulWalkerPacket` (58L), `ToggleMachineSoulSynaxisDestroyPacket` (58L), `ToggleMachineSoulStructureDestroyPacket` (58L), `ToggleMachineSoulCreativeLockPacket` (59L, requires creative), `ToggleMachineSoulTargetPlayersPacket` (59L).

## Unregistered / Helper-Only Payloads

- **AssignMachineSoulSlotPacket** `[c2s, 52L]` — **NOT REGISTERED** in `ModPackets`; single-slot `assignSlot` payload.
- **OpenMachineSoulGuiPacket** `[helper, 28L]` — **NOT REGISTERED** in `ModPackets`; static `openFor(ServerPlayer, MachineSoulBlockEntity)` forwarding to `OpenMachineSoulHomePacket`.
- **OpenMachineSoulHomePacket** `[helper, 48L]` — **NOT REGISTERED** in `ModPackets`; static `openFor` opens `MachineSoulHomeMenu`, `handle` is no-op.

- `ToggleRotationAxisPacket.axis` is `int`: `0` = H, `1` = V, `2` = indirect fire.
