package com.yourname.cbcautotarget.util;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.CannonMountPoint;
import rbasamoyai.createbigcannons.config.CBCConfigs;
import rbasamoyai.createbigcannons.munitions.big_cannon.BigCannonMunitionBlock;

public final class BigCannonBreechFeeder {

    private static final Logger LOGGER = LoggerFactory.getLogger("cbc_autotarget/BigCannonBreechFeeder");

    private BigCannonBreechFeeder() {}

    public static boolean feed(MountedBigCannonContraption bigCannon, PitchOrientedContraptionEntity poce,
                                ItemStackHandler inventory) {
        if (bigCannon == null || poce == null) return false;

        boolean any = false;
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            ItemStack stack = inventory.getStackInSlot(slot);
            if (stack.isEmpty() || !isBigCannonMunition(stack)) continue;

            ItemStack probe = stack.copyWithCount(1);
            ItemStack result;
            try {
                result = CannonMountPoint.bigCannonInsert(probe, false, bigCannon, poce);
            } catch (Exception e) {
                LOGGER.debug("[feed] bigCannonInsert threw for {}", stack, e);
                continue;
            }

            if (ItemStack.matches(result, probe)) continue;

            stack.shrink(1);
            inventory.setStackInSlot(slot, stack);
            any = true;

            if (!result.isEmpty()) {
                ejectSpentCartridge(poce, bigCannon, result);
            }
        }
        return any;
    }

    private static boolean isBigCannonMunition(ItemStack stack) {
        return stack.getItem() instanceof BlockItem blockItem
                && blockItem.getBlock() instanceof BigCannonMunitionBlock;
    }

    private static void ejectSpentCartridge(PitchOrientedContraptionEntity poce,
                                             MountedBigCannonContraption bigCannon, ItemStack spent) {
        Level level = poce.level();
        if (level == null || level.isClientSide) return;

        Direction pushDirection = bigCannon.initialOrientation();
        BlockPos breechLocalPos = bigCannon.getStartPos().relative(pushDirection.getOpposite());

        Vec3 normal = new Vec3(pushDirection.getOpposite().step());
        Vec3 dir = poce.applyRotation(normal, 0);
        Vec3 ejectLocalPos = Vec3.atCenterOf(breechLocalPos).add(normal.scale(1.1));
        Vec3 globalPos = poce.toGlobalVector(ejectLocalPos, 0);
        Vec3 vel = dir.scale(0.075);

        ItemEntity item = new ItemEntity(level, globalPos.x, globalPos.y, globalPos.z, spent, vel.x, vel.y, vel.z);
        item.setPickUpDelay(CBCConfigs.server().munitions.quickFiringBreechItemPickupDelay.get());
        level.addFreshEntity(item);
    }
}
