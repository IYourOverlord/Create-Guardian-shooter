package com.yourname.cbcautotarget.compat;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public final class SableCompat {


    private SableCompat() {}

    private static final boolean AVAILABLE = probe();

    private static boolean probe() {
        try {
            Class.forName("dev.ryanhcode.sable.sublevel.plot.LevelPlot");
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    public static boolean isAvailable() {
        return AVAILABLE;
    }

    @Nullable
    public static ServerSubLevel getSubLevelForBlock(ServerLevel level, BlockPos pos) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return null;
        }

        ChunkPos cp = new ChunkPos(pos);
        for (ServerSubLevel ssl : container.getAllSubLevels()) {
            if (ssl.isRemoved()) continue;
            LevelPlot plot = ssl.getPlot();
            if (plot != null && plot.contains(cp)) {
                return ssl;
            }
        }
        return null;
    }

    public static int destroyBlocksOfNamespace(ServerLevel level, BlockPos soulPos, String namespace) {
        java.util.function.Predicate<net.minecraft.world.level.block.state.BlockState> ns = st ->
                namespace.equals(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getNamespace());
        return destroyLinked(level, soulPos, ns, ns);
    }

    public static int destroyStructure(ServerLevel level, BlockPos soulPos) {
        return destroyLinked(level, soulPos,
                st -> !st.isAir() && !st.is(com.yourname.cbcautotarget.CBCAutoTargetTags.STRUCTURE_DESTROY_WHITELIST),
                st -> "synaxis".equals(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getNamespace()));
    }

    private record Linked(java.util.List<BlockPos> all, java.util.Set<java.util.UUID> known, int sublevels,
                          ServerSubLevelContainer container, java.util.List<ServerSubLevel> reached) {}

    private record Scan(long sig, long time, java.util.List<BlockPos> blocks, java.util.Set<java.util.UUID> ids) {}

    private static final long SCAN_TTL = 200;
    private static final java.util.Map<ServerSubLevel, Scan> SCANS = new java.util.WeakHashMap<>();

    private static long signature(ServerSubLevel ssl) {
        var b = ssl.getPlot().getBoundingBox();
        var m = ssl.getMassTracker();
        long h = java.util.Objects.hash(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ(),
                m == null ? 0L : Double.doubleToLongBits(m.getMass()));
        for (PlotChunkHolder ph : ssl.getPlot().getLoadedChunks()) h = h * 31 + ph.getChunk().getBlockEntities().size() + 1;
        return h;
    }

    private static Scan cachedScan(ServerLevel level, ServerSubLevel ssl) {
        long now = level.getGameTime(), sig = signature(ssl);
        Scan c = SCANS.get(ssl);
        // ponytail: signature (bbox, mass, block-entity count) misses same-mass block swaps; TTL bounds staleness, upgrade path is a Sable block-change hook
        if (c != null && c.sig() == sig && now >= c.time() && now - c.time() < SCAN_TTL) return c;
        java.util.Set<java.util.UUID> ids = new java.util.HashSet<>();
        c = new Scan(sig, now, scan(level, ssl, LINK_BLOCKS, LINK_BLOCKS, ids), ids);
        SCANS.put(ssl, c);
        return c;
    }

    @Nullable
    private static Linked collectLinked(ServerLevel level, BlockPos soulPos,
            java.util.function.Predicate<net.minecraft.world.level.block.state.BlockState> destroy,
            java.util.function.Predicate<net.minecraft.world.level.block.state.BlockState> link, boolean cache) {
        ServerSubLevel start = getSubLevelForBlock(level, soulPos);
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (start == null || container == null) return null;
        java.util.Map<java.util.UUID, java.util.List<BlockPos>> found = new java.util.HashMap<>();
        java.util.Map<java.util.UUID, java.util.Set<java.util.UUID>> refs = new java.util.HashMap<>();
        java.util.Map<java.util.UUID, ServerSubLevel> subs = new java.util.HashMap<>();
        for (ServerSubLevel ssl : container.getAllSubLevels()) {
            if (ssl.isRemoved()) continue;
            java.util.Set<java.util.UUID> ids = new java.util.HashSet<>();
            java.util.List<BlockPos> list;
            if (cache) {
                Scan c = cachedScan(level, ssl);
                list = c.blocks();
                ids = c.ids();
            } else {
                list = scan(level, ssl, destroy, link, ids);
            }
            found.put(ssl.getUniqueId(), list);
            refs.put(ssl.getUniqueId(), ids);
            subs.put(ssl.getUniqueId(), ssl);
        }

        java.util.Map<java.util.UUID, java.util.Set<java.util.UUID>> adj = new java.util.HashMap<>();
        refs.forEach((id, set) -> {
            for (java.util.UUID other : set) {
                if (other.equals(id) || !found.containsKey(other)) continue;
                adj.computeIfAbsent(id, k -> new java.util.HashSet<>()).add(other);
                adj.computeIfAbsent(other, k -> new java.util.HashSet<>()).add(id);
            }
        });
        java.util.Set<java.util.UUID> reached = new java.util.HashSet<>();
        java.util.ArrayDeque<java.util.UUID> queue = new java.util.ArrayDeque<>();
        queue.add(start.getUniqueId());
        while (!queue.isEmpty()) {
            java.util.UUID id = queue.poll();
            if (reached.add(id)) queue.addAll(adj.getOrDefault(id, java.util.Set.of()));
        }

        java.util.List<BlockPos> all = new java.util.ArrayList<>();
        java.util.List<ServerSubLevel> reachedSubs = new java.util.ArrayList<>();
        for (java.util.UUID id : reached) {
            all.addAll(found.getOrDefault(id, java.util.List.of()));
            ServerSubLevel r = subs.get(id);
            if (r != null) reachedSubs.add(r);
        }
        return new Linked(all, new java.util.HashSet<>(found.keySet()), reached.size(), container, reachedSubs);
    }

    private static final java.util.function.Predicate<net.minecraft.world.level.block.state.BlockState> LINK_BLOCKS = st ->
            "synaxis".equals(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getNamespace());

    public static java.util.List<BlockPos> synaxisBlocks(ServerLevel level, BlockPos soulPos) {
        Linked l = collectLinked(level, soulPos, LINK_BLOCKS, LINK_BLOCKS, true);
        return l == null ? java.util.List.of() : l.all();
    }

    private static final java.util.function.Predicate<net.minecraft.world.level.block.state.BlockState> FOOT_BLOCK = st ->
            st.is(com.yourname.cbcautotarget.ModBlocks.LEG_FOOT.get());

    public static java.util.List<BlockPos> footBlocks(ServerLevel level, BlockPos soulPos) {
        Linked l = collectLinked(level, soulPos, FOOT_BLOCK, LINK_BLOCKS, false);
        return l == null ? java.util.List.of() : l.all();
    }

    public static java.util.List<ServerSubLevel> structureBodies(ServerLevel level, BlockPos soulPos) {
        Linked l = collectLinked(level, soulPos, LINK_BLOCKS, LINK_BLOCKS, true);
        if (l == null) return java.util.List.of();
        java.util.Set<ServerSubLevel> all = new java.util.LinkedHashSet<>(l.reached());
        for (ServerSubLevel body : l.reached())
            for (SubLevel other : dev.ryanhcode.sable.api.SubLevelHelper.getConnectedChain(body))
                if (other instanceof ServerSubLevel s && !s.isRemoved()) all.add(s);
        return java.util.List.copyOf(all);
    }

    public static double structureMass(ServerLevel level, BlockPos soulPos) {
        double mass = 0;
        for (ServerSubLevel ssl : structureBodies(level, soulPos))
            if (ssl.getMassTracker() != null) mass += ssl.getMassTracker().getMass();
        return mass;
    }

    public record Extent(double halfWidth, double front, double below, double above) {}

    @Nullable
    public static Extent structureExtent(ServerLevel level, BlockPos soulPos, Vec3 center, Vec3 fwd) {
        Linked l = collectLinked(level, soulPos, LINK_BLOCKS, LINK_BLOCKS, true);
        if (l == null) return null;
        double w = 0, f = 0, minY = Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
        for (ServerSubLevel ssl : l.reached()) {
            var b = ssl.getPlot().getBoundingBox();
            if (b.minX() > b.maxX()) continue;
            // ponytail: 8 plot-bbox corners overestimate non-box hulls (safe side); exact hull needs a per-block scan
            for (int i = 0; i < 8; i++) {
                Vec3 q = toWorldPos(ssl, new Vec3((i & 1) == 0 ? b.minX() : b.maxX(), (i & 2) == 0 ? b.minY() : b.maxY(),
                        (i & 4) == 0 ? b.minZ() : b.maxZ()).add(0.5, 0.5, 0.5)).subtract(center);
                w = Math.max(w, Math.abs(q.x * fwd.z - q.z * fwd.x));
                f = Math.max(f, q.x * fwd.x + q.z * fwd.z);
                minY = Math.min(minY, q.y - 0.5);
                maxY = Math.max(maxY, q.y + 0.5);
            }
        }
        return maxY < minY ? null : new Extent(w + 0.5, f + 0.5, -minY, maxY);
    }

    private static int destroyLinked(ServerLevel level, BlockPos soulPos,
            java.util.function.Predicate<net.minecraft.world.level.block.state.BlockState> destroy,
            java.util.function.Predicate<net.minecraft.world.level.block.state.BlockState> link) {
        Linked l = collectLinked(level, soulPos, destroy, link, false);
        if (l == null) return 0;
        int count = l.all().size();
        java.util.Set<java.util.UUID> known = l.known();
        com.yourname.cbcautotarget.event.BlockDestroyQueue.add(level, l.all(), () -> {
            java.util.List<BlockPos> rest = new java.util.ArrayList<>();
            for (ServerSubLevel ssl : l.container().getAllSubLevels()) {
                if (ssl.isRemoved() || !known.add(ssl.getUniqueId())) continue;
                rest.addAll(scan(level, ssl, destroy, st -> false, new java.util.HashSet<>()));
            }
            return rest;
        });
        return count;
    }

    private static java.util.List<BlockPos> scan(ServerLevel level, ServerSubLevel ssl,
            java.util.function.Predicate<net.minecraft.world.level.block.state.BlockState> destroy,
            java.util.function.Predicate<net.minecraft.world.level.block.state.BlockState> link,
            java.util.Set<java.util.UUID> ids) {
        java.util.function.Predicate<net.minecraft.world.level.block.state.BlockState> match = destroy.or(link);
        java.util.List<BlockPos> list = new java.util.ArrayList<>();
        for (PlotChunkHolder holder : ssl.getPlot().getLoadedChunks()) {
            net.minecraft.world.level.chunk.LevelChunk chunk = holder.getChunk();
            net.minecraft.world.level.chunk.LevelChunkSection[] sections = chunk.getSections();
            for (int i = 0; i < sections.length; i++) {
                if (sections[i].hasOnlyAir() || !sections[i].maybeHas(match)) continue;
                int baseY = chunk.getSectionYFromSectionIndex(i) << 4;
                for (int x = 0; x < 16; x++) for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) {
                    if (!match.test(sections[i].getBlockState(x, y, z))) continue;
                    BlockPos p = new BlockPos(chunk.getPos().getMinBlockX() + x, baseY + y, chunk.getPos().getMinBlockZ() + z);
                    net.minecraft.world.level.block.state.BlockState st = sections[i].getBlockState(x, y, z);
                    if (destroy.test(st)) list.add(p);
                    if (!link.test(st)) continue;
                    BlockEntity be = chunk.getBlockEntity(p);
                    if (be != null) collectUuids(be.saveWithFullMetadata(level.registryAccess()), ids);
                }
            }
        }
        return list;
    }

    private static void collectUuids(net.minecraft.nbt.Tag tag, java.util.Set<java.util.UUID> out) {
        if (tag instanceof net.minecraft.nbt.CompoundTag c) {
            for (String k : c.getAllKeys()) collectUuids(c.get(k), out);
        } else if (tag instanceof net.minecraft.nbt.ListTag l) {
            for (net.minecraft.nbt.Tag t : l) collectUuids(t, out);
        } else if (tag instanceof net.minecraft.nbt.IntArrayTag ia && ia.getAsIntArray().length == 4) {
            out.add(net.minecraft.core.UUIDUtil.uuidFromIntArray(ia.getAsIntArray()));
        } else if (tag instanceof net.minecraft.nbt.StringTag st && st.getAsString().length() == 36) {
            try { out.add(java.util.UUID.fromString(st.getAsString())); } catch (IllegalArgumentException ignored) {  }
        }
    }

    @Nullable
    public static BlockEntity findBlockEntityInSubLevels(ServerLevel mainLevel, BlockPos localPos) {
        BlockEntity direct = mainLevel.getBlockEntity(localPos);
        if (direct != null) return direct;
        ServerSubLevelContainer container = SubLevelContainer.getContainer(mainLevel);
        if (container == null) {
            return null;
        }

        for (ServerSubLevel ssl : container.getAllSubLevels()) {
            if (ssl.isRemoved()) continue;
            try {
                BlockEntity be = ssl.getPlot().getEmbeddedLevelAccessor().getBlockEntity(localPos);
                if (be != null) {
                    return be;
                }
            } catch (Exception e) {
            }
        }
        return null;
    }

    public static Vec3 toWorldVelocity(ServerSubLevel subLevel, Vec3 localVel) {
        org.joml.Vector3d v = new org.joml.Vector3d(localVel.x, localVel.y, localVel.z);
        subLevel.logicalPose().transformNormal(v);
        return new Vec3(v.x, v.y, v.z);
    }

    public static boolean isInsideSubLevel(ServerLevel level, net.minecraft.world.entity.Entity entity) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) return false;
        Vec3 center = entity.position().add(0, entity.getBbHeight() * 0.5, 0);
        for (ServerSubLevel ssl : container.getAllSubLevels()) {
            if (ssl.isRemoved()) continue;
            try {
                BlockPos local = BlockPos.containing(worldToLocal(ssl, center));
                if (!ssl.getPlot().contains(new ChunkPos(local))) continue;
                for (BlockPos p : BlockPos.betweenClosed(local.offset(-2, -2, -2), local.offset(2, 2, 2))) {
                    if (!ssl.getLevel().getBlockState(p).isAir()) return true;
                }
            } catch (Exception e) {
            }
        }
        return false;
    }

    public static Vec3 toWorldPos(ServerSubLevel subLevel, Vec3 localPos) {
        return subLevel.logicalPose().transformPosition(localPos);
    }

    public static Vec3 getVelocityAt(Level level, Vec3 plotPos) {
        var velocity = new org.joml.Vector3d();
        Sable.HELPER.getVelocity(level, new org.joml.Vector3d(plotPos.x, plotPos.y, plotPos.z), velocity);
        return new Vec3(velocity.x / 20.0, velocity.y / 20.0, velocity.z / 20.0);
    }

    public static Vec3 getShipVelocity(ServerSubLevel subLevel) {
        var vel = subLevel.latestLinearVelocity;
        return new Vec3(vel.x / 20.0, vel.y / 20.0, vel.z / 20.0);
    }

    private static Vec3 worldToLocal(ServerSubLevel ssl, Vec3 world) {
        var pose = ssl.logicalPose();
        Vec3 translation = pose.transformPosition(Vec3.ZERO);
        double dx = world.x - translation.x;
        double dy = world.y - translation.y;
        double dz = world.z - translation.z;
        org.joml.Vector3d colX = new org.joml.Vector3d(1, 0, 0);
        org.joml.Vector3d colY = new org.joml.Vector3d(0, 1, 0);
        org.joml.Vector3d colZ = new org.joml.Vector3d(0, 0, 1);
        pose.transformNormal(colX);
        pose.transformNormal(colY);
        pose.transformNormal(colZ);
        return new Vec3(
                colX.x * dx + colX.y * dy + colX.z * dz,
                colY.x * dx + colY.y * dy + colY.z * dz,
                colZ.x * dx + colZ.y * dy + colZ.z * dz);
    }

    public static java.util.List<SubLevelCommanderEntry> findCommandersInAllSubLevels(
            ServerLevel mainLevel, Vec3 worldCenter, int radius) {
        java.util.List<SubLevelCommanderEntry> result = new java.util.ArrayList<>();
        ServerSubLevelContainer container = SubLevelContainer.getContainer(mainLevel);
        if (container == null) return result;
        double radiusSq = (double) radius * radius;
        for (ServerSubLevel ssl : container.getAllSubLevels()) {
            if (ssl.isRemoved()) continue;
            try {
                Level subWorld = ssl.getLevel();
                for (com.yourname.cbcautotarget.blockentity.CommanderBlockEntity cmd :
                        com.yourname.cbcautotarget.blockentity.CommanderBlockEntity
                                .getCommandersInDimension(subWorld.dimension())) {
                    if (cmd.isRemoved()) continue;
                    Vec3 worldPos = toWorldPos(ssl, Vec3.atCenterOf(cmd.getBlockPos()));
                    if (worldPos.distanceToSqr(worldCenter) <= radiusSq) {
                        result.add(new SubLevelCommanderEntry(ssl, cmd, cmd.getBlockPos(), worldPos));
                    }
                }
            } catch (Exception e) {
            }
        }
        return result;
    }

    public static <T extends LivingEntity> java.util.List<SubLevelEntityEntry<T>>
            findLivingEntitiesInAllSubLevels(ServerLevel mainLevel, Vec3 worldCenter, int radius,
                                              Class<T> entityClass,
                                              java.util.function.Predicate<T> filter) {
        java.util.List<SubLevelEntityEntry<T>> result = new java.util.ArrayList<>();
        ServerSubLevelContainer container = SubLevelContainer.getContainer(mainLevel);
        if (container == null) return result;
        double radiusSq = (double) radius * radius;
        AABB box = new AABB(
                worldCenter.x - radius, worldCenter.y - radius, worldCenter.z - radius,
                worldCenter.x + radius, worldCenter.y + radius, worldCenter.z + radius);
        for (ServerSubLevel ssl : container.getAllSubLevels()) {
            if (ssl.isRemoved()) continue;
            try {
                Level subWorld = ssl.getLevel();
                Vec3 localCenter = worldToLocal(ssl, worldCenter);
                AABB localBox = new AABB(
                        localCenter.x - radius, localCenter.y - radius, localCenter.z - radius,
                        localCenter.x + radius, localCenter.y + radius, localCenter.z + radius);
                for (T entity : subWorld.getEntitiesOfClass(entityClass, localBox, e -> e.isAlive() && filter.test(e))) {
                    Vec3 worldPos = toWorldPos(ssl, entity.position());
                    if (worldPos.distanceToSqr(worldCenter) <= radiusSq) {
                        result.add(new SubLevelEntityEntry<>(ssl, entity, worldPos));
                    }
                }
            } catch (Exception e) {
            }
        }
        return result;
    }

    public record SubLevelEntityEntry<T extends net.minecraft.world.entity.Entity>(
            ServerSubLevel subLevel,
            T entity,
            Vec3 worldPos) {}

    public record SubLevelCommanderEntry(
            ServerSubLevel subLevel,
            com.yourname.cbcautotarget.blockentity.CommanderBlockEntity commander,
            BlockPos localPos,
            Vec3 worldPos) {}

    @Nullable
    public static BlockEntity findBEInAnyLevel(net.minecraft.server.MinecraftServer server, BlockPos localPos) {
        for (ServerLevel level : server.getAllLevels()) {
            if (SubLevelContainer.getContainer(level) == null) continue;
            BlockEntity be = findBlockEntityInSubLevels(level, localPos);
            if (be != null) return be;
        }
        return null;
    }

}