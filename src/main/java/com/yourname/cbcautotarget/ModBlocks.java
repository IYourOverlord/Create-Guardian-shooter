package com.yourname.cbcautotarget;

import com.yourname.cbcautotarget.block.CartridgeCollectorBlock;
import com.yourname.cbcautotarget.block.MachineSoulBlock;
import com.yourname.cbcautotarget.block.CommanderBlock;
import com.yourname.cbcautotarget.block.ControllerBlock;
import com.yourname.cbcautotarget.item.GuardianBucketItem;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public class ModBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(CBCAutoTarget.MOD_ID);
    public static final DeferredRegister.Items  ITEMS  = DeferredRegister.createItems(CBCAutoTarget.MOD_ID);

    private static BlockBehaviour.Properties controllerProps() {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.SAND)
                .strength(2.0f)
                .sound(SoundType.CORAL_BLOCK)
                .noOcclusion();
    }

    private static int activeLight(net.minecraft.world.level.block.state.BlockState state) {
        return state.getValue(ControllerBlock.ACTIVE) ? 10 : 0;
    }

    public static final DeferredBlock<ControllerBlock> CONTROLLER_T1 =
            BLOCKS.register("controller_t1", () -> new ControllerBlock(controllerProps().lightLevel(ModBlocks::activeLight), 1, true));
    public static final DeferredItem<BlockItem> CONTROLLER_T1_ITEM =
            ITEMS.registerSimpleBlockItem("controller_t1", CONTROLLER_T1);

    public static final DeferredBlock<ControllerBlock> CONTROLLER_T2 =
            BLOCKS.register("controller_t2", () -> new ControllerBlock(controllerProps().lightLevel(ModBlocks::activeLight), 2, true));
    public static final DeferredItem<BlockItem> CONTROLLER_T2_ITEM =
            ITEMS.registerSimpleBlockItem("controller_t2", CONTROLLER_T2);

    public static final DeferredBlock<ControllerBlock> CONTROLLER_T3 =
            BLOCKS.register("controller_t3", () -> new ControllerBlock(controllerProps().lightLevel(ModBlocks::activeLight), 3, true));
    public static final DeferredItem<BlockItem> CONTROLLER_T3_ITEM =
            ITEMS.registerSimpleBlockItem("controller_t3", CONTROLLER_T3);

    public static final DeferredBlock<ControllerBlock> CONTROLLER_T4 =
            BLOCKS.register("controller_t4", () -> new ControllerBlock(controllerProps().lightLevel(ModBlocks::activeLight), 4, true));
    public static final DeferredItem<BlockItem> CONTROLLER_T4_ITEM =
            ITEMS.registerSimpleBlockItem("controller_t4", CONTROLLER_T4);

    public static final DeferredBlock<ControllerBlock> AQUARIUM_T1 =
            BLOCKS.register("aquarium_t1", () -> new ControllerBlock(controllerProps().sound(SoundType.GLASS), 1, false));
    public static final DeferredItem<BlockItem> AQUARIUM_T1_ITEM =
            ITEMS.registerSimpleBlockItem("aquarium_t1", AQUARIUM_T1);

    public static final DeferredBlock<ControllerBlock> AQUARIUM_T2 =
            BLOCKS.register("aquarium_t2", () -> new ControllerBlock(controllerProps().sound(SoundType.GLASS), 2, false));
    public static final DeferredItem<BlockItem> AQUARIUM_T2_ITEM =
            ITEMS.registerSimpleBlockItem("aquarium_t2", AQUARIUM_T2);

    public static final DeferredBlock<ControllerBlock> AQUARIUM_T3 =
            BLOCKS.register("aquarium_t3", () -> new ControllerBlock(controllerProps().sound(SoundType.GLASS), 3, false));
    public static final DeferredItem<BlockItem> AQUARIUM_T3_ITEM =
            ITEMS.registerSimpleBlockItem("aquarium_t3", AQUARIUM_T3);

    public static final DeferredBlock<ControllerBlock> AQUARIUM_T4 =
            BLOCKS.register("aquarium_t4", () -> new ControllerBlock(controllerProps().sound(SoundType.GLASS), 4, false));
    public static final DeferredItem<BlockItem> AQUARIUM_T4_ITEM =
            ITEMS.registerSimpleBlockItem("aquarium_t4", AQUARIUM_T4);

    public static final DeferredItem<GuardianBucketItem> GUARDIAN_BUCKET =
            ITEMS.register("guardian_bucket", () -> new GuardianBucketItem(EntityType.GUARDIAN,
                    new Item.Properties().stacksTo(1).craftRemainder(Items.BUCKET)));

    public static final DeferredItem<GuardianBucketItem> ELDER_GUARDIAN_BUCKET =
            ITEMS.register("elder_guardian_bucket", () -> new GuardianBucketItem(EntityType.ELDER_GUARDIAN,
                    new Item.Properties().stacksTo(1).craftRemainder(Items.BUCKET)));

    public static final DeferredBlock<MachineSoulBlock> MACHINE_SOUL =
            BLOCKS.register("machine_soul", () -> new MachineSoulBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.COLOR_BLACK)
                            .strength(3.5f)
                            .sound(SoundType.ANCIENT_DEBRIS)
                            .noOcclusion()
                            .requiresCorrectToolForDrops()));
    public static final DeferredItem<BlockItem> MACHINE_SOUL_ITEM =
            ITEMS.registerSimpleBlockItem("machine_soul", MACHINE_SOUL);

    public static final DeferredBlock<CommanderBlock> COMMANDER =
            BLOCKS.register("commander", () -> new CommanderBlock(
                    BlockBehaviour.Properties.ofFullCopy(Blocks.BEACON).strength(3.0f)));
    public static final DeferredItem<BlockItem> COMMANDER_ITEM =
            ITEMS.registerSimpleBlockItem("commander", COMMANDER);

    public static final DeferredBlock<Block> LEG_FOOT =
            BLOCKS.registerSimpleBlock("leg_foot", BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .strength(1.5f)
                    .sound(SoundType.SOUL_SAND));
    public static final DeferredItem<BlockItem> LEG_FOOT_ITEM =
            ITEMS.registerSimpleBlockItem("leg_foot", LEG_FOOT);

    public static final DeferredBlock<CartridgeCollectorBlock> CARTRIDGE_COLLECTOR =
            BLOCKS.register("cartridge_collector", () -> new CartridgeCollectorBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.COLOR_YELLOW)
                            .strength(1.0f)
                            .sound(SoundType.SLIME_BLOCK)
                            .noCollission()));
    public static final DeferredItem<BlockItem> CARTRIDGE_COLLECTOR_ITEM =
            ITEMS.registerSimpleBlockItem("cartridge_collector", CARTRIDGE_COLLECTOR);
}