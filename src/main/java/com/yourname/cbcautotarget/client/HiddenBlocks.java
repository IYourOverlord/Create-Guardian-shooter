package com.yourname.cbcautotarget.client;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Клиент: позиции блоков, которые не рисуются (см. MixinBlockRenderDispatcher / MixinBlockEntityRenderDispatcher). */
public final class HiddenBlocks {
    private static final Map<BlockPos, List<BlockPos>> BY_SOUL = new HashMap<>();
    private static volatile LongOpenHashSet all = new LongOpenHashSet(); // читается из потоков компиляции секций

    private HiddenBlocks() {}

    public static boolean contains(BlockPos pos) { return !all.isEmpty() && all.contains(pos.asLong()); }

    public static void set(BlockPos soul, List<BlockPos> blocks) {
        List<BlockPos> old = blocks.isEmpty() ? BY_SOUL.remove(soul) : BY_SOUL.put(soul, blocks);
        LongOpenHashSet n = new LongOpenHashSet();
        BY_SOUL.values().forEach(l -> l.forEach(p -> n.add(p.asLong())));
        all = n;
        // перерисовать секции, где скрытие изменилось
        var lr = Minecraft.getInstance().levelRenderer;
        java.util.Set<Long> done = new java.util.HashSet<>();
        if (old != null) old.forEach(p -> dirty(lr, p, done));
        blocks.forEach(p -> dirty(lr, p, done));
    }

    private static void dirty(net.minecraft.client.renderer.LevelRenderer lr, BlockPos p, java.util.Set<Long> done) {
        if (done.add(net.minecraft.core.SectionPos.asLong(p))) lr.setSectionDirty(p.getX() >> 4, p.getY() >> 4, p.getZ() >> 4);
    }

    public static void clear() { BY_SOUL.clear(); all = new LongOpenHashSet(); }
}
