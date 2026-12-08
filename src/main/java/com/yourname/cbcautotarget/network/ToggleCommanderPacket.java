package com.yourname.cbcautotarget.network;

import com.yourname.cbcautotarget.blockentity.CommanderBlockEntity;
import com.yourname.cbcautotarget.compat.SableCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record ToggleCommanderPacket(BlockPos pos, boolean activate) implements CustomPacketPayload {


    public static final Type<ToggleCommanderPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("cbc_autotarget", "toggle_commander"));

    public static final StreamCodec<FriendlyByteBuf, ToggleCommanderPacket> CODEC =
            StreamCodec.composite(
                    BlockPos.STREAM_CODEC, ToggleCommanderPacket::pos,
                    ByteBufCodecs.BOOL,    ToggleCommanderPacket::activate,
                    ToggleCommanderPacket::new
            );

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(ToggleCommanderPacket packet, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {

            if (!(ctx.player() instanceof ServerPlayer sp)) {
                return;
            }

            BlockEntity be = sp.serverLevel().getBlockEntity(packet.pos());

            if (be == null && SableCompat.isAvailable()) {
                be = SableCompat.findBlockEntityInSubLevels(sp.serverLevel(), packet.pos());
            }

            if (!(be instanceof CommanderBlockEntity commander)) {
                return;
            }

            double distSq = sp.blockPosition().distSqr(packet.pos());
            boolean onShip = SableCompat.isAvailable()
                    && SableCompat.getSubLevelForBlock(sp.serverLevel(), packet.pos()) != null;

            if (!onShip && distSq > 64 * 64) {
                return;
            }
            if (packet.activate()) {
                commander.broadcastActivate();
            } else {
                commander.broadcastDeactivate();
            }
        });
    }
}