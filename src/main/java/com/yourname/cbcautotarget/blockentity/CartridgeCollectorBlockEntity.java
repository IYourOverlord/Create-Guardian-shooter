package com.yourname.cbcautotarget.blockentity;

import com.yourname.cbcautotarget.block.CartridgeCollectorBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;

public class CartridgeCollectorBlockEntity extends BlockEntity {

    private static final int COLLECT_INTERVAL = 100;
    private static final int COLLECT_RADIUS = 10;
    private static final int INVENTORY_SIZE = 36;

    private static final String[] TARGET_ITEM_IDS = {
            "createbigcannons:big_cartridge",
            "createbigcannons:empty_autocannon_cartridge"
    };

    private final List<ItemStack> inventory = new ArrayList<>();
    private int collectTimer = 0;

    public CartridgeCollectorBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state,
                                  CartridgeCollectorBlockEntity be) {
        if (++be.collectTimer < COLLECT_INTERVAL) return;
        be.collectTimer = 0;
        be.collectNearbyCartridges(level, pos, state);
    }

    private void collectNearbyCartridges(Level level, BlockPos pos, BlockState state) {
        AABB searchBox = new AABB(pos).inflate(COLLECT_RADIUS);

        List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, searchBox,
                e -> e.isAlive() && isTargetItem(e.getItem()));

        if (items.isEmpty()) return;

        boolean changed = false;
        for (ItemEntity itemEntity : items) {
            if (!itemEntity.isAlive()) continue;
            ItemStack stack = itemEntity.getItem();
            int before = stack.getCount();
            ItemStack remaining = addToInventory(stack.copy());
            int absorbed = before - remaining.getCount();
            if (absorbed <= 0) continue;

            changed = true;
            if (remaining.isEmpty()) {
                itemEntity.discard();
            } else {
                itemEntity.setItem(remaining);
            }
        }

        if (changed) {
            setChanged();
            boolean nowFull = !inventory.isEmpty();
            boolean wasFull = state.getValue(CartridgeCollectorBlock.FULL);
            if (nowFull != wasFull) {
                level.setBlock(pos, state.setValue(CartridgeCollectorBlock.FULL, nowFull), 1 | 2 | 32);
            }
        }
    }

    private ItemStack addToInventory(ItemStack incoming) {
        for (ItemStack stored : inventory) {
            if (stored.getCount() >= stored.getMaxStackSize()) continue;
            if (!ItemStack.isSameItem(stored, incoming)) continue;

            int canAdd = stored.getMaxStackSize() - stored.getCount();
            int toAdd  = Math.min(canAdd, incoming.getCount());
            stored.grow(toAdd);
            incoming.shrink(toAdd);
            if (incoming.isEmpty()) return ItemStack.EMPTY;
        }
        while (!incoming.isEmpty() && inventory.size() < INVENTORY_SIZE) {
            int toAdd = Math.min(incoming.getMaxStackSize(), incoming.getCount());
            ItemStack newStack = incoming.copyWithCount(toAdd);
            inventory.add(newStack);
            incoming.shrink(toAdd);
        }
        return incoming.isEmpty() ? ItemStack.EMPTY : incoming;
    }

      private static boolean isTargetItem(ItemStack stack) {
        ResourceLocation id = net.minecraft.core.registries.BuiltInRegistries.ITEM
                .getKey(stack.getItem());
        if (id == null) return false;
        String idStr = id.toString();
        for (String target : TARGET_ITEM_IDS) {
            if (target.equals(idStr)) return true;
        }
        return false;
    }

    public void dumpContents(Player player) {
        if (inventory.isEmpty()) {
            player.displayClientMessage(
                    Component.translatable("block.cbc_autotarget.cartridge_collector.empty"), true);
            return;
        }

        List<ItemStack> remaining = new ArrayList<>();
        for (ItemStack stack : inventory) {
            if (!player.getInventory().add(stack)) {
                remaining.add(stack);
            }
        }
        inventory.clear();
        inventory.addAll(remaining);

        setChanged();
        if (level != null) {
            boolean nowFull = !inventory.isEmpty();
            BlockState state = getBlockState();
            if (state.getValue(CartridgeCollectorBlock.FULL) != nowFull) {
                level.setBlock(worldPosition, state.setValue(CartridgeCollectorBlock.FULL, nowFull), 1 | 2 | 32);
            }
        }

        int count = inventory.stream().mapToInt(ItemStack::getCount).sum();
        if (count > 0) {
            player.displayClientMessage(
                    Component.translatable("block.cbc_autotarget.cartridge_collector.partial", count), true);
        }
    }

    public void dropAllItems(Level level, BlockPos pos) {
        for (ItemStack stack : inventory) {
            double x = pos.getX() + 0.5 + (level.random.nextDouble() - 0.5) * 0.4;
            double y = pos.getY() + 0.5;
            double z = pos.getZ() + 0.5 + (level.random.nextDouble() - 0.5) * 0.4;
            ItemEntity ie = new ItemEntity(level, x, y, z, stack.copy());
            ie.setDefaultPickUpDelay();
            level.addFreshEntity(ie);
        }
        inventory.clear();
    }

    public List<ItemStack> getInventory() { return inventory; }

    public int getTotalCount() {
        return inventory.stream().mapToInt(ItemStack::getCount).sum();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        net.minecraft.nbt.ListTag listTag = new net.minecraft.nbt.ListTag();
        for (ItemStack stack : inventory) {
            if (!stack.isEmpty()) {
                listTag.add(stack.save(registries));
            }
        }
        tag.put("Inventory", listTag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        inventory.clear();
        if (tag.contains("Inventory", net.minecraft.nbt.Tag.TAG_LIST)) {
            net.minecraft.nbt.ListTag listTag = tag.getList("Inventory",
                    net.minecraft.nbt.Tag.TAG_COMPOUND);
            for (int i = 0; i < listTag.size(); i++) {
                ItemStack.parse(registries, listTag.getCompound(i))
                        .ifPresent(inventory::add);
            }
        }
    }
}
