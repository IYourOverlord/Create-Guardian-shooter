# Resources, Configs & Mixins Shard (`docs/index/resources.md`)

Scope: server config flags, Mixins, mod metadata, assets, data packs, and Gradle build/runtime properties (4 `.java` files + 111 resource/template files).

## Server Config (`com.yourname.cbcautotarget`)

- **CBCAutoTargetConfig** `[config, 79L]` — NeoForge `ModConfig.Type.SERVER` spec (`SPEC`) with `[targeting]` and `[walker]` sections:
  - `[targeting]`: `scan_interval_ticks=20` (`1..200`), `max_sim_ticks=400` (`50..2000`), `muzzle_speed_blocks_per_tick=10.0`, `default_gravity=-0.05`, `default_drag=0.0`, `barrel_length=0.0`, `max_raycast_candidates=9`, `max_pitch_depression=45.0`, `max_pitch_elevation=80.0`, `max_yaw_from_mount_facing=90.0`.
  - `[walker]`: `enabled=true`, `debug=false`, `max_legs=8` (`2..8`), `preset=""`, `speed=1.0`, `terrain=true`, `stick=true`, `max_step=2.0`, `stick_force=0.5`, `stick_rigid=false`, `assist=4.0`, `spot_radius=1.0`, `max_tilt=20.0`, `lag=1.0`, `belly_clearance=1.0`, `weight_shift=2.0`, `support_margin=0.1`, `hold_timeout=1.5`, `contact_timeout=0.5`, `twist=1.0`, `trace=false`.

## Mixins (`mixin/`, `src/main/resources/cbc_autotarget.mixins.json`)

- Config `cbc_autotarget.mixins.json` (12L, `JAVA_21`, required):
  - **MixinBlockStateBase** `[mixin, 24L]` — Common; `@Inject(method="getSignal", at=@At("RETURN"))` on `BlockBehaviour.BlockStateBase` merges `SoulDirectSignals.getSignal` (server-only, fast-pathed by `SoulDirectSignals.hasActive()`).
  - **MixinBlockRenderDispatcher** `[mixin, 40L]` — Client; `@Inject(HEAD, cancellable, require=0)` on both vanilla and NeoForge `renderBatched` overloads cancels rendering when `HiddenBlocks.contains(pos)`.
  - **MixinBlockEntityRenderDispatcher** `[mixin, 21L]` — Client; `@Inject(method="render", at=@At("HEAD"), cancellable=true)` cancels BER rendering when `HiddenBlocks.contains(be.getBlockPos())`.

## Mod Metadata & Build/JVM Flags

- `src/main/templates/META-INF/neoforge.mods.toml` (49L) — `mod_id=cbc_autotarget`; requires `neoforge [21.1,)`, `minecraft [1.21.1,1.22)`, `create [0.5,)` (`BEFORE`), `createbigcannons [5,)` (`BEFORE`); optional `synaxis [1.5.0,1.6)`.
- `src/main/resources/pack.mcmeta` (6L) — `pack_format = 34`.
- `gradle.properties` / `build.gradle`: `org.gradle.jvmargs=-Xmx2G`, daemon/parallel/caching/config-cache enabled; NeoForge runs set `-Dneoforge.enabledGameTestNamespaces=cbc_autotarget` and `-Dforge.logging.markers=REGISTRIES` (`DEBUG`).

## Data (`src/main/resources/data/` — 26 files)

- `data/cbc_autotarget/walker/presets/` (5): `biped_walk.json`, `hex_tripod.json`, `octo_tetrapod.json`, `quad_crawl.json`, `quad_trot.json`.
- `data/cbc_autotarget/physics_block_properties/leg_foot.json` (1): `sable:friction=1.65`, `sable:restitution=0.0`, `priority=1001`.
- `data/cbc_autotarget/tags/block/structure_destroy_whitelist.json` (1): preserves chests/barrels (`#c:chests`, `#c:barrels`) on `destroyStructure`.
- `data/cbc_autotarget/loot_table/blocks/*.json` (8): self-drop loot tables for `cartridge_collector`, `commander`, `controller_t1..t4`, `leg_foot`, `machine_soul`.
- `data/createbigcannons/recipe/*.json` (7): crafting recipes for `cartridge_collector`, `commander`, `controller_t1..t4`, `machine_soul`.
- `data/createbigcannons/tags/entity_type/` (2): `targeted_entities.json` (26 hostile types), `neutral_entities.json`.
- `data/minecraft/tags/block/mineable/pickaxe.json` (1) & `data/sable/tags/block/frictive.json` (1, `cbc_autotarget:leg_foot`).

## Assets (`src/main/resources/assets/cbc_autotarget/` — 82 files)

- `blockstates/*.json` (8): `cartridge_collector`, `commander`, `controller_t1..t4`, `leg_foot`, `machine_soul`.
- `lang/*.json` (20): `cs_cz`, `de_de`, `en_us`, `es_es`, `fr_fr`, `hu_hu`, `id_id`, `it_it`, `ja_jp`, `ko_kr`, `nl_nl`, `pl_pl`, `pt_br`, `ru_ru`, `sv_se`, `th_th`, `tr_tr`, `uk_ua`, `vi_vn`, `zh_cn`.
- `models/block/*.json` (13) & `models/item/*.json` (8).
- `textures/block/*.png` (26), `textures/gui/controller.png` (1), `textures/item/*.png` (6).
