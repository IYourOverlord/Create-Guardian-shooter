package com.yourname.cbcautotarget;

import com.yourname.cbcautotarget.blockentity.CommanderBlockEntity;
import com.yourname.cbcautotarget.blockentity.ControllerBlockEntity;
import com.yourname.cbcautotarget.blockentity.MachineSoulBlockEntity;
import com.yourname.cbcautotarget.network.ModPackets;
import com.simibubi.create.api.schematic.nbt.SafeNbtWriterRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.dispenser.DefaultDispenseItemBehavior;
import net.minecraft.core.dispenser.DispenseItemBehavior;
import net.minecraft.world.item.DispensibleContainerItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.DispenserBlock;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;

@Mod(CBCAutoTarget.MOD_ID)
public class CBCAutoTarget {
    public static final String MOD_ID = "cbc_autotarget";

    public CBCAutoTarget(IEventBus modEventBus, ModContainer modContainer) {
        ModBlocks.BLOCKS.register(modEventBus);
        ModBlocks.ITEMS.register(modEventBus);
        ModBlockEntities.BLOCK_ENTITY_TYPES.register(modEventBus);
        ModMenus.MENU_TYPES.register(modEventBus);
        ModPackets.register(modEventBus);
        ModCreativeTab.TABS.register(modEventBus);
        modContainer.registerConfig(ModConfig.Type.SERVER, CBCAutoTargetConfig.SPEC);
        modEventBus.addListener(this::commonSetup);
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        com.yourname.cbcautotarget.walker.runtime.CarryTest.register();
        event.enqueueWork(() -> {
            DispenseItemBehavior release = new DefaultDispenseItemBehavior() {
                private final DefaultDispenseItemBehavior fallback = new DefaultDispenseItemBehavior();

                @Override
                protected ItemStack execute(BlockSource source, ItemStack stack) {
                    DispensibleContainerItem bucket = (DispensibleContainerItem) stack.getItem();
                    BlockPos pos = source.pos().relative(source.state().getValue(DispenserBlock.FACING));
                    if (!bucket.emptyContents(null, source.level(), pos, null)) return fallback.dispense(source, stack);
                    bucket.checkExtraContent(null, source.level(), stack, pos);
                    return new ItemStack(Items.BUCKET);
                }
            };
            DispenserBlock.registerBehavior(ModBlocks.GUARDIAN_BUCKET.get(), release);
            DispenserBlock.registerBehavior(ModBlocks.ELDER_GUARDIAN_BUCKET.get(), release);
        });
        SafeNbtWriterRegistry.REGISTRY.register(
                ModBlockEntities.COMMANDER.get(),
                (be, tag, registries) -> {
                    if (!(be instanceof CommanderBlockEntity cbe)) return;
                    cbe.getFilterData().saveToNBT(tag);
                    tag.putString("AllianceKey", cbe.getAllianceKey());
                }
        );
        SafeNbtWriterRegistry.REGISTRY.register(
                ModBlockEntities.MACHINE_SOUL.get(),
                (be, tag, registries) -> {
                    if (!(be instanceof MachineSoulBlockEntity soul)) return;
                    soul.writeSafeNbt(tag, registries);
                }
        );
        SafeNbtWriterRegistry.REGISTRY.register(
                ModBlockEntities.CONTROLLER.get(),
                (be, tag, registries) -> {
                    if (!(be instanceof ControllerBlockEntity ctrl)) return;
                    ctrl.writeSafeNbt(tag, registries);
                }
        );
    }
}