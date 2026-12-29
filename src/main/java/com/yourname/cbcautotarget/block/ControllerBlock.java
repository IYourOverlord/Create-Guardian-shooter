package com.yourname.cbcautotarget.block;

import com.mojang.serialization.MapCodec;
import com.yourname.cbcautotarget.ModBlockEntities;
import com.yourname.cbcautotarget.ModBlocks;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import com.yourname.cbcautotarget.blockentity.ControllerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;

import javax.annotation.Nullable;

public class ControllerBlock extends BaseEntityBlock {

    public static final MapCodec<ControllerBlock> CODEC = simpleCodec(ControllerBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty   ACTIVE  = BooleanProperty.create("active");

    public static final int[] TIER_RADII = { 25, 50, 100, 200 };

    private static final VoxelShape SHAPE = Block.box(0.8, 0.8, 0.8, 15.2, 15.2, 15.2);

    private final int tier;
    private final boolean filled;

    public ControllerBlock(Properties props) {
        this(props, 1, true);
    }

    public ControllerBlock(Properties props, int tier, boolean filled) {
        super(props);
        this.tier = tier;
        this.filled = filled;
        registerDefaultState(stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(ACTIVE, false));
    }

    public int getTier() { return tier; }

    public boolean isFilled() { return filled; }

    private Block counterpart() {
        var tiers = filled
                ? java.util.List.of(ModBlocks.AQUARIUM_T1, ModBlocks.AQUARIUM_T2, ModBlocks.AQUARIUM_T3, ModBlocks.AQUARIUM_T4)
                : java.util.List.of(ModBlocks.CONTROLLER_T1, ModBlocks.CONTROLLER_T2, ModBlocks.CONTROLLER_T3, ModBlocks.CONTROLLER_T4);
        return tiers.get(tier - 1).get();
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    public int getScanRadius() {
        return TIER_RADII[Math.max(0, Math.min(tier - 1, TIER_RADII.length - 1))];
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext ctx,
                                java.util.List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.cbc_autotarget.controller.range", getScanRadius())
                .withStyle(ChatFormatting.GRAY));
    }

    @Override
    public java.util.List<ItemStack> getDrops(
            BlockState state,
            net.minecraft.world.level.storage.loot.LootParams.Builder builder) {
        if (builder.getLevel().isClientSide()) return java.util.List.of();
        ItemStack drop = new ItemStack(this);
        if (filled && builder.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof ControllerBlockEntity be) {
            ItemStack guardian = be.getGuardian();
            if (!ItemStack.isSameItemSameComponents(guardian, new ItemStack(ModBlocks.GUARDIAN_BUCKET.get()))) {
                drop.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(java.util.List.of(guardian)));
            }
        }
        return java.util.List.of(drop);
    }

    @Override
    public MapCodec<ControllerBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, ACTIVE);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState()
                .setValue(FACING, ctx.getHorizontalDirection().getOpposite())
                .setValue(ACTIVE, false);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ControllerBlockEntity(ModBlockEntities.CONTROLLER.get(), pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide) {
            return createTickerHelper(type, ModBlockEntities.CONTROLLER.get(), ControllerBlockEntity::clientTick);
        }
        return createTickerHelper(type, ModBlockEntities.CONTROLLER.get(), ControllerBlockEntity::serverTick);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (!filled && stack.is(ModBlocks.GUARDIAN_BUCKET.get())) {
            if (!level.isClientSide && level.getBlockEntity(pos) instanceof ControllerBlockEntity be) {
                swap(level, pos, be, stack.copyWithCount(1), SoundEvents.BUCKET_EMPTY_FISH);
                player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, new ItemStack(Items.BUCKET)));
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (!filled && (stack.is(Items.BUCKET) || stack.is(Items.WATER_BUCKET))) return ItemInteractionResult.CONSUME;
        if (filled && stack.is(Items.BUCKET)) {
            if (!level.isClientSide && level.getBlockEntity(pos) instanceof ControllerBlockEntity be) {
                ItemStack guardian = be.getGuardian().copy();
                swap(level, pos, be, ItemStack.EMPTY, SoundEvents.BUCKET_FILL_FISH);
                player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, guardian, false));
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return stack.getItem() instanceof BlockItem
                ? ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION
                : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    private void swap(Level level, BlockPos pos, ControllerBlockEntity be, ItemStack guardian, SoundEvent sound) {
        be.setActive(false);
        be.disassembleAllCannons();
        if (!(level.getBlockEntity(pos) instanceof ControllerBlockEntity current)) return;
        CompoundTag tag = current.saveWithoutMetadata(level.registryAccess());
        current.clearInventory();
        level.setBlock(pos, counterpart().withPropertiesOf(current.getBlockState()).setValue(ACTIVE, false), 3);
        if (level.getBlockEntity(pos) instanceof ControllerBlockEntity next) {
            next.loadWithComponents(tag, level.registryAccess());
            next.setGuardian(guardian);
        }
        level.playSound(null, pos, sound, SoundSource.BLOCKS, 1.0f, 1.0f);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && player instanceof ServerPlayer sp) {
            if (level.getBlockEntity(pos) instanceof ControllerBlockEntity be) {
                sp.openMenu(be, buf -> buf.writeBlockPos(pos));
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof ControllerBlockEntity be) {
            if (filled) be.setGuardian(stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).copyOne());
            be.onPlaced();
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof ControllerBlockEntity be) {
            be.onRemoved();
            var inventory = be.getInventory();
            for (int slot = 0; slot < inventory.getSlots(); slot++) {
                Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), inventory.getStackInSlot(slot));
                inventory.setStackInSlot(slot, ItemStack.EMPTY);
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}