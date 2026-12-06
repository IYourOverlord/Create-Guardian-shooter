package com.yourname.cbcautotarget;

import com.mojang.logging.LogUtils;
import com.yourname.cbcautotarget.blockentity.CommanderBlockEntity;
import com.yourname.cbcautotarget.blockentity.ControllerBlockEntity;
import com.yourname.cbcautotarget.blockentity.MachineSoulBlockEntity;
import com.yourname.cbcautotarget.network.ModPackets;
import com.simibubi.create.api.schematic.nbt.SafeNbtWriterRegistry;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import org.slf4j.Logger;

@Mod(CBCAutoTarget.MOD_ID)
public class CBCAutoTarget {
    public static final String MOD_ID = "cbc_autotarget";
    public static final Logger LOGGER = LogUtils.getLogger();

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
        SafeNbtWriterRegistry.REGISTRY.register(
                ModBlockEntities.COMMANDER.get(),
                (be, tag, registries) -> {
                    if (!(be instanceof CommanderBlockEntity cbe)) return;
                    cbe.getFilterData().saveToNBT(tag);
                    tag.putString("AllianceKey", cbe.getAllianceKey());
                    CBCAutoTarget.LOGGER.debug(
                            "[SafeNbtWriter/Commander] Writing mask={} allianceKey='{}' at {}",
                            Integer.toBinaryString(cbe.getFilterData().getMask()),
                            cbe.getAllianceKey(),
                            be.getBlockPos());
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