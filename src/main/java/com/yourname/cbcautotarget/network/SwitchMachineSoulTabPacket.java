package com.yourname.cbcautotarget.network;

import com.yourname.cbcautotarget.blockentity.MachineSoulBlockEntity;
import com.yourname.cbcautotarget.blockentity.MachineSoulBlockEntity.CommandRole;
import com.yourname.cbcautotarget.blockentity.MachineSoulBlockEntity.Tab;
import com.yourname.cbcautotarget.menu.MachineSoulMoveMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record SwitchMachineSoulTabPacket(BlockPos pos, Tab targetTab) implements CustomPacketPayload {

    public static final Type<SwitchMachineSoulTabPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("cbc_autotarget", "switch_machine_soul_tab"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SwitchMachineSoulTabPacket> CODEC =
            StreamCodec.of(
                    (buf, pkt) -> { buf.writeBlockPos(pkt.pos()); buf.writeEnum(pkt.targetTab()); },
                    buf -> new SwitchMachineSoulTabPacket(buf.readBlockPos(), buf.readEnum(Tab.class))
            );

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }


    public static void handle(SwitchMachineSoulTabPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) {
                return;
            }
            BlockEntity rawBe = SaveMachineSoulConfigPacket.findBE(sp, pkt.pos());
            if (!(rawBe instanceof MachineSoulBlockEntity soul)) {
                return;
            }
            switch (pkt.targetTab()) {
                case VISION   -> openVision(sp, soul);
                case MOVEMENT -> openMove(sp, soul);
                case ACTION   -> openAction(sp, soul);
                case TARGET   -> openTarget(sp, soul);
                case NPC      -> openNpc(sp, soul);
            }
        });
    }

    public static void openVision(ServerPlayer sp, MachineSoulBlockEntity soul) {
        sp.openMenu(simpleProvider(soul, Tab.VISION), buf -> {
            buf.writeBlockPos(soul.getBlockPos());
            buf.writeInt(soul.getDetectionRadius());
            buf.writeInt(soul.getKeepDistance());
            buf.writeInt(soul.getStandStillDistance());
            buf.writeInt(soul.getStopFov());
            buf.writeInt(soul.getAttackFov());
        });
    }

    public static void openMove(ServerPlayer sp, MachineSoulBlockEntity soul) {
        sp.openMenu(simpleProvider(soul, Tab.MOVEMENT), buf -> {
            buf.writeBlockPos(soul.getBlockPos());
            for (CommandRole role : MachineSoulMoveMenu.MOVE_ROLES) {
                var s = soul.getSlot(role);
                ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, s.freq0);
                ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, s.freq1);
            }
        });
    }

    public static void openAction(ServerPlayer sp, MachineSoulBlockEntity soul) {
        sp.openMenu(simpleProvider(soul, Tab.ACTION), buf -> {
            buf.writeBlockPos(soul.getBlockPos());
            var s = soul.getSlot(CommandRole.FIRE);
            ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, s.freq0);
            ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, s.freq1);
        });
    }

    public static void openTarget(ServerPlayer sp, MachineSoulBlockEntity soul) {
        var filter = soul.getPlayerFilterData();
        sp.openMenu(simpleProvider(soul, Tab.TARGET), buf -> {
            buf.writeBlockPos(soul.getBlockPos());
            buf.writeBoolean(soul.isTargetPlayers());
            buf.writeBoolean(filter.isWhitelistEnabled());
            net.minecraft.network.codec.ByteBufCodecs.collection(
                    java.util.ArrayList::new,
                    net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8
            ).encode(buf, new java.util.ArrayList<>(filter.getWhitelist()));
            buf.writeInt(soul.getWhitelistMode().id());
            buf.writeInt(filter.getMask());
            net.minecraft.network.codec.ByteBufCodecs.collection(
                    java.util.ArrayList::new,
                    net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8
            ).encode(buf, new java.util.ArrayList<>(soul.getCommanderFilterData().getFriendlyIds()));
        });
    }

    public static void openNpc(ServerPlayer sp, MachineSoulBlockEntity soul) {
        sp.openMenu(simpleProvider(soul, Tab.NPC), buf -> {
            buf.writeBlockPos(soul.getBlockPos());
            buf.writeBoolean(soul.isGyroStabilizationActive());
            buf.writeBoolean(soul.isCreativeLocked());
            buf.writeBoolean(soul.isDestroySynaxis());
            buf.writeBoolean(soul.isDestroyStructure());
            buf.writeBoolean(soul.isWalkerNative());
            buf.writeUtf(soul.walkerStatusText());
        });
    }

    private static MenuProvider simpleProvider(MachineSoulBlockEntity soul, Tab tab) {
        return new MenuProvider() {
            @Override public Component getDisplayName() { return Component.empty(); }
            @Override public AbstractContainerMenu createMenu(int id, Inventory inv, Player p) {
                return switch (tab) {
                    case VISION   -> new com.yourname.cbcautotarget.menu.MachineSoulVisionMenu(id, inv, soul);
                    case MOVEMENT -> new MachineSoulMoveMenu(id, inv, soul);
                    case ACTION   -> new com.yourname.cbcautotarget.menu.MachineSoulActionMenu(id, inv, soul);
                    case TARGET   -> new com.yourname.cbcautotarget.menu.MachineSoulTargetMenu(id, inv, soul);
                    case NPC      -> new com.yourname.cbcautotarget.menu.MachineSoulNpcMenu(id, inv, soul);
                };
            }
        };
    }
}