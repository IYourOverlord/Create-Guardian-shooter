package com.yourname.cbcautotarget.network;

import com.yourname.cbcautotarget.blockentity.ControllerBlockEntity;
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

public record ToggleRotationAxisPacket(BlockPos pos, int axis, boolean enabled)
        implements CustomPacketPayload {


    public static final Type<ToggleRotationAxisPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("cbc_autotarget", "toggle_rotation_axis"));

    public static final StreamCodec<FriendlyByteBuf, ToggleRotationAxisPacket> CODEC =
            StreamCodec.composite(
                    BlockPos.STREAM_CODEC,      ToggleRotationAxisPacket::pos,
                    ByteBufCodecs.VAR_INT,      ToggleRotationAxisPacket::axis,
                    ByteBufCodecs.BOOL,         ToggleRotationAxisPacket::enabled,
                    ToggleRotationAxisPacket::new
            );

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(ToggleRotationAxisPacket packet, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) return;

            BlockEntity be = sp.serverLevel().getBlockEntity(packet.pos());

            if (be == null && SableCompat.isAvailable()) {
                be = SableCompat.findBlockEntityInSubLevels(sp.serverLevel(), packet.pos());
            }

            if (!(be instanceof ControllerBlockEntity controller)) {
                return;
            }

            double distSq = sp.blockPosition().distSqr(packet.pos());
            boolean isSablePlot = Math.abs(packet.pos().getX()) > 1_000_000
                    || Math.abs(packet.pos().getZ()) > 1_000_000;
            if (!isSablePlot && distSq > 64 * 64) {
                return;
            }

            switch (packet.axis()) {
                case 0 -> controller.setAllowHorizontal(packet.enabled());
                case 1 -> controller.setAllowVertical(packet.enabled());
                case 2 -> controller.setIndirectFire(packet.enabled());
                default -> {}
            }
        });
    }
}
