package com.yourname.cbcautotarget.network;

import com.yourname.cbcautotarget.client.MachineSoulPlayerFilterScreen;
import com.yourname.cbcautotarget.client.MachineSoulTargetScreen;
import com.yourname.cbcautotarget.filter.WhitelistMode;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;

public record SyncMachineSoulPlayerFilterPacket(
        BlockPos pos,
        boolean whitelistEnabled,
        List<String> whitelist,
        int modeId,
        int mask
) implements CustomPacketPayload {

    public static final Type<SyncMachineSoulPlayerFilterPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("cbc_autotarget", "sync_soul_player_filter"));

    public static final StreamCodec<FriendlyByteBuf, SyncMachineSoulPlayerFilterPacket> CODEC =
            StreamCodec.composite(
                    BlockPos.STREAM_CODEC,
                    SyncMachineSoulPlayerFilterPacket::pos,
                    ByteBufCodecs.BOOL,
                    SyncMachineSoulPlayerFilterPacket::whitelistEnabled,
                    ByteBufCodecs.collection(ArrayList::new, ByteBufCodecs.STRING_UTF8),
                    SyncMachineSoulPlayerFilterPacket::whitelist,
                    ByteBufCodecs.INT,
                    SyncMachineSoulPlayerFilterPacket::modeId,
                    ByteBufCodecs.INT,
                    SyncMachineSoulPlayerFilterPacket::mask,
                    SyncMachineSoulPlayerFilterPacket::new
            );

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }


    public static void handle(SyncMachineSoulPlayerFilterPacket packet, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            Minecraft mc = Minecraft.getInstance();

            boolean appliedToWhitelistScreen = false;
            boolean appliedToTargetScreen = false;

            if (mc.screen instanceof MachineSoulPlayerFilterScreen screen) {
                boolean posMatches = screen.getBlockPos().equals(packet.pos());
                if (posMatches) {
                    screen.applySync(
                            packet.whitelistEnabled(),
                            packet.whitelist(),
                            WhitelistMode.fromId(packet.modeId())
                    );
                    appliedToWhitelistScreen = true;
                }
            }
            if (mc.screen instanceof MachineSoulTargetScreen screen) {
                boolean posMatches = screen.getBlockPos().equals(packet.pos());
                if (posMatches) {
                    screen.applyMaskSync(packet.mask());
                    appliedToTargetScreen = true;
                }
            }
        });
    }
}
