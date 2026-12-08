package com.yourname.cbcautotarget.network;

import com.yourname.cbcautotarget.blockentity.MachineSoulBlockEntity;
import com.yourname.cbcautotarget.compat.SableCompat;
import com.yourname.cbcautotarget.filter.WhitelistMode;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;

public record UpdateMachineSoulPlayerFilterPacket(
        BlockPos pos,
        Action action,
        String playerName,
        boolean enabled,
        int modeId,
        int mask
) implements CustomPacketPayload {

    public enum Action {
        ADD, REMOVE, SET_ENABLED, SET_MODE, SET_MASK;
        private static final Action[] VALUES = values();
        public static Action fromId(int id) { return id >= 0 && id < VALUES.length ? VALUES[id] : SET_ENABLED; }
    }


    public static final Type<UpdateMachineSoulPlayerFilterPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("cbc_autotarget", "update_soul_player_filter"));

    public static final StreamCodec<FriendlyByteBuf, UpdateMachineSoulPlayerFilterPacket> CODEC =
            StreamCodec.composite(
                    BlockPos.STREAM_CODEC,                                              UpdateMachineSoulPlayerFilterPacket::pos,
                    ByteBufCodecs.INT.map(Action::fromId, a -> a.ordinal()),            UpdateMachineSoulPlayerFilterPacket::action,
                    ByteBufCodecs.STRING_UTF8,                                          UpdateMachineSoulPlayerFilterPacket::playerName,
                    ByteBufCodecs.BOOL,                                                 UpdateMachineSoulPlayerFilterPacket::enabled,
                    ByteBufCodecs.INT,                                                  UpdateMachineSoulPlayerFilterPacket::modeId,
                    ByteBufCodecs.INT,                                                  UpdateMachineSoulPlayerFilterPacket::mask,
                    UpdateMachineSoulPlayerFilterPacket::new
            );

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static UpdateMachineSoulPlayerFilterPacket add(BlockPos pos, String name) {
        return new UpdateMachineSoulPlayerFilterPacket(pos, Action.ADD, name, false, 0, 0);
    }
    public static UpdateMachineSoulPlayerFilterPacket remove(BlockPos pos, String name) {
        return new UpdateMachineSoulPlayerFilterPacket(pos, Action.REMOVE, name, false, 0, 0);
    }
    public static UpdateMachineSoulPlayerFilterPacket setEnabled(BlockPos pos, boolean enabled) {
        return new UpdateMachineSoulPlayerFilterPacket(pos, Action.SET_ENABLED, "", enabled, 0, 0);
    }
    public static UpdateMachineSoulPlayerFilterPacket setMode(BlockPos pos, WhitelistMode mode) {
        return new UpdateMachineSoulPlayerFilterPacket(pos, Action.SET_MODE, "", false, mode.id(), 0);
    }
    public static UpdateMachineSoulPlayerFilterPacket setMask(BlockPos pos, int mask) {
        return new UpdateMachineSoulPlayerFilterPacket(pos, Action.SET_MASK, "", false, 0, mask);
    }

    public static void handle(UpdateMachineSoulPlayerFilterPacket packet, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) {
                return;
            }

            if (packet.action() == Action.ADD || packet.action() == Action.REMOVE) {
                String name = packet.playerName().trim();
                if (name.isEmpty() || name.length() > 16) {
                    return;
                }
            }

            BlockEntity be = sp.serverLevel().getBlockEntity(packet.pos());
            boolean viaSubLevel = false;
            if (be == null && SableCompat.isAvailable()) {
                be = SableCompat.findBlockEntityInSubLevels(sp.serverLevel(), packet.pos());
                viaSubLevel = be != null;
            }
            if (!(be instanceof MachineSoulBlockEntity soul)) {
                return;
            }

            boolean onShip = SableCompat.isAvailable()
                    && SableCompat.getSubLevelForBlock(sp.serverLevel(), packet.pos()) != null;
            double distSqr = sp.blockPosition().distSqr(packet.pos());
            if (!onShip && distSqr > 64 * 64) {
                return;
            }

            if (SaveMachineSoulConfigPacket.isSoulLocked(soul, sp)) {
                return;
            }
            var filter = soul.getPlayerFilterData();
            int maskBefore = filter.getMask();
            switch (packet.action()) {
                case ADD         -> filter.addToWhitelist(packet.playerName().trim());
                case REMOVE      -> filter.removeFromWhitelist(packet.playerName().trim());
                case SET_ENABLED -> filter.setWhitelistEnabled(packet.enabled());
                case SET_MODE    -> soul.setWhitelistMode(WhitelistMode.fromId(packet.modeId()));
                case SET_MASK    -> filter.setMask(packet.mask());
            }
            int maskAfter = filter.getMask();

            soul.setChanged();
            sp.serverLevel().sendBlockUpdated(packet.pos(), soul.getBlockState(), soul.getBlockState(), 3);
            PacketDistributor.sendToPlayer(sp, new SyncMachineSoulPlayerFilterPacket(
                    packet.pos(),
                    filter.isWhitelistEnabled(),
                    new ArrayList<>(filter.getWhitelist()),
                    soul.getWhitelistMode().id(),
                    filter.getMask()
            ));
        });
    }
}