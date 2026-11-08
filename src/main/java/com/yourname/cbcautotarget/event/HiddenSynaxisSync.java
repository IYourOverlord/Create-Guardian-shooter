package com.yourname.cbcautotarget.event;

import com.yourname.cbcautotarget.compat.SableCompat;
import com.yourname.cbcautotarget.network.HiddenBlocksPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * «The NPC»: у Machine Soul с включённым флагом блоки synaxis её конструкции не рисуются на клиентах.
 * Список блоков считает сервер (клиент не знает связей SubLevel'ов), шлёт при переключении, входе игрока,
 * смене измерения и раз в {@link #RESYNC_TICKS} (новые блоки конструкции, разделение SubLevel'ов).
 */
@EventBusSubscriber(modid = "cbc_autotarget", bus = EventBusSubscriber.Bus.GAME)
public final class HiddenSynaxisSync {
    private static final int RESYNC_TICKS = 100;
    private record Key(ResourceKey<Level> dim, BlockPos pos) {}
    private static final Map<Key, Integer> ACTIVE = new HashMap<>(); // ключ → хеш последнего отправленного списка

    private HiddenSynaxisSync() {}

    /** Вкл/выкл скрытие для Soul. Вызывать на сервере. */
    public static void set(ServerLevel level, BlockPos soul, boolean hide) {
        Key k = new Key(level.dimension(), soul.immutable());
        if (!hide) {
            if (ACTIVE.remove(k) != null) PacketDistributor.sendToPlayersInDimension(level, new HiddenBlocksPacket(soul, List.of()));
            return;
        }
        push(level, k, null);
    }

    private static void push(ServerLevel level, Key k, ServerPlayer only) {
        List<BlockPos> blocks = SableCompat.isAvailable() ? SableCompat.synaxisBlocks(level, k.pos()) : List.of();
        int hash = blocks.hashCode();
        if (only == null && ACTIVE.containsKey(k) && ACTIVE.get(k) == hash) return;
        ACTIVE.put(k, hash);
        HiddenBlocksPacket pkt = new HiddenBlocksPacket(k.pos(), blocks);
        if (only != null) PacketDistributor.sendToPlayer(only, pkt);
        else PacketDistributor.sendToPlayersInDimension(level, pkt);
    }

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post e) {
        if (ACTIVE.isEmpty() || e.getServer().getTickCount() % RESYNC_TICKS != 0) return;
        for (Key k : List.copyOf(ACTIVE.keySet())) {
            ServerLevel l = e.getServer().getLevel(k.dim());
            if (l != null) push(l, k, null);
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent e) { sendAll(e.getEntity()); }

    @SubscribeEvent
    public static void onDimension(PlayerEvent.PlayerChangedDimensionEvent e) { sendAll(e.getEntity()); }

    private static void sendAll(net.minecraft.world.entity.player.Player p) {
        if (!(p instanceof ServerPlayer sp)) return;
        for (Key k : List.copyOf(ACTIVE.keySet())) {
            if (k.dim().equals(sp.level().dimension())) push(sp.serverLevel(), k, sp);
        }
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent e) { ACTIVE.clear(); }
}
