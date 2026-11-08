package com.yourname.cbcautotarget.network;

import com.yourname.cbcautotarget.client.HiddenBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;

/**
 * Сервер → Клиент: блоки synaxis конструкции Machine Soul {@code soul}, которые нужно не рисовать
 * (режим «The NPC»). Пустой список — снять скрытие этого Soul.
 */
public record HiddenBlocksPacket(BlockPos soul, List<BlockPos> blocks) implements CustomPacketPayload {

    public static final Type<HiddenBlocksPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("cbc_autotarget", "hidden_blocks"));

    public static final StreamCodec<FriendlyByteBuf, HiddenBlocksPacket> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, HiddenBlocksPacket::soul,
            BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list()), HiddenBlocksPacket::blocks,
            HiddenBlocksPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(HiddenBlocksPacket packet, IPayloadContext ctx) {
        ctx.enqueueWork(() -> HiddenBlocks.set(packet.soul(), packet.blocks()));
    }
}
