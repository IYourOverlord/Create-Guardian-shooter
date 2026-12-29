package com.yourname.cbcautotarget.item;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.Bucketable;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MobBucketItem;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.Fluids;

import javax.annotation.Nullable;

public class GuardianBucketItem extends MobBucketItem {

    private final EntityType<? extends Guardian> type;

    public GuardianBucketItem(EntityType<? extends Guardian> type, Properties properties) {
        super(type, Fluids.WATER, SoundEvents.BUCKET_EMPTY_FISH, properties);
        this.type = type;
    }

    @Override
    public void checkExtraContent(@Nullable Player player, Level level, ItemStack stack, BlockPos pos) {
        if (!(level instanceof ServerLevel server)) return;
        Guardian mob = type.spawn(server, stack, null, pos, MobSpawnType.BUCKET, true, false);
        if (mob == null) return;
        Bucketable.loadDefaultDataFromBucketTag(mob,
                stack.getOrDefault(DataComponents.BUCKET_ENTITY_DATA, CustomData.EMPTY).copyTag());
        mob.setPersistenceRequired();
        level.gameEvent(player, GameEvent.ENTITY_PLACE, pos);
    }
}
