package com.yourname.cbcautotarget.event;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Supplier;

/**
 * Очередь удаления блоков (STRUCTURE/SYNAXIS DESTROY): за тик тратится не больше {@link #BUDGET_NS},
 * блоки заменяются на воздух без обновления соседей, дропа и звука/частиц (по пакету на блок).
 * Когда очередь задания опустела, через {@link #RESCAN_DELAY_TICKS} тиков вызывается {@code rescan}:
 * он возвращает блоки, оставшиеся в новых SubLevel'ах (Sable делит конструкцию по мере удаления).
 */
@EventBusSubscriber(modid = "cbc_autotarget", bus = EventBusSubscriber.Bus.GAME)
public final class BlockDestroyQueue {
    private static final long BUDGET_NS = 2_000_000L; // ponytail: ~2 мс/тик; при необходимости вынести в конфиг
    private static final int RESCAN_DELAY_TICKS = 10;
    private static final int MAX_ROUNDS = 20;
    private static final List<Job> JOBS = new ArrayList<>();

    private static final class Job {
        final ServerLevel level;
        final ArrayDeque<BlockPos> queue;
        final Supplier<? extends Collection<BlockPos>> rescan;
        int wait = RESCAN_DELAY_TICKS, rounds = 0;

        Job(ServerLevel level, Collection<BlockPos> positions, Supplier<? extends Collection<BlockPos>> rescan) {
            this.level = level;
            this.queue = new ArrayDeque<>(positions);
            this.rescan = rescan;
        }
    }

    private BlockDestroyQueue() {}

    public static void add(ServerLevel level, Collection<BlockPos> positions,
                           Supplier<? extends Collection<BlockPos>> rescan) {
        JOBS.add(new Job(level, positions, rescan));
    }

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post event) {
        if (JOBS.isEmpty()) return;
        long end = System.nanoTime() + BUDGET_NS;
        for (java.util.Iterator<Job> it = JOBS.iterator(); it.hasNext(); ) {
            Job j = it.next();
            BlockPos p;
            while (System.nanoTime() <= end && (p = j.queue.poll()) != null) {
                if (!j.level.isLoaded(p)) continue;
                j.level.removeBlockEntity(p); // иначе onRemove контейнеров выбросит содержимое
                j.level.setBlock(p, Blocks.AIR.defaultBlockState(),
                        Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
            }
            if (!j.queue.isEmpty() || --j.wait > 0) continue;
            Collection<BlockPos> rest = j.rescan.get();
            if (rest.isEmpty() || ++j.rounds >= MAX_ROUNDS) { it.remove(); continue; }
            j.queue.addAll(rest);
            j.wait = RESCAN_DELAY_TICKS;
        }
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) { JOBS.clear(); }
}
