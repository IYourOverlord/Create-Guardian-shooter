package com.yourname.cbcautotarget.network;

import com.yourname.cbcautotarget.blockentity.CommanderBlockEntity;
import com.yourname.cbcautotarget.compat.SableCompat;
import com.yourname.cbcautotarget.filter.TargetCategory;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record UpdateCommanderFilterPacket(BlockPos pos, int mask) implements CustomPacketPayload {


    public static final Type<UpdateCommanderFilterPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("cbc_autotarget", "update_commander_filter"));

    public static final StreamCodec<FriendlyByteBuf, UpdateCommanderFilterPacket> CODEC =
            StreamCodec.composite(
                    BlockPos.STREAM_CODEC,        UpdateCommanderFilterPacket::pos,
                    ByteBufCodecs.INT,            UpdateCommanderFilterPacket::mask,
                    UpdateCommanderFilterPacket::new
            );

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(UpdateCommanderFilterPacket packet, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {

            if (!(ctx.player() instanceof ServerPlayer sp)) {
                return;
            }

            int sanitized = packet.mask() & TargetCategory.ALL_MASK;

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
            commander.setFilterMask(sanitized);
        });
    }
}