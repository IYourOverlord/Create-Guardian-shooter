package com.yourname.cbcautotarget.network;

import com.yourname.cbcautotarget.CBCAutoTarget;
import com.yourname.cbcautotarget.blockentity.ControllerBlockEntity;
import com.yourname.cbcautotarget.compat.SableCompat;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record ToggleActivePacket(BlockPos pos) implements CustomPacketPayload {

    public static final Type<ToggleActivePacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("cbc_autotarget", "toggle_active"));

    public static final StreamCodec<FriendlyByteBuf, ToggleActivePacket> CODEC =
            StreamCodec.composite(
                    BlockPos.STREAM_CODEC,
                    ToggleActivePacket::pos,
                    ToggleActivePacket::new
            );

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(ToggleActivePacket packet, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) {
                return;

            }

            CBCAutoTarget.LOGGER.info("[TOGGLE] Player='{}' playerPos={} playerLevel={}",
                    sp.getName().getString(),
                    sp.blockPosition(),
                    sp.serverLevel().dimension().location());

              var beMain = sp.serverLevel().getBlockEntity(packet.pos());
            if (beMain instanceof ControllerBlockEntity be) {
                double dist = sp.blockPosition().distSqr(packet.pos());
                boolean isSablePlot = Math.abs(packet.pos().getX()) > 1_000_000
                        || Math.abs(packet.pos().getZ()) > 1_000_000;
                if (!isSablePlot && dist > 64 * 64) {
 return;
                }
                be.setActive(!be.isActive());
return;
            }

            if (!SableCompat.isAvailable()) return;

            ServerSubLevelContainer container = SubLevelContainer.getContainer(sp.serverLevel());
if (container == null) return;

            var allSubLevels = container.getAllSubLevels();
            for (ServerSubLevel ssl : allSubLevels) {
 if (ssl.isRemoved()) continue;

                var accessor = ssl.getPlot().getEmbeddedLevelAccessor();
                var be2 = accessor.getBlockEntity(packet.pos());
                if (be2 instanceof ControllerBlockEntity be) {
                    be.setActive(!be.isActive());
 return;
                }
            }

});
    }
}