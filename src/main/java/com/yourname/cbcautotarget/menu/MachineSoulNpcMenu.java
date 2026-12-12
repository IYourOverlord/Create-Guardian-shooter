package com.yourname.cbcautotarget.menu;

import com.yourname.cbcautotarget.ModBlockEntities;
import com.yourname.cbcautotarget.ModBlocks;
import com.yourname.cbcautotarget.ModMenus;
import com.yourname.cbcautotarget.blockentity.MachineSoulBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

public class MachineSoulNpcMenu extends AbstractContainerMenu {

    private static final ThreadLocal<String> WALKER_STATUS = ThreadLocal.withInitial(() -> "");

    public final MachineSoulBlockEntity blockEntity;
    public final BlockPos blockPos;
    private boolean gyroStabilizationActive;
    private boolean creativeLocked;
    private boolean destroySynaxis;
    private boolean destroyStructure;
    private boolean walkerNative;
    private String walkerStatus = "";

    public MachineSoulNpcMenu(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        this(id, inv, readDummy(buf));
    }

    private static MachineSoulBlockEntity readDummy(RegistryFriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        boolean gyro = buf.readBoolean();
        boolean locked = buf.isReadable() && buf.readBoolean();
        boolean destroySynaxis = buf.isReadable() && buf.readBoolean();
        boolean destroyStructure = buf.isReadable() && buf.readBoolean();
        boolean walker = buf.isReadable() && buf.readBoolean();
        String status = buf.isReadable() ? buf.readUtf() : "";
        MachineSoulBlockEntity dummy = new MachineSoulBlockEntity(
                ModBlockEntities.MACHINE_SOUL.get(), pos,
                ModBlocks.MACHINE_SOUL.get().defaultBlockState());
        dummy.setGyroStabilizationActive(gyro);
        dummy.setCreativeLocked(locked);
        dummy.setDestroySynaxis(destroySynaxis);
        dummy.setDestroyStructure(destroyStructure);
        dummy.setWalkerNative(walker);
        WALKER_STATUS.set(status);
        return dummy;
    }

    public MachineSoulNpcMenu(int id, Inventory inv, MachineSoulBlockEntity be) {
        super(ModMenus.MACHINE_SOUL_NPC.get(), id);
        this.blockEntity = be;
        this.blockPos    = be.getBlockPos();
        this.gyroStabilizationActive = be.isGyroStabilizationActive();
        this.creativeLocked = be.isCreativeLocked();
        this.destroySynaxis = be.isDestroySynaxis();
        this.destroyStructure = be.isDestroyStructure();
        this.walkerNative = be.isWalkerNative();
        this.walkerStatus = be.getLevel() != null && !be.getLevel().isClientSide ? be.walkerStatusText() : WALKER_STATUS.get();
    }

    public boolean isWalkerNative() { return walkerNative; }
    public void setWalkerNative(boolean on) { this.walkerNative = on; }
    public String getWalkerStatus() { return walkerStatus; }

    public boolean isGyroStabilizationActive() { return gyroStabilizationActive; }
    public void setGyroStabilizationActive(boolean active) { this.gyroStabilizationActive = active; }

    public boolean isDestroyStructure() { return destroyStructure; }
    public void setDestroyStructure(boolean on) { this.destroyStructure = on; }

    public boolean isDestroySynaxis() { return destroySynaxis; }
    public void setDestroySynaxis(boolean on) { this.destroySynaxis = on; }

    public boolean isCreativeLocked() { return creativeLocked; }
    public void setCreativeLocked(boolean locked) { this.creativeLocked = locked; }

    @Override public ItemStack quickMoveStack(Player p, int i) { return ItemStack.EMPTY; }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (blockEntity.getLevel() != null && !blockEntity.getLevel().isClientSide())
            blockEntity.onMenuClosed(player);
    }

    @Override public boolean stillValid(Player p) {
        if (blockEntity.getLevel() == null) return true;
        return blockEntity.getLevel().getBlockState(blockPos).is(ModBlocks.MACHINE_SOUL.get())
                || com.yourname.cbcautotarget.compat.SableCompat.isAvailable();
    }
}