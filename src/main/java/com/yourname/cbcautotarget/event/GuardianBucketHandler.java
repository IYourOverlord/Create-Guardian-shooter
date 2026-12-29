package com.yourname.cbcautotarget.event;

import com.yourname.cbcautotarget.CBCAutoTarget;
import com.yourname.cbcautotarget.ModBlocks;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Bucketable;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

@EventBusSubscriber(modid = CBCAutoTarget.MOD_ID)
public class GuardianBucketHandler {

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        Player player = event.getEntity();
        ItemStack held = event.getItemStack();
        if (player.isSpectator() || !held.is(Items.WATER_BUCKET)
                || event.getTarget().getType() != EntityType.GUARDIAN && event.getTarget().getType() != EntityType.ELDER_GUARDIAN
                || !(event.getTarget() instanceof Guardian mob) || !mob.isAlive()) return;

        boolean client = event.getLevel().isClientSide;
        if (!client) {
            ItemStack bucket = new ItemStack(mob.getType() == EntityType.ELDER_GUARDIAN
                    ? ModBlocks.ELDER_GUARDIAN_BUCKET.get() : ModBlocks.GUARDIAN_BUCKET.get());
            Bucketable.saveDefaultDataToBucketTag(mob, bucket);
            event.getLevel().playSound(null, mob.blockPosition(), SoundEvents.BUCKET_FILL_FISH, SoundSource.NEUTRAL, 1.0f, 1.0f);
            player.setItemInHand(event.getHand(), ItemUtils.createFilledResult(held, player, bucket, false));
            mob.discard();
        }
        event.setCancellationResult(InteractionResult.sidedSuccess(client));
        event.setCanceled(true);
    }
}
