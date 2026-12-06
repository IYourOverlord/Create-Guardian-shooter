package com.yourname.cbcautotarget.menu;

import com.yourname.cbcautotarget.ModMenus;
import com.yourname.cbcautotarget.blockentity.MachineSoulBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

public class MachineSoulHomeMenu extends AbstractContainerMenu {

    public final BlockPos blockPos;
    private boolean targetSearchActive;
    private boolean requireSubLevel;

    public MachineSoulHomeMenu(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        this(id, buf.readBlockPos(), buf.readBoolean(), buf.readBoolean());
    }

    public MachineSoulHomeMenu(int id, Inventory inv, MachineSoulBlockEntity be) {
        this(id, be.getBlockPos(), be.isTargetSearchActive(), be.isRequireSubLevel());
    }

    public MachineSoulHomeMenu(int id, Inventory inv, BlockPos pos) {
        this(id, pos, true, false);
    }

    private MachineSoulHomeMenu(int id, BlockPos pos, boolean searchActive, boolean requireSubLevel) {
        super(ModMenus.MACHINE_SOUL_HOME.get(), id);
        this.blockPos = pos;
        this.targetSearchActive = searchActive;
        this.requireSubLevel = requireSubLevel;
    }

    public boolean isTargetSearchActive() { return targetSearchActive; }
    public void setTargetSearchActive(boolean active) { this.targetSearchActive = active; }

    public boolean isRequireSubLevel() { return requireSubLevel; }
    public void setRequireSubLevel(boolean require) { this.requireSubLevel = require; }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return true;
    }
}
